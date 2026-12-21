package fr.robie.craftengineconverter.command;

import fr.robie.craftengineconverter.CraftEngineConverter;
import fr.robie.craftengineconverter.api.builder.TimerBuilder;
import fr.robie.craftengineconverter.api.database.StorageManager;
import fr.robie.craftengineconverter.api.format.Message;
import fr.robie.craftengineconverter.api.history.BlockHistory;
import fr.robie.craftengineconverter.api.history.EntityHistory;
import fr.robie.craftengineconverter.api.history.EntityNbt;
import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.api.manager.FoliaCompatibilityManager;
import fr.robie.craftengineconverter.api.profile.ServerProfile;
import fr.robie.craftengineconverter.common.CraftEngineConverterPlugin;
import fr.robie.craftengineconverter.common.permission.Permission;
import fr.robie.craftengineconverter.common.records.LegacyItemFrame;
import fr.robie.craftengineconverter.hooks.itemsadder.ItemsAdderLegacyFrames;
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
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class CraftEngineConverterCommandWorldConverterRestore extends SubCommand<CraftEngineConverter> {
    /** Rows restored per scheduled tick. */
    private static final int PAGE_SIZE = 50;
    /**
     * The longest a page's region tasks may take. A task that never runs, say in a world unloaded meanwhile, would
     * otherwise hold the restore open for good, and with it the guard against a second one.
     */
    private static final long PAGE_TIMEOUT_MINUTES = 5;

    private final MessageFormatter<CraftEngineConverterPlugin, ?> messageFormatter;
    private final AtomicBoolean running = new AtomicBoolean();

    public CraftEngineConverterCommandWorldConverterRestore(CraftEngineConverter plugin) {
        super(plugin, "restore", "r");
        this.messageFormatter = plugin.getMessageFormatter();
        this.setPermission(Permission.COMMAND_WORLDCONVERTER_RESTORE.asPermission());
        this.addFlag("confirm");
    }

    /** What restoring one block did. */
    private enum BlockRestore {
        /** The original block is back. */
        RESTORED,
        /** The converted block is no longer there, so there is nothing to restore; the record is done with. */
        GONE,
        /** The original block could not be rebuilt; the converted block is left and the record kept for a retry. */
        FAILED
    }

    /**
     * Restores a block to its original state, if the CraftEngine block the conversion placed is still there.
     * <p>
     * A conversion always places a CraftEngine block. When something else is there now, a player mined or replaced
     * it since; putting the original block back would hand out a second copy of it, or overwrite their build.
     *
     * @param location The location of the block
     * @param history  The block history containing the original block data
     */
    private BlockRestore restoreBlock(Location location, BlockHistory history) {
        Block block = location.getBlock();
        if (!CraftEngineBlocks.isCustomBlock(block)) {
            return BlockRestore.GONE;
        }

        org.bukkit.block.data.BlockData blockData;
        try {
            blockData = Bukkit.createBlockData(history.getOriginalBlock());
        } catch (Exception e) {
            Logger.error("Failed to parse block data: " + history.getOriginalBlock(), e);
            Material material = Material.matchMaterial(history.getOriginalBlock().split("\\[")[0]);
            if (material == null || !material.isBlock()) {
                Logger.error("Cannot restore the block at " + location + ": '" + history.getOriginalBlock()
                        + "' is not a block; the converted block is left in place");
                return BlockRestore.FAILED;
            }
            blockData = material.createBlockData();
        }

        CraftEngineBlocks.remove(block);
        block.setBlockData(blockData, false);
        return BlockRestore.RESTORED;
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
            this.messageFormatter.sendMessage(Message.COMMAND__WORLD_CONVERTER__RESTORE__ALL__ALREADY_RUNNING, sender);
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
        scheduler.runAsync(() -> this.guard(sender, () -> {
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
            // Set once the page is given up on, so a task that runs after its timeout restores nothing unrecorded.
            AtomicBoolean abandoned = new AtomicBoolean();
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
                    if (abandoned.get()) {
                        return;
                    }
                    try {
                        BlockRestore result = this.restoreBlock(location, history);
                        if (result == BlockRestore.FAILED) {
                            return;
                        }
                        serverProfile.forgetBlock(history);
                        if (history.getId() != null) {
                            restoredIds.add(history.getId());
                        }
                        if (result == BlockRestore.RESTORED) {
                            progress.restoredBlocks().incrementAndGet();
                        }
                    } catch (Exception e) {
                        Logger.error("Failed to restore block at " + location, e);
                    }
                }, 1L));
            }

            // A page that restored nothing would otherwise be read for ever, since nothing was marked reverted.
            long nextId = lastId > afterId ? lastId : afterId + PAGE_SIZE;
            CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new))
                    .orTimeout(PAGE_TIMEOUT_MINUTES, TimeUnit.MINUTES)
                    .whenComplete((ignored, error) -> scheduler.runAsync(() -> this.guard(sender, () -> {
                        abandoned.set(true);
                        // Marked even on a timeout: what was restored stays restored, and must not be again.
                        storage.markBlocksAsReverted(List.copyOf(restoredIds));
                        if (error != null) {
                            throw new IllegalStateException("A page of blocks did not finish restoring", error);
                        }
                        this.restoreBlockPage(sender, builder, progress, nextId);
                    })));
        }));
    }

    private void restoreEntityPage(CommandSender sender, Placeholder.Builder builder, Progress progress, long afterId) {
        StorageManager storage = this.plugin.getStorageManager();
        ServerProfile serverProfile = this.plugin.getServerProfile();
        FoliaCompatibilityManager scheduler = this.plugin.getFoliaCompatibilityManager();

        scheduler.runAsync(() -> this.guard(sender, () -> {
            List<EntityHistory> page = storage.nextActiveEntityPage(afterId, PAGE_SIZE);
            if (page.isEmpty()) {
                this.running.set(false);
                scheduler.runNextTick(() -> this.reportComplete(sender, builder, progress));
                return;
            }

            List<Long> restoredIds = Collections.synchronizedList(new ArrayList<>(page.size()));
            // Set once the page is given up on, so a task that runs after its timeout restores nothing unrecorded.
            AtomicBoolean abandoned = new AtomicBoolean();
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
                    if (abandoned.get()) {
                        return;
                    }
                    try {
                        // Built before the furniture is removed: NBT the server can no longer read would otherwise
                        // leave neither the furniture nor the original entity.
                        EntityNbt.Prepared original = this.prepareOriginal(entityHistory.getNbt(), location);
                        this.removeConvertedFurniture(location);
                        original.spawn(location);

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
            CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new))
                    .orTimeout(PAGE_TIMEOUT_MINUTES, TimeUnit.MINUTES)
                    .whenComplete((ignored, error) -> scheduler.runAsync(() -> this.guard(sender, () -> {
                        abandoned.set(true);
                        storage.markEntitiesAsReverted(List.copyOf(restoredIds));
                        if (error != null) {
                            throw new IllegalStateException("A page of entities did not finish restoring", error);
                        }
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

    /**
     * How to bring back the entity a row recorded. An ItemsAdder item frame an older build recorded without its own
     * data is placed again through ItemsAdder, by its furniture id, while ItemsAdder runs; anything else comes back
     * from its recorded NBT.
     */
    private EntityNbt.Prepared prepareOriginal(String nbt, Location location) {
        if (EntityNbt.isHangingWithoutItsData(nbt)) {
            LegacyItemFrame frame = LegacyItemFrame.parse(nbt, location.getX(), location.getY(), location.getZ());
            if (frame != null && Plugins.ITEMS_ADDER.isEnabled()) {
                return ItemsAdderLegacyFrames.prepare(frame, location.getWorld());
            }
            if (frame != null) {
                throw new IllegalArgumentException("This ItemsAdder item frame (" + frame.furnitureId() + ") was recorded "
                        + "by an older build without its item and facing; enable ItemsAdder and run the restore again to "
                        + "have ItemsAdder place it back");
            }
        }
        return EntityNbt.prepare(nbt, location.getWorld());
    }

    /** Runs one step of a restore; if it fails, the restore ends, says so, and can be started again. */
    private void guard(CommandSender sender, Runnable step) {
        try {
            step.run();
        } catch (Throwable throwable) {
            this.running.set(false);
            Logger.error("The restore stopped on an error; run it again to restore what is left", throwable);
            this.plugin.getFoliaCompatibilityManager().runNextTick(() ->
                    this.messageFormatter.sendMessage(Message.COMMAND__WORLD_CONVERTER__RESTORE__ALL__FAILED, sender));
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