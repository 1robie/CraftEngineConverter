package fr.robie.craftengineconverter.common;

import fr.robie.craftengineconverter.api.enums.Plugins;
import org.bukkit.Bukkit;
import org.bukkit.Instrument;
import org.bukkit.Material;
import org.bukkit.Note;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.type.Fire;
import org.bukkit.block.data.type.NoteBlock;
import org.bukkit.block.data.type.Tripwire;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class BlockStatesMapper {
    private static final BlockStatesMapper INSTANCE = new BlockStatesMapper();
    private final Map<String, Map<BlockData, String>> mappings = new ConcurrentHashMap<>();

    private BlockStatesMapper() {}

    @Nullable
    public String getCeEquivalent(Plugins plugin, BlockData oldBlockState) {
        var pluginMappings = this.mappings.get(plugin.name());
        return pluginMappings != null ? pluginMappings.get(oldBlockState) : null;
    }

    public void storeMapping(Plugins plugin, BlockData oldBlockState, String newCeName) {
        this.mappings.computeIfAbsent(plugin.name(), k -> new ConcurrentHashMap<>())
                .put(oldBlockState, newCeName);
    }

    public void convertNoteBlockState(@NotNull Plugins plugins, @NotNull String newCeName, int customVariation) throws IllegalArgumentException {
        int notesPerInstrument = Note.Tone.TONES_COUNT * 2;
        int variationsPerInstrument = notesPerInstrument * 2;

        int instrumentIndex = (customVariation - 1) / variationsPerInstrument;
        int noteIndex = ((customVariation - 1) % variationsPerInstrument) % notesPerInstrument;
        boolean powered = ((customVariation - 1) % variationsPerInstrument) >= notesPerInstrument;

        if (instrumentIndex == 0 && !powered) {
            noteIndex = noteIndex + 1;
        }

        int note = noteIndex;

        Instrument instrument = Instrument.values()[instrumentIndex];
        String instrumentName = switch (instrument) {
            case PIANO -> "harp";
            case BASS_DRUM -> "basedrum";
            case SNARE_DRUM -> "snare";
            case STICKS -> "hat";
            case BASS_GUITAR -> "bass";
            case FLUTE -> "flute";

            default -> instrument.name().toLowerCase(Locale.ROOT);
        };
        String dataString = "[instrument="
                + instrumentName +
                ",note=" + note +
                ",powered=" + powered + "]";

        BlockData blockData = Bukkit.createBlockData(Material.NOTE_BLOCK, dataString);
        this.storeMapping(plugins, blockData, newCeName);
    }

    /**
     * The note block state ItemsAdder gives the block it numbered {@code id} (256 and up) in
     * real_blocks_note_ids_cache.yml: 25 notes per instrument, from the bass drum, unpowered up to 375 blocks and
     * powered after.
     *
     * @return the instrument's ordinal in {@link Instrument}, the note and whether it is powered
     */
    public static int[] itemsAdderNoteBlockState(int id) {
        int n = id - 256;
        boolean powered = n >= 375;
        if (powered) {
            n -= 375;
        }
        n += 25;
        return new int[]{n / 25, n % 25, powered ? 1 : 0};
    }

    /** The block ItemsAdder uses for the block it numbered {@code id} in real_blocks_ids_cache.yml. */
    public static Material itemsAdderMushroomMaterial(int id) {
        if (id < 64) return Material.BROWN_MUSHROOM_BLOCK;
        if (id < 128) return Material.RED_MUSHROOM_BLOCK;
        return Material.MUSHROOM_STEM;
    }

    public void convertIANoteBlockState(@NotNull String newCeName, int id) throws IllegalArgumentException {
        if (id < 256) {
            throw new IllegalArgumentException("ItemsAdder note block ids start at 256: " + id);
        }
        int[] state = itemsAdderNoteBlockState(id);
        if (!(Bukkit.createBlockData(Material.NOTE_BLOCK) instanceof NoteBlock noteBlock)) {
            return;
        }
        noteBlock.setInstrument(Instrument.values()[state[0]]);
        noteBlock.setNote(new Note(state[1]));
        noteBlock.setPowered(state[2] == 1);
        this.storeMapping(Plugins.ITEMS_ADDER, noteBlock, newCeName);
    }

    /** ItemsAdder's id is the block's own six face bits, on brown mushroom, red mushroom and stem in turn. */
    public void convertIAMushroomBlockState(@NotNull String newCeName, int customVariation) throws IllegalArgumentException {
        BlockData blockData = Bukkit.createBlockData(itemsAdderMushroomMaterial(customVariation));
        if (blockData instanceof MultipleFacing multipleFacing) {

            multipleFacing.setFace(BlockFace.WEST,  (customVariation & 0b000001) != 0);
            multipleFacing.setFace(BlockFace.UP,    (customVariation & 0b000010) != 0);
            multipleFacing.setFace(BlockFace.SOUTH, (customVariation & 0b000100) != 0);
            multipleFacing.setFace(BlockFace.NORTH, (customVariation & 0b001000) != 0);
            multipleFacing.setFace(BlockFace.EAST,  (customVariation & 0b010000) != 0);
            multipleFacing.setFace(BlockFace.DOWN,  (customVariation & 0b100000) != 0);

            this.storeMapping(Plugins.ITEMS_ADDER, blockData, newCeName);
        }
    }

    public void convertIAChorusPlantState(@NotNull String newCeName, int customVariation) throws IllegalArgumentException {
        BlockData blockData = Bukkit.createBlockData(Material.CHORUS_PLANT);
        if (blockData instanceof MultipleFacing multipleFacing) {

            multipleFacing.setFace(BlockFace.WEST,  (customVariation & 0b000001) != 0);
            multipleFacing.setFace(BlockFace.UP,    (customVariation & 0b000010) != 0);
            multipleFacing.setFace(BlockFace.SOUTH, (customVariation & 0b000100) != 0);
            multipleFacing.setFace(BlockFace.NORTH, (customVariation & 0b001000) != 0);
            multipleFacing.setFace(BlockFace.EAST,  (customVariation & 0b010000) != 0);
            multipleFacing.setFace(BlockFace.DOWN,  (customVariation & 0b100000) != 0);

            this.storeMapping(Plugins.ITEMS_ADDER, blockData, newCeName);
        }
    }

    public void convertIATripwireState(@NotNull String newCeName, int customVariation) throws IllegalArgumentException {
        BlockData blockData = Bukkit.createBlockData(Material.TRIPWIRE);
        if (blockData instanceof Tripwire tripwire) {
            int variation = customVariation - 1007;

            tripwire.setPowered(   (variation & 0b0000001) != 0);
            tripwire.setFace(BlockFace.WEST,  (variation & 0b0000010) != 0);
            tripwire.setDisarmed(  (variation & 0b0000100) != 0);
            tripwire.setFace(BlockFace.SOUTH, (variation & 0b0001000) != 0);
            tripwire.setFace(BlockFace.NORTH, (variation & 0b0010000) != 0);
            tripwire.setFace(BlockFace.EAST,  (variation & 0b0100000) != 0);
            tripwire.setAttached(  (variation & 0b1000000) != 0);

            this.storeMapping(Plugins.ITEMS_ADDER, blockData, newCeName);
        }
    }

    public void convertIAFireState(@NotNull String newCeName, int customVariation) throws IllegalArgumentException {
        BlockData blockData = Bukkit.createBlockData(Material.FIRE);
        if (blockData instanceof Fire fire) {
            fire.setAge(customVariation);
            this.storeMapping(Plugins.ITEMS_ADDER, blockData, newCeName);
        }
    }

    public static BlockStatesMapper getInstance() {
        return INSTANCE;
    }

    public void clearMappingsForPlugin(Plugins plugins) {
        this.mappings.remove(plugins.name());
    }
}
