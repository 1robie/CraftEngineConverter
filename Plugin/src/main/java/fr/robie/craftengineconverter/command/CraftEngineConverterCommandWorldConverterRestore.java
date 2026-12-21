package fr.robie.craftengineconverter.command;

import fr.robie.craftengineconverter.CraftEngineConverter;
import fr.robie.craftengineconverter.api.builder.TimerBuilder;
import fr.robie.craftengineconverter.api.database.StorageManager;
import fr.robie.craftengineconverter.api.format.Message;
import fr.robie.craftengineconverter.api.history.BlockHistory;
import fr.robie.craftengineconverter.api.history.EntityHistory;
import fr.robie.craftengineconverter.api.manager.FoliaCompatibilityManager;
import fr.robie.craftengineconverter.api.profile.ServerProfile;
import fr.robie.craftengineconverter.common.CraftEngineConverterPlugin;
import fr.robie.craftengineconverter.common.permission.Permission;
import fr.robie.messageflow.formatter.MessageFormatter;
import fr.robie.messageflow.formatter.Placeholder;
import fr.robie.messageflow.logger.Logger;
import fr.robie.paperdispatch.command.CommandDispatch;
import fr.robie.paperdispatch.command.CommandResultType;
import fr.robie.paperdispatch.command.SubCommand;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.bukkit.api.CraftEngineFurniture;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntitySnapshot;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class CraftEngineConverterCommandWorldConverterRestore extends SubCommand<CraftEngineConverter> {
    /** Rows restored per scheduled tick. */
    private static final int PAGE_SIZE = 50;

    private final MessageFormatter<CraftEngineConverterPlugin, ?> messageFormatter;
    private final AtomicBoolean running = new AtomicBoolean();

    public CraftEngineConverterCommandWorldConverterRestore(CraftEngineConverter plugin) {
        super(plugin, "restore", "r");
        this.messageFormatter = plugin.getMessageFormatter();
        this.setPermission(Permission.COMMAND_WORLDCONVERTER_RESTORE.asPermission());
        this.addFlag("confirm");
    }

    /**
     * Restores a block to its original state.
     *
     * @param location The location of the block
     * @param history  The block history containing the original block data
     */
    private void restoreBlock(Location location, BlockHistory history) {
        Block block = location.getBlock();

        if (CraftEngineBlocks.isCustomBlock(block)) {
            CraftEngineBlocks.remove(block);

        }

        try {
            org.bukkit.block.data.BlockData blockData = Bukkit.createBlockData(history.getOriginalBlock());
            block.setBlockData(blockData, false);
        } catch (Exception e) {
            Logger.error("Failed to parse block data: " + history.getOriginalBlock(), e);
            try {
                String materialName = history.getOriginalBlock().split("\\[")[0];
                Material material = Material.matchMaterial(materialName);
                if (material != null) {
                    block.setType(material, false);
                }
            } catch (Exception ex) {
                Logger.error("Failed to restore block, setting to AIR", ex);
                block.setType(Material.AIR, false);
            }
        }
    }

    @Override
    protected @NotNull CommandResultType perform(@NotNull CommandDispatch<CraftEngineConverter> commandDispatch) {
        StorageManager dataBaseManager = this.plugin.getStorageManager();
        ServerProfile serverProfile = this.plugin.getServerProfile();

        CommandSender sender = commandDispatch.getSender();
        if (!dataBaseManager.isEnabled()) {
            this.messageFormatter.sendMessage(Message.COMMAND__WORLD_CONVERTER__RESTORE__DATABASE_DISABLED, sender);
            return CommandResultType.SUCCESS;
        }

        boolean confirm = commandDispatch.hasFlag("confirm");

        int activeBlockConversions = serverProfile.getActiveBlockCount();
        int activeEntityConversions = serverProfile.getActiveEntityCount();
        int totalActiveConversions = activeBlockConversions + activeEntityConversions;

        if (totalActiveConversions == 0) {
            this.messageFormatter.sendMessage(Message.COMMAND__WORLD_CONVERTER__RESTORE__ALL__NONE, sender);
            return CommandResultType.SUCCESS;
        }

        Placeholder.Builder builder = Placeholder.builder();
        builder.register("count", String.valueOf(totalActiveConversions))
                .register("blocks", String.valueOf(activeBlockConversions))
                .register("entities", String.valueOf(activeEntityConversions));
        if (!confirm) {
            this.messageFormatter.sendMessage(Message.COMMAND__WORLD_CONVERTER__RESTORE__ALL__CONFIRM, sender, builder.build());
            return CommandResultType.SUCCESS;
        }

        // Two restores at once would read the same pages before either marked them reverted, and spawn every
        // entity twice.
        if (!this.running.compareAndSet(false, true)) {
            sender.sendMessage("A restore is already running; wait for it to finish.");
            return CommandResultType.SUCCESS;
        }

        this.messageFormatter.sendMessage(Message.COMMAND__WORLD_CONVERTER__RESTORE__ALL__START, sender, builder.build());

        Progress progress = new Progress(System.currentTimeMillis());
        this.restoreBlockPage(sender, builder, progress, 0L);

        return CommandResultType.SUCCESS;
    }

    /** Counters shared by the pages of one restore. */
    private record Progress(long startTime, AtomicInteger restoredBlocks, AtomicInteger restoredEntities,
                            AtomicInteger seenBlocks, AtomicInteger seenEntities) {

        private Progress(long startTime) {
            this(startTime, new AtomicInteger(), new AtomicInteger(), new AtomicInteger(), new AtomicInteger());
        }
    }

    /**
     * Restores one page of blocks and schedules the next.
     * <p>
     * The pages are read as the restore goes rather than up front. Reading them all first meant holding every record
     * in memory at once - on a world-sized conversion, more than the index it replaced - and scheduling one task per
     * fifty rows before any work began, which for a million blocks is twenty thousand tasks queued in advance.
     * <p>
     * Each row is restored on the thread that owns its chunk. On Folia that is the chunk's region; touching a chunk
     * from anywhere else throws, which used to stop a restore after its first page.
     */
    private void restoreBlockPage(CommandSender sender, Placeholder.Builder builder, Progress progress, long afterId) {
        StorageManager storage = this.plugin.getStorageManager();
        ServerProfile serverProfile = this.plugin.getServerProfile();
        FoliaCompatibilityManager scheduler = this.plugin.getFoliaCompatibilityManager();

        // Read off the main thread: a page per tick against a remote database would otherwise stall the server for
        // a round trip every tick, for as long as the restore runs.
        scheduler.runAsync(() -> this.guard(() -> {
            if (afterId == 0L) {
                // History is buffered for up to a minute before it is written; without this, a restore run soon
                // after a conversion reads none of it and leaves those blocks converted.
                storage.flushPending();
            }
            List<BlockHistory> page = storage.nextActiveBlockPage(afterId, PAGE_SIZE);
            if (page.isEmpty()) {
                this.restoreEntityPage(sender, builder, progress, 0L);
                return;
            }

            List<Long> restoredIds = Collections.synchronizedList(new ArrayList<>(page.size()));
            List<CompletableFuture<Void>> tasks = new ArrayList<>(page.size());
            long lastId = afterId;
            for (BlockHistory history : page) {
                progress.seenBlocks().incrementAndGet();
                if (history.getId() != null) {
                    lastId = Math.max(lastId, history.getId());
                }

                World world = Bukkit.getWorld(history.getWorldName());
                if (world == null) {
                    continue;
                }

                Location location = new Location(world, history.getBlockX(), history.getBlockY(), history.getBlockZ());
                tasks.add(scheduler.runAtLocationLaterComplatable(location, () -> {
                    try {
                        this.restoreBlock(location, history);
                        serverProfile.forgetBlock(history);
                        if (history.getId() != null) {
                            restoredIds.add(history.getId());
                        }
                        progress.restoredBlocks().incrementAndGet();
                    } catch (Exception e) {
                        Logger.error("Failed to restore block at " + location, e);
                    }
                }, 1L));
            }

            // A page that restored nothing would otherwise be read for ever, since nothing was marked reverted.
            long nextId = lastId > afterId ? lastId : afterId + PAGE_SIZE;
            CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).whenComplete((ignored, error) ->
                    scheduler.runAsync(() -> this.guard(() -> {
                        storage.markBlocksAsReverted(restoredIds);
                        this.restoreBlockPage(sender, builder, progress, nextId);
                    })));
        }));
    }

    private void restoreEntityPage(CommandSender sender, Placeholder.Builder builder, Progress progress, long afterId) {
        StorageManager storage = this.plugin.getStorageManager();
        ServerProfile serverProfile = this.plugin.getServerProfile();
        FoliaCompatibilityManager scheduler = this.plugin.getFoliaCompatibilityManager();

        scheduler.runAsync(() -> this.guard(() -> {
            List<EntityHistory> page = storage.nextActiveEntityPage(afterId, PAGE_SIZE);
            if (page.isEmpty()) {
                this.running.set(false);
                scheduler.runNextTick(() -> this.reportComplete(sender, builder, progress));
                return;
            }

            List<Long> restoredIds = Collections.synchronizedList(new ArrayList<>(page.size()));
            List<CompletableFuture<Void>> tasks = new ArrayList<>(page.size());
            long lastId = afterId;
            for (EntityHistory entityHistory : page) {
                progress.seenEntities().incrementAndGet();
                if (entityHistory.getId() != null) {
                    lastId = Math.max(lastId, entityHistory.getId());
                }

                Location location = entityHistory.getLocation();
                if (location == null || location.getWorld() == null) {
                    continue;
                }

                tasks.add(scheduler.runAtLocationLaterComplatable(location, () -> {
                    try {
                        // Built before the furniture is removed: NBT the server can no longer read would otherwise
                        // leave neither the furniture nor the original entity.
                        EntitySnapshot entitySnapshot = Bukkit.getEntityFactory().createEntitySnapshot(entityHistory.getNbt());
                        this.removeConvertedFurniture(location);
                        entitySnapshot.createEntity(location);

                        serverProfile.forgetEntity(entityHistory);
                        if (entityHistory.getId() != null) {
                            restoredIds.add(entityHistory.getId());
                        }
                        progress.restoredEntities().incrementAndGet();
                    } catch (Exception e) {
                        Logger.error("Failed to restore entity at " + location, e);
                    }
                }, 1L));
            }

            long nextId = lastId > afterId ? lastId : afterId + PAGE_SIZE;
            CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).whenComplete((ignored, error) ->
                    scheduler.runAsync(() -> this.guard(() -> {
                        storage.markEntitiesAsReverted(restoredIds);
                        this.restoreEntityPage(sender, builder, progress, nextId);
                    })));
        }));
    }

    /**
     * Removes the CraftEngine furniture that replaced the entity recorded at {@code entityLocation}, and only that.
     * <p>
     * The converters place furniture half a block below the entity they replace. Removing every furniture within a
     * block also removed whatever players had placed next to it since, which no history records.
     */
    private void removeConvertedFurniture(Location entityLocation) {
        Location placed = entityLocation.clone().add(0, -0.5, 0);
        Entity nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (Entity entity : placed.getWorld().getNearbyEntities(placed, 1, 1, 1)) {
            if (!CraftEngineFurniture.isFurniture(entity)) {
                continue;
            }
            double distance = entity.getLocation().distanceSquared(placed);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = entity;
            }
        }
        if (nearest != null) {
            CraftEngineFurniture.remove(nearest);
        }
    }

    /** Runs one step of a restore; if it fails, the restore ends and can be started again. */
    private void guard(Runnable step) {
        try {
            step.run();
        } catch (Throwable throwable) {
            this.running.set(false);
            Logger.error("The restore stopped on an error; run it again to restore what is left", throwable);
        }
    }

    private void reportComplete(CommandSender sender, Placeholder.Builder builder, Progress progress) {
        long endTime = System.currentTimeMillis();

        builder.register("restored", String.valueOf(progress.restoredBlocks().get() + progress.restoredEntities().get()))
                .register("restored_blocks", String.valueOf(progress.restoredBlocks().get()))
                .register("restored_entities", String.valueOf(progress.restoredEntities().get()))
                .register("total", String.valueOf(progress.seenBlocks().get() + progress.seenEntities().get()))
                .register("total_blocks", String.valueOf(progress.seenBlocks().get()))
                .register("total_entities", String.valueOf(progress.seenEntities().get()))
                .register("time", TimerBuilder.formatTimeAuto(endTime - progress.startTime()));
        this.messageFormatter.sendMessage(Message.COMMAND__WORLD_CONVERTER__RESTORE__ALL__COMPLETE, sender, builder.build());
    }
}