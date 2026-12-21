package fr.robie.craftengineconverter.database.migrations;

import fr.maxlego08.sarah.DatabaseConfiguration;
import fr.maxlego08.sarah.MigrationManager;
import fr.maxlego08.sarah.SqliteConnection;
import fr.maxlego08.sarah.database.DatabaseType;
import fr.maxlego08.sarah.logger.JULogger;
import fr.maxlego08.sarah.logger.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the plugin's migrations on a database laid out as the released builds left it. */
class EntityNbtColumnMigrationTest {
    private static final String TABLE = "world_entity_converter_historical";

    @TempDir
    Path folder;

    @Test
    void widensNbtAndKeepsEveryRow() throws Exception {
        String url = "jdbc:sqlite:" + this.folder.resolve("database.db");
        String longNbt = "{id:\"minecraft:item_display\",item:{id:\"minecraft:paper\"},pad:\"" + "x".repeat(2000) + "\"}";
        try (Connection connection = DriverManager.getConnection(url); Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE TABLE " + TABLE + " (`id` INTEGER PRIMARY KEY AUTOINCREMENT, `location` VARCHAR(255) NOT NULL, "
                    + "`nbt` VARCHAR(255) NOT NULL, `reverted` BOOLEAN NOT NULL)");
            statement.executeUpdate("INSERT INTO " + TABLE + " (location, nbt, reverted) VALUES ('{\"x\":1}', '{id:\"minecraft:armor_stand\"}', 0)");
            statement.executeUpdate("INSERT INTO " + TABLE + " (location, nbt, reverted) VALUES ('{\"x\":2}', '" + longNbt + "', 1)");
        }

        MigrationManager.setMigrationTableName("cec_migrations");
        MigrationManager.registerMigration(new WorldEntityConverterHistorical());
        MigrationManager.registerMigration(new WorldEntityConverterHistoricalLongNbt());
        Logger logger = JULogger.from(java.util.logging.Logger.getLogger("migration-test"));
        SqliteConnection sqlite = new SqliteConnection(
                new DatabaseConfiguration("cec_", "", "", 0, "", "database", false, DatabaseType.SQLITE), this.folder.toFile(), logger);
        MigrationManager.setDatabaseConfiguration(sqlite.getDatabaseConfiguration());
        MigrationManager.execute(sqlite, logger);

        try (Connection connection = DriverManager.getConnection(url); Statement statement = connection.createStatement()) {
            try (ResultSet table = statement.executeQuery("SELECT sql FROM sqlite_master WHERE name = '" + TABLE + "'")) {
                assertTrue(table.next());
                assertTrue(table.getString(1).toUpperCase().contains("`NBT` LONGTEXT"), table.getString(1));
            }
            try (ResultSet rows = statement.executeQuery("SELECT id, location, nbt, reverted FROM " + TABLE + " ORDER BY id")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getLong(1));
                assertEquals("{id:\"minecraft:armor_stand\"}", rows.getString(3));
                assertTrue(rows.next());
                assertEquals(2, rows.getLong(1));
                assertEquals(longNbt, rows.getString(3));
                assertTrue(rows.getBoolean(4));
            }
            // Ids keep counting from where they were, so restore pages still follow the conversion order.
            statement.executeUpdate("INSERT INTO " + TABLE + " (location, nbt, reverted) VALUES ('{}', '{}', 0)");
            try (ResultSet last = statement.executeQuery("SELECT max(id) FROM " + TABLE)) {
                assertTrue(last.next());
                assertEquals(3, last.getLong(1));
            }
        }
    }
}
