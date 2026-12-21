package fr.robie.craftengineconverter.database.migrations;

import fr.maxlego08.sarah.database.Migration;

/**
 * Widens the entity history's nbt column from VARCHAR(255) to LONGTEXT.
 * <p>
 * A recorded entity is its whole NBT: an ItemsAdder item display already runs past a thousand characters, and an
 * item frame kept with its item more still. SQLite never enforced the 255, but MySQL and MariaDB refuse or cut such a
 * row, which left those servers with no furniture they could restore. Sarah rebuilds the table from the new
 * definition and copies every row across, which works on all three.
 * <p>
 * The columns are spelled out here, as EntityHistory's annotations create them but with nbt as LONGTEXT. The type
 * cannot go on the annotation: Sarah builds inserts from it too, and for "longtext" it declares the column without
 * its value, so every insert wrote NULL.
 */
public class WorldEntityConverterHistoricalLongNbt extends Migration {
    @Override
    public void up() {
        this.modify("world_entity_converter_historical", schema -> {
            schema.autoIncrementBigInt("id");
            schema.string("location", 255);
            schema.longText("nbt");
            schema.bool("reverted");
        });
    }
}
