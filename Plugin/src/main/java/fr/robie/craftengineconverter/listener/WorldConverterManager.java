package fr.robie.craftengineconverter.listener;

import fr.robie.craftengineconverter.CraftEngineConverter;
import fr.robie.craftengineconverter.api.database.StorageManager;
import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.api.history.EntityNbt;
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
import org.bukkit.event.world.EntitiesLoadEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class WorldConverterManager implements Listener {
    /**
     * In registration order. A block or entity two plugins both claim goes to the first converter that takes it, so a
     * HashSet's order made which one won change from one start to the next.
     */
    private final Set<WorldConverter> converters = new LinkedHashSet<>();
    /**
     * Chunks already scanned this session, packed as x and z into one long per world.
     * <p>
     * A record per chunk carried a world-name reference and its own object header for two numbers, and nothing ever
     * evicts them - a server that stays up long enough to walk a million chunks paid tens of megabytes for a set of
     * "already looked at this". Two ints fit in a long exactly.
     */
    private final Map<String, LongOpenHashSet> processedChunksByWorld = new ConcurrentHashMap<>();
    /**
     * Chunks whose entities were scanned this session, kept apart from {@link #processedChunksByWorld}: since 1.17 a
     * chunk's entities load on their own, usually after the chunk itself, so the two are scanned at different times.
     */
    private final Map<String, LongOpenHashSet> processedEntityChunksByWorld = new ConcurrentHashMap<>();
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
    /**
     * Which world conversion run is current. Cancelling a run's futures does not unschedule the chunk tasks it has
     * already queued, so each task checks this instead and does nothing once its run has been replaced.
     */
    private final java.util.concurrent.atomic.AtomicInteger currentRun = new java.util.concurrent.atomic.AtomicInteger();

    public WorldConverterManager(CraftEngineConverter plugin) {
        this.placementTracker = plugin.getPlacementTracker();
        this.foliaCompatibilityManager = plugin.getFoliaCompatibilityManager();
        this.storageManager = plugin.getStorageManager();
        this.serverProfile = plugin.getServerProfile();
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        // A chunk generated just now holds nothing another plugin placed, so scanning its every block is wasted
        // work, paid on each step of exploration. It is not marked scanned: it is looked at when it next loads.
        if (event.isNewChunk()) {
            return;
        }
        Chunk chunk = event.getChunk();
        this.processChunk(chunk, null, NO_RUN);
    }

    /**
     * Converts a chunk's entities once they are in the world. At {@link ChunkLoadEvent} they usually are not yet, and
     * reading them there found nothing, after which the chunk counted as done and its furniture was never converted.
     * The work waits a tick so it does not add and remove entities while the server is still loading them.
     */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        List<Entity> entities = List.copyOf(event.getEntities());
        if (entities.isEmpty()) {
            return;
        }
        Chunk chunk = event.getChunk();
        World world = chunk.getWorld();
        int x = chunk.getX();
        int z = chunk.getZ();
        Location anchor = new Location(world, (x << 4) + 8, 0, (z << 4) + 8);
        this.foliaCompatibilityManager.runAtLocationLaterComplatable(anchor, () -> {
            if (world.isChunkLoaded(x, z)) {
                this.processEntities(world.getName(), x, z, entities);
            }
        }, 1L);
    }

    /** Marks a chunk scanned outside any /cec worldconverter run (a chunk load), which no --force can replace. */
    private static final int NO_RUN = -1;

    private void processChunk(@NotNull Chunk chunk, @Nullable BukkitProgressBar progressBar, int run) {
        int x = chunk.getX();
        int z = chunk.getZ();
        World world = chunk.getWorld();
        String worldName = world.getName();
        // isLoaded first: alreadyProcessed records the chunk as it answers, so a chunk that unloaded while it waited
        // for its batch would otherwise be marked done without being scanned, and skipped every time it loads again.
        if (!chunk.isLoaded()) {
            if (progressBar != null) {
                progressBar.increment();
            }
            return;
        }
        // Entities not loaded yet are left to onEntitiesLoad, which runs once they are.
        if (chunk.isEntitiesLoaded()) {
            this.processEntities(worldName, x, z, Arrays.asList(chunk.getEntities()));
        }
        if (this.alreadyProcessed(this.processedChunksByWorld, worldName, x, z)) {
            if (progressBar != null) {
                progressBar.increment();
            }
            return;
        }

        this.processBlocks(chunk, progressBar, run);
    }

    /** Converts the furniture-like entities of one chunk, the first time that chunk's entities are seen. */
    private void processEntities(String worldName, int x, int z, List<Entity> entities) {
        if (this.alreadyProcessed(this.processedEntityChunksByWorld, worldName, x, z)) {
            return;
        }
        List<EntityHistory> entityHistories = new ArrayList<>();

        for (Entity entity : entities) {
            if (!entity.isValid()) {
                continue;
            }
            if (entity instanceof ItemDisplay || entity instanceof ArmorStand || entity instanceof ItemFrame) {
                Location loc = entity.getLocation();
                String locationJson = new com.google.gson.Gson().toJson(loc.serialize());
                String entityNbt = EntityNbt.capture(entity);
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
    }

    private void processBlocks(@NotNull Chunk chunk, @Nullable BukkitProgressBar progressBar, int run) {
        int x = chunk.getX();
        int z = chunk.getZ();
        World world = chunk.getWorld();
        String worldName = world.getName();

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

            // Every block of the batch is in this chunk, so the chunk's own region thread places them all. The
            // global scheduler cannot: on Folia, touching a block from there throws.
            CompletableFuture<Void> batchFuture = this.foliaCompatibilityManager.runAtLocationLaterComplatable(batch.getFirst().location(), () -> {
                // A batch the replaced run already queued: the new run rescans this chunk and places these itself,
                // so placing them too would record every block twice.
                if (run != NO_RUN && run != this.currentRun.get()) {
                    return;
                }
                for (BlockConversion conversion : batch) {
                    try {
                        // The scan may be a couple of seconds old by now: a block mined or changed since is not the
                        // one that was scanned, and converting it would record the wrong original.
                        Block block = conversion.location().getBlock();
                        if (!block.getBlockData().getAsString().equals(conversion.originalBlock())
                                || CraftEngineBlocks.isCustomBlock(block)) {
                            continue;
                        }
                        if (!this.placementTracker.placeBlock(conversion.ceEquivalent(), conversion.location())) {
                            continue;
                        }

                        if (this.storageManager.isEnabled()) {
                            Location loc = conversion.location();
                            BlockHistory history = new BlockHistory(
                                    null,
                                    worldName,
                                    x,
                                    z,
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
            }, Math.max(1L, tickDelay));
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
        record ChunkPosition(World world, int x, int z) {
        }

        // Positions rather than Chunk objects: a chunk can unload in the ticks before its turn, and is looked up
        // again on its own region thread when that turn comes.
        List<ChunkPosition> allChunks = new ArrayList<>();
        for (World world : Bukkit.getServer().getWorlds()) {
            for (Chunk chunk : world.getLoadedChunks()) {
                allChunks.add(new ChunkPosition(world, chunk.getX(), chunk.getZ()));
            }
        }

        List<CompletableFuture<Void>> schedulingFutures = new ArrayList<>();
        int run = this.currentRun.get();

        for (int i = 0; i < allChunks.size(); i++) {
            ChunkPosition position = allChunks.get(i);
            long tickDelay = 1L + (i / Math.max(1, chunksPerTick));
            Location anchor = new Location(position.world(), (position.x() << 4) + 8, 0, (position.z() << 4) + 8);

            // Each chunk is scanned on the thread that owns it. On Folia, reading a chunk's entities or blocks from
            // the global scheduler throws.
            CompletableFuture<Void> scheduledTask = this.foliaCompatibilityManager.runAtLocationLaterComplatable(anchor, () -> {
                if (run != this.currentRun.get()) {
                    return;
                }
                try {
                    if (!position.world().isChunkLoaded(position.x(), position.z())) {
                        if (progressBar != null) {
                            progressBar.increment();
                        }
                        return;
                    }
                    this.processChunk(position.world().getChunkAt(position.x(), position.z()), progressBar, run);
                } catch (Exception e) {
                    // processChunk only counts the chunk once it is done with it; count a failed one too, or the
                    // progress never reaches its total.
                    if (progressBar != null) {
                        progressBar.increment();
                    }
                    Logger.error("Failed to scan chunk " + position.x() + "," + position.z()
                            + " in " + position.world().getName(), e);
                }
            }, tickDelay);

            schedulingFutures.add(scheduledTask);
        }

        return CompletableFuture.allOf(schedulingFutures.toArray(new CompletableFuture[0]));
    }

    /** The plugins a world converter is registered for; none when world-converter.yml disables the feature. */
    public List<Plugins> getActivePlugins() {
        return this.converters.stream().map(WorldConverter::getPlugin).toList();
    }

    public void registerConverter(WorldConverter converter) {
        this.converters.add(converter);
    }

    /**
     * Whether this chunk has been scanned before, marking it scanned if not.
     *
     * @return true when it had already been seen
     */
    private boolean alreadyProcessed(Map<String, LongOpenHashSet> processedByWorld, String worldName, int chunkX, int chunkZ) {
        LongOpenHashSet processed = processedByWorld.computeIfAbsent(worldName, world -> new LongOpenHashSet());
        long key = ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
        synchronized (processed) {
            return !processed.add(key);
        }
    }

    public void clearProcessedChunks() {
        this.processedChunksByWorld.clear();
        this.processedEntityChunksByWorld.clear();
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
        this.currentRun.incrementAndGet();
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
