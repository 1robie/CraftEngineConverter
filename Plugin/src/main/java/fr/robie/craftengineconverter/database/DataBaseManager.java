package fr.robie.craftengineconverter.database;

import fr.maxlego08.sarah.*;
import fr.maxlego08.sarah.database.DatabaseType;
import fr.maxlego08.sarah.logger.JULogger;
import fr.maxlego08.sarah.logger.Logger;
import fr.robie.craftengineconverter.api.database.StorageManager;
import fr.robie.craftengineconverter.api.database.StorageType;
import fr.robie.craftengineconverter.api.history.BlockHistory;
import fr.robie.craftengineconverter.api.history.EntityHistory;
import fr.robie.craftengineconverter.api.manager.FileCacheManager;
import fr.robie.craftengineconverter.common.CraftEngineConverterPlugin;
import fr.robie.craftengineconverter.database.migrations.WorldBlockConverterHistorical;
import fr.robie.craftengineconverter.database.migrations.WorldEntityConverterHistorical;
import fr.robie.craftengineconverter.database.migrations.WorldEntityConverterHistoricalLongNbt;
import fr.robie.craftengineconverter.utils.TypedCache;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.NonNull;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public class DataBaseManager implements StorageManager {
    private final CraftEngineConverterPlugin plugin;
    private volatile boolean isEnabled = true;
    private RequestHelper requestHelper;

    private final Map<Class<?>, TypedCache<?>> caches = new ConcurrentHashMap<>();

    private static final int MAX_BATCH_SIZE = 250; // Max rows per INSERT
    private static final long SAVE_INTERVAL_TICKS = 1200L; // 1 minute; only a floor, overflow drains sooner
    /** Ceiling on one save cycle, so a large backlog cannot monopolise the connection in a single pass. */
    private static final int MAX_OBJECTS_PER_SAVE = 25_000;
    /** Pending rows that trigger a drain without waiting for the next cycle. */
    private static final int OVERFLOW_THRESHOLD = 2_000;
    /** How long an SQLite connection waits for another one's lock before giving up. */
    private static final int SQLITE_BUSY_TIMEOUT_MS = 10_000;

    public DataBaseManager(CraftEngineConverterPlugin plugin) {
        this.plugin = plugin;

        // Initialize caches for different types

        this.caches.put(BlockHistory.class, new TypedCache<>(BlockHistory.class,
                batch -> this.requestHelper.insertMultiple("world_block_converter_historical", BlockHistory.class, batch),
                MAX_BATCH_SIZE,
                history -> history.getWorldName() + ":" +
                        history.getChunkX() + ":" +
                        history.getChunkZ() + ":" +
                        history.getBlockX() + ":" +
                        history.getBlockY() + ":" +
                        history.getBlockZ()
        ));
        this.caches.put(EntityHistory.class, new TypedCache<>(EntityHistory.class,
                batch -> this.requestHelper.insertMultiple("world_entity_converter_historical", EntityHistory.class, batch),
                MAX_BATCH_SIZE,
                // Location alone is not unique: two entities at the same spot would overwrite each other's row. The
                // whole NBT rather than its hash, which two different entities can share.
                history -> history.getLocationString() + "#" + history.getNbt()
        ));

    }

    /**
     * Gets a TypedCache for a specific type.
     *
     * @param clazz The class type
     * @param <T>   The type parameter
     * @return The TypedCache instance
     */
    @SuppressWarnings("unchecked")
    private <T> TypedCache<T> getCache(Class<T> clazz) {
        TypedCache<?> cache = this.caches.get(clazz);
        if (cache == null) {
            throw new IllegalArgumentException("No cache defined for type: " + clazz.getName());
        }
        return (TypedCache<T>) cache;
    }


    @Override
    public void loadDatabase() {

        MigrationManager.setMigrationTableName("cec_migrations");
        MigrationManager.registerMigration(new WorldBlockConverterHistorical());
        MigrationManager.registerMigration(new WorldEntityConverterHistorical());
        MigrationManager.registerMigration(new WorldEntityConverterHistoricalLongNbt());

        File file = new File(this.plugin.getDataFolder(), "database-config.yml");
        if (!file.exists()) {
            this.plugin.saveResource("database-config.yml", false);
        }
        Optional<YamlConfiguration> optionalDatabaseConfiguration = FileCacheManager.getYamlCache().getData(file.toPath());
        if (optionalDatabaseConfiguration.isEmpty()) {
            fr.robie.messageflow.logger.Logger.warn("Cannot load database configuration file.");
            this.isEnabled = false;
            return;
        }
        YamlConfiguration databaseConfiguration = optionalDatabaseConfiguration.get();

        String user = databaseConfiguration.getString("user", "homestead");
        String password = databaseConfiguration.getString("password", "secret");
        String host = databaseConfiguration.getString("host", "192.168.10.10");
        String dataBase = databaseConfiguration.getString("database", "homestead_db");
        String prefix = databaseConfiguration.getString("table-prefix", "cec_");
        int port = databaseConfiguration.getInt("port", 3306);
        boolean enableDebug = databaseConfiguration.getBoolean("debug", false);

        String storageType = databaseConfiguration.getString("storage-type", "SQLITE");
        StorageType type = StorageType.SQLITE;
        try {
            type = StorageType.valueOf(storageType.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
        }
        Logger logger = JULogger.from(this.plugin.getLogger());
        DatabaseConnection databaseConnection;
        switch (type) {
            case MYSQL -> {
                databaseConnection = new MySqlConnection(new DatabaseConfiguration(prefix, user, password, port, host, dataBase, enableDebug, DatabaseType.MYSQL), logger);
            }
            case MARIADB -> {
                databaseConnection = new MariaDbConnection(new DatabaseConfiguration(prefix, user, password, port, host, dataBase, enableDebug, DatabaseType.MARIADB), logger);
            }
            case SQLITE -> {
                SqliteConnection sqlite = new SqliteConnection(new DatabaseConfiguration(prefix, user, password, port, host, dataBase, enableDebug, DatabaseType.SQLITE), this.plugin.getDataFolder(), logger);
                // History is written from async drains while a restore or the startup index reads it. In SQLite's
                // default journal a reader and a writer exclude each other, and the loser fails at once with
                // SQLITE_BUSY; WAL lets them overlap, and the timeout makes two writers wait instead of failing.
                sqlite.setJournalMode("WAL");
                sqlite.setBusyTimeout(SQLITE_BUSY_TIMEOUT_MS);
                databaseConnection = sqlite;
            }
            default -> {
                fr.robie.messageflow.logger.Logger.info("You are not using a database.");
                this.isEnabled = false;
                return;
            }
        }

        this.requestHelper = new RequestHelper(databaseConnection, logger);

        if (!databaseConnection.isValid()) {
            fr.robie.messageflow.logger.Logger.error("Unable to connect to database !");
            this.isEnabled = false;
            return;
        } else {
            fr.robie.messageflow.logger.Logger.info("The database connection is valid ! (" + (type == StorageType.SQLITE ? "SQLITE" : databaseConnection.getDatabaseConfiguration().getHost()) + ")");
        }

        try {
            MigrationManager.setDatabaseConfiguration(databaseConnection.getDatabaseConfiguration());
            MigrationManager.execute(databaseConnection, logger);
        } catch (Exception e) {
            // Without its tables, every write would fail and pile up in memory: run without history instead.
            fr.robie.messageflow.logger.Logger.error("Could not create the database tables; conversion history is disabled.", e);
            this.isEnabled = false;
            return;
        }

        for (TypedCache<?> cache : this.caches.values()) {
            cache.onOverflow(OVERFLOW_THRESHOLD, () -> this.drainSoon(cache));
        }
        this.plugin.getFoliaCompatibilityManager().runTimerAsync(this::saveAll, SAVE_INTERVAL_TICKS, SAVE_INTERVAL_TICKS);
    }

    /**
     * Saves all cached objects to database in batches.
     * Processes up to MAX_BATCH_SIZE objects per type per execution.
     */
    private void saveAll() {
        if (!this.isEnabled) {
            return;
        }

        for (TypedCache<?> cache : this.caches.values()) {
            cache.drain(MAX_OBJECTS_PER_SAVE);
        }
    }

    /**
     * Drains a cache off the main thread as soon as it has built up, instead of waiting for the next save.
     * <p>
     * A conversion produces rows far faster than one scheduled cycle used to remove them, so the buffer grew for as
     * long as the conversion ran - holding every pending row, and its key, in memory the whole time.
     */
    private void drainSoon(TypedCache<?> cache) {
        this.plugin.getFoliaCompatibilityManager().runAsync(() -> cache.drain(MAX_OBJECTS_PER_SAVE));
    }

    /**
     * Adds a BlockHistory object to the cache for later batch insertion.
     *
     * @param blockHistory The BlockHistory to cache
     */
    @Override
    public void upsertBlockHistory(@NonNull BlockHistory blockHistory) {
        if (!this.isEnabled) {
            return;
        }
        this.getCache(BlockHistory.class).add(blockHistory);
    }

    @Override
    public void upsertEntityHistory(@NotNull EntityHistory entityHistory) {
        if (!this.isEnabled) {
            return;
        }
        this.getCache(EntityHistory.class).add(entityHistory);
    }

    @Override
    public void flushPending() {
        if (!this.isEnabled) {
            return;
        }
        for (TypedCache<?> cache : this.caches.values()) {
            cache.flush();
        }
    }

    /**
     * Forces immediate save of all cached objects.
     * Should be called during plugin shutdown.
     */
    @Override
    public void close() {
        if (!this.isEnabled) {
            return;
        }

        for (TypedCache<?> cache : this.caches.values()) {
            cache.flush();
        }
    }

    @Override
    public void markBlockAsReverted(@NonNull BlockHistory blockHistory) {
        if (!this.isEnabled) {
            return;
        }

        this.requestHelper.update("world_block_converter_historical", schema -> {
            schema.bool("reverted", true);
            schema.where("world_name", blockHistory.getWorldName());
            schema.where("block_x", blockHistory.getBlockX());
            schema.where("block_y", blockHistory.getBlockY());
            schema.where("block_z", blockHistory.getBlockZ());
            schema.where("reverted", false);
            if (blockHistory.getId() != null) {
                schema.where("id", blockHistory.getId());
            }
        });
    }

    @Override
    public void markEntityAsReverted(@NotNull EntityHistory entityHistory) {
        if (!this.isEnabled) {
            return;
        }

        this.requestHelper.update("world_entity_converter_historical", schema -> {
            schema.bool("reverted", true);
            schema.where("location", entityHistory.getLocationString());
            schema.where("nbt", entityHistory.getNbt());
            schema.where("reverted", false);
            if (entityHistory.getId() != null) {
                schema.where("id", entityHistory.getId());
            }
        });
    }

    /** Delegated so the raw SQL can be exercised against a real database without a plugin around it. */
    private ConversionHistoryQueries queries() {
        return new ConversionHistoryQueries(() -> this.requestHelper.getConnection().getConnection());
    }

    @Override
    public void forEachActiveBlockPosition(@NotNull BlockPositionConsumer consumer) {
        if (!this.isEnabled) {
            return;
        }
        this.queries().forEachActiveBlockPosition(consumer);
    }

    @Override
    public void forEachActiveEntityLocation(@NotNull java.util.function.Consumer<String> consumer) {
        if (!this.isEnabled) {
            return;
        }
        this.queries().forEachActiveEntityLocation(consumer);
    }

    @Override
    public @NotNull List<BlockHistory> nextActiveBlockPage(long afterId, int limit) {
        return this.isEnabled ? this.queries().nextActiveBlockPage(afterId, limit) : List.of();
    }

    @Override
    public @NotNull List<EntityHistory> nextActiveEntityPage(long afterId, int limit) {
        return this.isEnabled ? this.queries().nextActiveEntityPage(afterId, limit) : List.of();
    }

    @Override
    public void markBlocksAsReverted(@NotNull java.util.Collection<Long> ids) {
        if (this.isEnabled) {
            this.queries().markBlocksAsReverted(ids);
        }
    }

    @Override
    public void markEntitiesAsReverted(@NotNull java.util.Collection<Long> ids) {
        if (this.isEnabled) {
            this.queries().markEntitiesAsReverted(ids);
        }
    }

    @Override
    public void markAllBlocksAsReverted() {
        if (this.isEnabled) {
            // Rows still buffered would otherwise be written afterwards as active, undoing the clear.
            this.getCache(BlockHistory.class).flush();
            this.queries().markAllBlocksAsReverted();
        }
    }

    @Override
    public void markAllEntitiesAsReverted() {
        if (this.isEnabled) {
            this.getCache(EntityHistory.class).flush();
            this.queries().markAllEntitiesAsReverted();
        }
    }

    /**
     * Gets the history of a specific block.
     *
     * @param worldName The world name
     * @param blockX    The block X coordinate
     * @param blockY    The block Y coordinate
     * @param blockZ    The block Z coordinate
     * @return Optional containing the most recent BlockHistory if found
     */
    @Override
    public @NonNull Optional<BlockHistory> getBlockHistory(@NonNull String worldName, int blockX, int blockY, int blockZ) {
        if (!this.isEnabled) {
            return Optional.empty();
        }

        var results = this.requestHelper.select("world_block_converter_historical", BlockHistory.class, table -> {
            table.where("world_name", worldName);
            table.where("block_x", blockX);
            table.where("block_y", blockY);
            table.where("block_z", blockZ);
            table.orderByDesc("id");
        });

        return results.isEmpty() ? Optional.empty() : Optional.of(results.getFirst());
    }

    /**
     * Checks if a block has been converted but not reverted.
     *
     * @param worldName The world name
     * @param blockX    The block X coordinate
     * @param blockY    The block Y coordinate
     * @param blockZ    The block Z coordinate
     * @return true if the block is converted and not reverted
     */
    @Override
    public boolean isBlockConverted(@NonNull String worldName, int blockX, int blockY, int blockZ) {
        if (!this.isEnabled) {
            return false;
        }

        var results = this.requestHelper.select("world_block_converter_historical", BlockHistory.class, table -> {
            table.where("world_name", worldName);
            table.where("block_x", blockX);
            table.where("block_y", blockY);
            table.where("block_z", blockZ);
            table.where("reverted", false);
            table.orderByDesc("id");
        });

        return !results.isEmpty();
    }

    /**
     * Gets all non-reverted block conversions for a specific chunk.
     *
     * @param worldName The world name
     * @param chunkX    The chunk X coordinate
     * @param chunkZ    The chunk Z coordinate
     * @return List of BlockHistory records for the chunk
     */
    @Override
    public java.util.@NonNull List<BlockHistory> getChunkHistory(@NonNull String worldName, int chunkX, int chunkZ) {
        if (!this.isEnabled) {
            return java.util.Collections.emptyList();
        }

        return this.requestHelper.select("world_block_converter_historical", BlockHistory.class, table -> {
            table.where("world_name", worldName);
            table.where("chunk_x", chunkX);
            table.where("chunk_z", chunkZ);
            table.where("reverted", false);
        });
    }

    /**
     * Gets all non-reverted block conversions from the database.
     *
     * @return List of all active BlockHistory records
     */
    @Override
    public java.util.@NonNull List<BlockHistory> getAllActiveConversions() {
        if (!this.isEnabled) {
            return java.util.Collections.emptyList();
        }

        return this.requestHelper.select("world_block_converter_historical", BlockHistory.class, table -> {
            table.where("reverted", false);
        });
    }

    @Override
    public @NonNull List<EntityHistory> getAllActiveEntityConversions() {
        if (!this.isEnabled) {
            return java.util.Collections.emptyList();
        }

        return this.requestHelper.select("world_entity_converter_historical", EntityHistory.class, table -> {
            table.where("reverted", false);
        });
    }

    /**
     * Counts the total number of converted blocks.
     *
     * @return Total number of converted blocks
     */
    @Override
    public long getTotalConversions() {
        if (!this.isEnabled) {
            return 0;
        }

        return this.requestHelper.count("world_block_converter_historical", table -> {
        });
    }

    /**
     * Counts the number of non-reverted conversions.
     *
     * @return Number of active conversions
     */
    @Override
    public long getActiveConversions() {
        if (!this.isEnabled) {
            return 0;
        }

        return this.requestHelper.count("world_block_converter_historical", table -> {
            table.where("reverted", false);
        });
    }

    @Override
    public boolean isEnabled() {
        return this.isEnabled;
    }

    public RequestHelper getRequestHelper() {
        return this.requestHelper;
    }
}
