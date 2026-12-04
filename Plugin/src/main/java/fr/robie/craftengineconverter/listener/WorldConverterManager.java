package fr.robie.craftengineconverter.listener;

import fr.robie.craftengineconverter.CraftEngineConverter;
import fr.robie.craftengineconverter.api.database.StorageManager;
import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.api.history.BlockHistory;
import fr.robie.craftengineconverter.api.history.EntityHistory;
import fr.robie.craftengineconverter.api.manager.FoliaCompatibilityManager;
import fr.robie.craftengineconverter.api.profile.ServerProfile;
import fr.robie.craftengineconverter.api.progress.BukkitProgressBar;
import fr.robie.craftengineconverter.common.BlockStatesMapper;
import fr.robie.craftengineconverter.common.CraftEnginePlacementTracker;
import fr.robie.craftengineconverter.common.converter.WorldConverter;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import fr.robie.messageflow.logger.Logger;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.ItemFrame;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class WorldConverterManager implements Listener {
    private final Set<WorldConverter> converters = new HashSet<>();
    /**
     * Chunks already scanned this session, packed as x and z into one long per world.
     * <p>
     * A record per chunk carried a world-name reference and its own object header for two numbers, and nothing ever
     * evicts them - a server that stays up long enough to walk a million chunks paid tens of megabytes for a set of
     * "already looked at this". Two ints fit in a long exactly.
     */
    private final Map<String, LongOpenHashSet> processedChunksByWorld = new ConcurrentHashMap<>();
    private final CraftEnginePlacementTracker placementTracker;
    private final FoliaCompatibilityManager foliaCompatibilityManager;
    /**
     * Conversions still running, added as a chunk starts one and removed as it finishes.
     * <p>
     * Those two happen on different threads - a chunk is scanned on its region's thread, while the completion
     * callback runs on whichever thread finished the last batch - and the set is iterated by the status and
     * shutdown paths at the same time. An ArrayList corrupts under that, or throws part way through a walk.
     */
    private final Set<CompletableFuture<Void>> conversionTasks = ConcurrentHashMap.newKeySet();
    private final StorageManager storageManager;
    private final ServerProfile serverProfile;

    public WorldConverterManager(CraftEngineConverter plugin) {
        this.placementTracker = plugin.getPlacementTracker();
        this.foliaCompatibilityManager = plugin.getFoliaCompatibilityManager();
        this.storageManager = plugin.getStorageManager();
        this.serverProfile = plugin.getServerProfile();
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        this.processChunk(chunk, null);
    }

    private void processChunk(@NotNull Chunk chunk, @Nullable BukkitProgressBar progressBar) {
        int x = chunk.getX();
        int z = chunk.getZ();
        World world = chunk.getWorld();
        String worldName = world.getName();
        // isLoaded first: alreadyProcessed records the chunk as it answers, so a chunk that unloaded while it waited
        // for its batch would otherwise be marked done without being scanned, and skipped every time it loads again.
        if (!chunk.isLoaded() || this.alreadyProcessed(worldName, x, z)) {
            if (progressBar != null) {
                progressBar.increment();
            }
            return;
        }

        @NotNull Entity[] entities = chunk.getEntities();
        List<EntityHistory> entityHistories = new ArrayList<>();

        for (Entity entity : entities) {
            if (entity instanceof ItemDisplay || entity instanceof ArmorStand || entity instanceof ItemFrame) {
                Location loc = entity.getLocation();
                String locationJson = new com.google.gson.Gson().toJson(loc.serialize());
                String entityNbt = entity.getAsString();
                for (WorldConverter converter : this.converters) {

                    if (converter.convertEntity(entity)) {

                        // Every converted entity gets its own record, even where another one already stands at
                        // exactly the same spot: keyed by location alone, the second could never be restored.
                        if (entityNbt != null) {
                            EntityHistory entityHistory = new EntityHistory(
                                    null,
                                    locationJson,
                                    entityNbt,
                                    false
                            );
                            entityHistories.add(entityHistory);
                        }
                        break;
                    }
                }
            }
        }

        if (this.storageManager.isEnabled() && !entityHistories.isEmpty()) {
            for (EntityHistory entityHistory : entityHistories) {
                this.serverProfile.addEntityHistory(entityHistory);
            }
        }

        record BlockConversion(Location location, String ceEquivalent, String originalBlock) {
        }

        List<BlockConversion> conversions = new ArrayList<>();
        BlockStatesMapper blockStatesMapper = BlockStatesMapper.getInstance();
        
        int minHeight = world.getMinHeight();
        int maxHeight = world.getMaxHeight();
        
        List<Plugins> activePlugins = this.converters.stream().map(WorldConverter::getPlugin).toList();

        ChunkSnapshot snapshot = chunk.getChunkSnapshot(false, false, false);

        for (int cx = 0; cx < 16; cx++) {
            for (int cy = minHeight; cy < maxHeight; cy++) {
                for (int cz = 0; cz < 16; cz++) {
                    if (snapshot.getBlockType(cx, cy, cz).isAir()) continue;

                    BlockData bd = snapshot.getBlockData(cx, cy, cz);
                    
                    String foundCeEquivalent = null;
                    for (Plugins pluginType : activePlugins) {
                        foundCeEquivalent = blockStatesMapper.getCeEquivalent(pluginType, bd);
                        if (foundCeEquivalent != null) break;
                    }

                    if (foundCeEquivalent != null) {
                        int bx = (x << 4) + cx;
                        int bz = (z << 4) + cz;
                        
                        if (!this.serverProfile.isBlockConverted(worldName, bx, cy, bz)) {
                            Block block = chunk.getBlock(cx, cy, cz);
                            if (!CraftEngineBlocks.isCustomBlock(block)) {
                                conversions.add(new BlockConversion(block.getLocation(), foundCeEquivalent, bd.getAsString()));
                            }
                        }
                    }
                }
            }
        }

        if (conversions.isEmpty()) {
            if (progressBar != null) {
                progressBar.increment();
            }
            return;
        }

        final int BATCH_SIZE = 50;
        List<CompletableFuture<Void>> batchFutures = new ArrayList<>();

        for (int i = 0; i < conversions.size(); i += BATCH_SIZE) {
            final int end = Math.min(i + BATCH_SIZE, conversions.size());
            final List<BlockConversion> batch = new ArrayList<>(conversions.subList(i, end));
            final long tickDelay = i / BATCH_SIZE;

            CompletableFuture<Void> batchFuture = this.foliaCompatibilityManager.runLaterComplatable(() -> {
                for (BlockConversion conversion : batch) {
                    try {
                        this.placementTracker.placeBlock(conversion.ceEquivalent(), conversion.location());

                        if (this.storageManager.isEnabled()) {
                            Location loc = conversion.location();
                            BlockHistory history = new BlockHistory(
                                    null,
                                    loc.getWorld().getName(),
                                    loc.getChunk().getX(),
                                    loc.getChunk().getZ(),
                                    loc.getBlockX(),
                                    loc.getBlockY(),
                                    loc.getBlockZ(),
                                    conversion.originalBlock(),
                                    false
                            );
                            this.serverProfile.addBlockHistory(history);
                        }
                    } catch (Exception e) {
                        Logger.error("error placing converted block at " + conversion.location(), e);
                    }
                }
            }, tickDelay);
            batchFutures.add(batchFuture);
        }

        CompletableFuture<Void> allBatchesDone = CompletableFuture.allOf(batchFutures.toArray(new CompletableFuture[0]));
        this.conversionTasks.add(allBatchesDone);
        allBatchesDone.whenComplete((res, ex) -> {
            this.conversionTasks.remove(allBatchesDone);
            if (progressBar != null) {
                progressBar.increment();
            }
            if (ex != null) {
                Logger.error("[WorldConverterManager] Error during chunk conversion at " + worldName + " " + x + "," + z, ex);
            }
        });
    }

    /**
     * Execute chunk conversion with custom throttling.
     *
     * @param chunksPerTick Number of chunks to process per tick (recommended: 5-20)
     * @param progressBar   Progress bar to update
     * @return CompletableFuture that completes when all chunks are scheduled for processing
     */
    public CompletableFuture<Void> executeChunckWithThrottling(int chunksPerTick, BukkitProgressBar progressBar) {
        List<World> worlds = Bukkit.getServer().getWorlds();
        List<Chunk> allChunks = new ArrayList<>();

        for (var world : worlds) {
            allChunks.addAll(List.of(world.getLoadedChunks()));
        }

        List<CompletableFuture<Void>> schedulingFutures = new ArrayList<>();

        for (int i = 0; i < allChunks.size(); i += chunksPerTick) {
            final int batchEnd = Math.min(i + chunksPerTick, allChunks.size());
            final List<Chunk> batch = allChunks.subList(i, batchEnd);

            long tickDelay = (i / chunksPerTick);

            CompletableFuture<Void> scheduledTask = this.foliaCompatibilityManager.runLaterComplatable(() -> {
                for (Chunk chunk : batch) {
                    this.processChunk(chunk, progressBar);
                }
            }, tickDelay);

            schedulingFutures.add(scheduledTask);
        }

        return CompletableFuture.allOf(schedulingFutures.toArray(new CompletableFuture[0]));
    }

    public void registerConverter(WorldConverter converter) {
        this.converters.add(converter);
    }

    /**
     * Whether this chunk has been scanned before, marking it scanned if not.
     *
     * @return true when it had already been seen
     */
    private boolean alreadyProcessed(String worldName, int chunkX, int chunkZ) {
        LongOpenHashSet processed = this.processedChunksByWorld.computeIfAbsent(worldName, world -> new LongOpenHashSet());
        long key = ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
        synchronized (processed) {
            return !processed.add(key);
        }
    }

    public void clearProcessedChunks() {
        this.processedChunksByWorld.clear();
    }

    /**
     * Get the number of processed chunks
     */
    public int getProcessedChunksCount() {
        int total = 0;
        for (LongOpenHashSet processed : this.processedChunksByWorld.values()) {
            synchronized (processed) {
                total += processed.size();
            }
        }
        return total;
    }

    /**
     * Get conversion statistics
     */
    public CraftEnginePlacementTracker getPlacementTracker() {
        return this.placementTracker;
    }

    /**
     * Wait for all conversion tasks to complete
     *
     * @return CompletableFuture that completes when all tasks are done
     */
    public CompletableFuture<Void> awaitAllConversions() {
        if (this.conversionTasks.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }

        CompletableFuture<?>[] tasksArray = this.conversionTasks.stream()
                .filter(Objects::nonNull)
                .toArray(CompletableFuture[]::new);

        if (tasksArray.length == 0) {
            return CompletableFuture.completedFuture(null);
        }

        return CompletableFuture.allOf(tasksArray)
                .exceptionally(ex -> {
                    Logger.error("Some conversion tasks failed", ex);
                    return null;
                });
    }

    /**
     * Get the number of pending conversion tasks
     */
    public int getPendingTasksCount() {
        return this.conversionTasks.size();
    }

    /**
     * Cancel all pending conversion tasks
     */
    public void cancelAllConversions() {
        for (CompletableFuture<Void> task : this.conversionTasks) {
            if (task != null) {
                try {
                    task.cancel(true);
                } catch (Exception e) {
                    Logger.error("Error while cancelling a conversion task", e);
                }
            }
        }
        this.conversionTasks.clear();
    }
}
