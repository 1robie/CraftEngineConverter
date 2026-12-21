package fr.robie.craftengineconverter.database.migrations;

import fr.maxlego08.sarah.DatabaseConfiguration;
import fr.maxlego08.sarah.MigrationManager;
import fr.maxlego08.sarah.RequestHelper;
import fr.maxlego08.sarah.SqliteConnection;
import fr.maxlego08.sarah.database.DatabaseType;
import fr.maxlego08.sarah.logger.JULogger;
import fr.maxlego08.sarah.logger.Logger;
import fr.robie.craftengineconverter.api.history.EntityHistory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the plugin's migrations on a real SQLite file, then writes history the way the plugin does. */
class EntityNbtColumnMigrationTest {
    private static final String TABLE = "world_entity_converter_historical";
    private static final Logger LOGGER = JULogger.from(java.util.logging.Logger.getLogger("migration-test"));
    private static final String LONG_NBT = "{id:\"minecraft:item_display\",item:{id:\"minecraft:paper\"},pad:\"" + "x".repeat(2000) + "\"}";

    @TempDir
    Path folder;

    @Test
    void widensNbtOnATableFromAnOlderBuildAndKeepsEveryRow() throws Exception {
        try (Connection connection = this.open(); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE " + TABLE + " (`id` INTEGER PRIMARY KEY AUTOINCREMENT, `location` VARCHAR(255) NOT NULL, "
                    + "`nbt` VARCHAR(255) NOT NULL, `reverted` BOOLEAN NOT NULL)");
            statement.executeUpdate("INSERT INTO " + TABLE + " (location, nbt, reverted) VALUES ('{\"x\":1}', '{id:\"minecraft:armor_stand\"}', 0)");
            statement.executeUpdate("INSERT INTO " + TABLE + " (location, nbt, reverted) VALUES ('{\"x\":2}', '" + LONG_NBT + "', 1)");
        }

        SqliteConnection sqlite = this.migrate();
        this.assertNbtIsLongText();

        try (Connection connection = this.open(); Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT id, nbt, reverted FROM " + TABLE + " ORDER BY id")) {
            assertTrue(rows.next());
            assertEquals(1, rows.getLong(1));
            assertEquals("{id:\"minecraft:armor_stand\"}", rows.getString(2));
            assertTrue(rows.next());
            assertEquals(2, rows.getLong(1));
            assertEquals(LONG_NBT, rows.getString(2));
            assertTrue(rows.getBoolean(3));
        }

        // Written as the plugin writes it; ids keep counting from where they were, so restore pages stay in order.
        this.insertAsThePluginDoes(sqlite);
        this.assertInserted(3);
    }

    @Test
    void historyCanBeWrittenOnAFreshInstall() throws Exception {
        SqliteConnection sqlite = this.migrate();
        this.assertNbtIsLongText();
        this.insertAsThePluginDoes(sqlite);
        this.assertInserted(1);
    }

    private SqliteConnection migrate() {
        if (MigrationManager.getMigrations().isEmpty()) {
            MigrationManager.setMigrationTableName("cec_migrations");
            MigrationManager.registerMigration(new WorldEntityConverterHistorical());
            MigrationManager.registerMigration(new WorldEntityConverterHistoricalLongNbt());
        }
        SqliteConnection sqlite = new SqliteConnection(
                new DatabaseConfiguration("cec_", "", "", 0, "", "database", false, DatabaseType.SQLITE), this.folder.toFile(), LOGGER);
        MigrationManager.setDatabaseConfiguration(sqlite.getDatabaseConfiguration());
        MigrationManager.execute(sqlite, LOGGER);
        return sqlite;
    }

    private void insertAsThePluginDoes(SqliteConnection sqlite) {
        new RequestHelper(sqlite, LOGGER).insertMultiple(TABLE, EntityHistory.class,
                List.of(new EntityHistory(null, "{\"x\":3}", LONG_NBT, false)));
    }

    private void assertInserted(long expectedId) throws Exception {
        try (Connection connection = this.open(); Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery("SELECT id, nbt FROM " + TABLE + " WHERE location = '{\"x\":3}'")) {
            assertTrue(row.next(), "the plugin's insert wrote no row");
            assertEquals(expectedId, row.getLong(1));
            assertEquals(LONG_NBT, row.getString(2));
        }
    }

    private void assertNbtIsLongText() throws Exception {
        try (Connection connection = this.open(); Statement statement = connection.createStatement();
             ResultSet table = statement.executeQuery("SELECT sql FROM sqlite_master WHERE name = '" + TABLE + "'")) {
            assertTrue(table.next());
            assertTrue(table.getString(1).toUpperCase().contains("`NBT` LONGTEXT"), table.getString(1));
        }
    }

    private Connection open() throws Exception {
        return DriverManager.getConnection("jdbc:sqlite:" + this.folder.resolve("database.db"));
    }
}
