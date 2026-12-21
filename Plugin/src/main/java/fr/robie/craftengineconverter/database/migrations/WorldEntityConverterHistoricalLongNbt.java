package fr.robie.craftengineconverter.database.migrations;

import fr.maxlego08.sarah.ConsumerConstructor;
import fr.maxlego08.sarah.database.Migration;
import fr.robie.craftengineconverter.api.history.EntityHistory;

/**
 * Widens the entity history's nbt column from VARCHAR(255) to LONGTEXT.
 * <p>
 * A recorded entity is its whole NBT: an ItemsAdder item display already runs past a thousand characters, and an
 * item frame kept with its item more still. SQLite never enforced the 255, but MySQL and MariaDB refuse or cut such a
 * row, which left those servers with no furniture they could restore. Sarah rebuilds the table from the new
 * definition and copies every row across, which works on all three.
 */
public class WorldEntityConverterHistoricalLongNbt extends Migration {
    @Override
    public void up() {
        this.modify("world_entity_converter_historical", ConsumerConstructor.createConsumerFromTemplate(EntityHistory.class, null));
    }
}
