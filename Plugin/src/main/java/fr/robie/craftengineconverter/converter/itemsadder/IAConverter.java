package fr.robie.craftengineconverter.converter.itemsadder;

import fr.robie.craftengineconverter.api.utils.VersionProfile;
import fr.robie.craftengineconverter.CraftEngineConverter;
import fr.robie.craftengineconverter.api.cache.FileCacheEntry;
import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.craftengineconverter.api.configuration.Keys;
import fr.robie.craftengineconverter.api.configuration.image.SingleCharacterBitmapConfiguration;
import fr.robie.craftengineconverter.api.configuration.recipe.AbstractRecipe;
import fr.robie.craftengineconverter.api.configuration.recipe.CookingRecipe;
import fr.robie.craftengineconverter.api.configuration.recipe.ShapedRecipe;
import fr.robie.craftengineconverter.api.configuration.recipe.ShapelessRecipe;
import fr.robie.craftengineconverter.api.configuration.recipe.ingredient.CraftingIngredient;
import fr.robie.craftengineconverter.api.configuration.recipe.ingredient.RecipeResult;
import fr.robie.craftengineconverter.api.configuration.recipe.smithing.SmithingTransformRecipe;
import fr.robie.craftengineconverter.api.configuration.sound.JukeboxSongConfiguration;
import fr.robie.craftengineconverter.api.configuration.sound.ComplexSound;
import fr.robie.craftengineconverter.api.configuration.sound.SoundConfiguration;
import fr.robie.craftengineconverter.api.enums.ArmorConverter;
import fr.robie.craftengineconverter.api.enums.ConverterOption;
import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.api.enums.RecipeType;
import fr.robie.craftengineconverter.api.format.Message;
import fr.robie.craftengineconverter.api.manager.FileCacheManager;
import fr.robie.craftengineconverter.api.progress.BukkitProgressBar;
import fr.robie.craftengineconverter.api.utils.FileUtils;
import fr.robie.craftengineconverter.common.BlockStatesMapper;
import fr.robie.craftengineconverter.common.PluginNameMapper;
import fr.robie.craftengineconverter.common.records.ImageConversion;
import fr.robie.craftengineconverter.common.utils.CacheConversion;
import fr.robie.craftengineconverter.common.utils.CraftEngineImageUtils;
import fr.robie.craftengineconverter.common.utils.enums.ia.IARecipesTypes;
import fr.robie.craftengineconverter.converter.Converter;
import fr.robie.craftengineconverter.utils.ConfigFile;
import fr.robie.craftengineconverter.utils.JsonFileValidator;
import fr.robie.messageflow.formatter.Placeholder;
import fr.robie.messageflow.logger.Logger;
import fr.robie.yamllibrary.ConfigurationSection;
import net.momirealms.craftengine.core.item.recipe.CookingRecipeCategory;
import org.bukkit.Material;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

public class IAConverter extends Converter {
    private final List<CacheConversion> conversions = List.of(
            // ItemsAdder's own ids, read back the way it turns them into block states (itemsadder.m.rz).
            new CacheConversion("real_blocks_note_ids_cache.yml", 0, (name, v) -> BlockStatesMapper.getInstance().convertIANoteBlockState(name, v)),
            new CacheConversion("real_blocks_ids_cache.yml", 0, (name, v) -> BlockStatesMapper.getInstance().convertIAMushroomBlockState(name, v)),
            new CacheConversion("real_transparent_blocks_ids_cache.yml", 192, (name, v) -> BlockStatesMapper.getInstance().convertIAChorusPlantState(name, v)),
            // convertIATripwireState takes the id as stored: it counts from 1007 itself.
            new CacheConversion("real_wire_ids_cache.yml", 0, (name, v) -> BlockStatesMapper.getInstance().convertIATripwireState(name, v)),
            new CacheConversion("custom_fires_ids_cache.yml", 0, (name, v) -> BlockStatesMapper.getInstance().convertIAFireState(name, v))
    );

    /** Armour rendering sections, converted in the same output file as the items beside them. */
    private static final List<String> IA_ARMOR_SECTIONS = List.of("equipments", "armors_rendering", "legacy_armor_renderings");
    private static final List<String> ITEM_FILE_SECTIONS = List.of("items", "equipments", "armors_rendering", "legacy_armor_renderings");

    private volatile Boolean keepsLegacyFurnitureEntities;

    public IAConverter(CraftEngineConverter plugin) {
        super(plugin, "ItemsAdder", Plugins.ITEMS_ADDER);
    }

    /**
     * Whether ItemsAdder still spawns armor stand and item frame furniture as those entities. Only with
     * {@code entities.furniture.auto_convert_to_item_display} does it migrate them to item displays; the setting is
     * off by default, and a real item frame faces its item differently from the display the migration makes.
     */
    public boolean keepsLegacyFurnitureEntities() {
        Boolean cached = this.keepsLegacyFurnitureEntities;
        if (cached == null) {
            File config = new File("plugins/" + this.converterName + "/config.yml");
            boolean autoConvert = config.isFile()
                    && YamlConfiguration.loadConfiguration(config).getBoolean("entities.furniture.auto_convert_to_item_display", false);
            cached = !autoConvert;
            this.keepsLegacyFurnitureEntities = cached;
        }
        return cached;
    }

    @Override
    public CompletableFuture<Void> convertItems(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertItemsSync(player));
    }

    private void convertItemsSync(Optional<Player> player) {
        File inputFolder = new File("plugins/" + this.converterName + "/contents");
        File outputFolder = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/items");
        if (!inputFolder.exists() || !inputFolder.isDirectory()) {
            this.logDebug(Message.ERROR__CONVERTER__IA__CONTENTS_FOLDER_NOT_FOUND, Logger.LogType.ERROR, Placeholder.of("path", inputFolder.getAbsolutePath()));
            return;
        }

        if (!this.resetOutputFolder(outputFolder)) {
            this.logDebug(Message.ERROR__CONVERTER__IA__OUTPUT_FOLDER_CREATION_FAILED, Logger.LogType.ERROR, Placeholder.of("path", outputFolder.getAbsolutePath()));
            return;
        }

        Queue<@NotNull ConfigFile> toConvert = new LinkedList<>();
        // Armour rendering is converted alongside the items, so a file holding only that must be queued too.
        this.populateQueueIA(inputFolder, inputFolder, toConvert, ITEM_FILE_SECTIONS);

        if (toConvert.isEmpty()) {
            return;
        }

        int totalItems = 0;
        for (ConfigFile configFile : toConvert) {
            ConfigurationSection items = configFile.config().getConfigurationSection("items");
            if (items != null) {
                totalItems += items.getKeys(false).size();
            }
        }

        BukkitProgressBar progressBar = this.createProgressBar(player, totalItems, "Converting ItemsAdder items", "items", ConverterOption.ITEMS);
        progressBar.start();

        PluginNameMapper.getInstance().clearMappingsForPlugin(this.pluginType);
        BlockStatesMapper.getInstance().clearMappingsForPlugin(this.pluginType);
        // Rebuilt by this run; left from the previous one, mappings for removed items would still move textures.
        this.packMappings.clear();
        this.unsupportedFeatures.clear();

        try {
            this.processItemFiles(toConvert, outputFolder, progressBar);
            this.logUnsupportedFeatures();

            for (CacheConversion conversion : this.conversions) {
                Optional<FileCacheEntry<YamlConfiguration>> entryFile = FileCacheManager.getYamlCache()
                        .getEntryFile(Path.of("plugins", this.converterName, "storage", conversion.fileName()));
                if (entryFile.isEmpty()) {
                    continue;
                }

                YamlConfiguration cacheConfig = entryFile.get().getData();
                for (String blockId : cacheConfig.getKeys(false)) {
                    int customVariation = cacheConfig.getInt(blockId) - conversion.offset();
                    if (customVariation < 0) {
                        continue;
                    }

                    String newName = PluginNameMapper.getInstance().getNewName(Plugins.ITEMS_ADDER, blockId);
                    if (newName == null) {
                        this.logDebug(Message.ERROR__CONVERTER__IA__MISSING_NAME_MAPPING, Logger.LogType.ERROR, Placeholder.of("block", blockId));
                        continue;
                    }

                    try {
                        conversion.converter().accept(newName, customVariation);
                    } catch (IllegalArgumentException e) {
                        this.logDebug(Message.ERROR__CONVERTER__IA__BLOCK_STATE_CONVERSION_FAILURE, Logger.LogType.ERROR, Placeholder.of("block", blockId, "variation", String.valueOf(customVariation)));
                    }
                }
            }
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__IA__ITEM_CONVERSION_EXCEPTION, e);
        } finally {
            progressBar.stop();
        }
    }

    private static String iaNamespace(ConfigFile configFile) {
        return configFile.config().getString("info.namespace", configFile.sourceFile().getName().replace(".yml", ""));
    }

    /**
     * The items ItemsAdder loads from each file, with every {@code variant_of} already merged onto its template.
     * ItemsAdder skips items with {@code enabled: false} and items marked {@code template: true}; both were converted
     * as real items. A variant is a copy of its template with the variant's own keys laid over it, and when the
     * merge leaves both a texture and a model, the model wins.
     */
    private Map<ConfigFile, Map<String, ConfigurationSection>> loadableIaItems(Collection<ConfigFile> files) {
        Map<String, ConfigurationSection> templates = new HashMap<>();
        for (ConfigFile configFile : files) {
            ConfigurationSection items = configFile.config().getConfigurationSection("items");
            if (items == null) {
                continue;
            }
            for (String rawItemId : items.getKeys(false)) {
                ConfigurationSection item = items.getConfigurationSection(rawItemId);
                if (item != null && item.getBoolean("template", false)) {
                    templates.put(iaNamespace(configFile) + ":" + rawItemId, item);
                }
            }
        }

        Map<ConfigFile, Map<String, ConfigurationSection>> loadable = new HashMap<>();
        for (ConfigFile configFile : files) {
            Map<String, ConfigurationSection> fileItems = new LinkedHashMap<>();
            loadable.put(configFile, fileItems);
            ConfigurationSection items = configFile.config().getConfigurationSection("items");
            if (items == null) {
                continue;
            }
            String namespace = iaNamespace(configFile);
            for (String rawItemId : items.getKeys(false)) {
                ConfigurationSection item = items.getConfigurationSection(rawItemId);
                if (item == null || !item.getBoolean("enabled", true) || item.getBoolean("template", false)) {
                    continue;
                }
                String variantOf = item.getString("variant_of");
                if (this.isValidString(variantOf)) {
                    String templateId = variantOf.contains(":") ? variantOf : namespace + ":" + variantOf;
                    ConfigurationSection template = templates.get(templateId);
                    if (template == null) {
                        Logger.warn("Item " + namespace + ":" + rawItemId + " in " + configFile.sourceFile().getName()
                                + " was skipped: unknown template '" + variantOf + "'.");
                        continue;
                    }
                    item = mergeIaVariant(template, item);
                }
                fileItems.put(rawItemId, item);
            }
        }
        return loadable;
    }

    private static ConfigurationSection mergeIaVariant(ConfigurationSection template, ConfigurationSection variant) {
        YamlConfiguration merged = new YamlConfiguration();
        for (ConfigurationSection source : List.of(template, variant)) {
            for (String key : source.getKeys(true)) {
                if (!source.isConfigurationSection(key)) {
                    merged.set(key, source.get(key));
                }
            }
        }
        merged.set("template", null);
        merged.set("variant_of", null);
        boolean hasTexture = merged.contains("graphics.texture") || merged.contains("graphics.textures");
        boolean hasModel = merged.contains("graphics.model") || merged.contains("graphics.models");
        if (hasTexture && hasModel) {
            merged.set("graphics.texture", null);
            merged.set("graphics.textures", null);
        }
        return merged;
    }

    private void processItemFiles(Queue<ConfigFile> toConvert, File outputFolder, BukkitProgressBar progressBar) {
        Map<ConfigFile, Map<String, ConfigurationSection>> loadableItems = this.loadableIaItems(toConvert);
        ItemConversionContext<IAItemsConverter> ctx = new ItemConversionContext<>(
                new ArrayList<>(toConvert),
                (configFile, rawItemId, finalItemId, itemSection, convertedConfig) -> {
                    String namespace = configFile.config().getString("info.namespace", configFile.sourceFile().getName().replace(".yml", ""));
                    return new IAItemsConverter(finalItemId, this, convertedConfig, itemSection, namespace, rawItemId);
                },
                (configFile, convertedConfig) -> {
                    YamlConfiguration config = configFile.config();
                    String namespace = config.getString("info.namespace", configFile.sourceFile().getName().replace(".yml", ""));
                    this.convertArmorSection(config.getConfigurationSection("equipments"), convertedConfig, namespace, true);
                    this.convertArmorSection(config.getConfigurationSection("armors_rendering"), convertedConfig, namespace, false);
                    // The older name ItemsAdder still reads.
                    this.convertArmorSection(config.getConfigurationSection("legacy_armor_renderings"), convertedConfig, namespace, false);
                },
                configFile -> {
                    ConfigurationSection originalItems = configFile.config().getConfigurationSection("items");
                    if (this.isNull(originalItems)) {
                        if (IA_ARMOR_SECTIONS.stream().anyMatch(configFile.config()::isConfigurationSection)) {
                            return Collections.emptySet();
                        }
                        this.logDebug(Message.WARNING__CONVERTER__IA__ITEMS__NO_SECTION, Logger.LogType.WARNING, Placeholder.of("file", configFile.sourceFile().getName()));
                        return Collections.emptySet();
                    }
                    return loadableItems.getOrDefault(configFile, Map.of()).keySet();
                },
                (configFile, rawItemId) -> loadableItems.getOrDefault(configFile, Map.of()).get(rawItemId),
                (configFile, rawItemId) -> configFile.config().getString("info.namespace", configFile.sourceFile().getName().replace(".yml", "")) + ":" + rawItemId
        );
        ctx.scanWithDependencies();
        ctx.convertInOrder(progressBar, (rawItemId, converter) -> {
            PluginNameMapper pluginNameMapper = PluginNameMapper.getInstance();
            String finalItemId = converter.getItemId();
            pluginNameMapper.storeMapping(Plugins.ITEMS_ADDER, finalItemId, finalItemId);

            // An unqualified id is only unambiguous while a single namespace claims it, so the first one wins and the
            // rest are reported - a "namespace:id" reference still resolves correctly for every one of them.
            String claimedBy = pluginNameMapper.getNewName(Plugins.ITEMS_ADDER, rawItemId);
            if (claimedBy == null) {
                pluginNameMapper.storeMapping(Plugins.ITEMS_ADDER, rawItemId, finalItemId);
            } else if (!claimedBy.equals(finalItemId)) {
                this.logDebug(Message.WARNING__CONVERTER__AMBIGUOUS_DEPENDENCY, Logger.LogType.WARNING,
                        Placeholder.builder()
                                .register("raw-item", rawItemId)
                                .register("first", claimedBy)
                                .register("second", finalItemId)
                                .build());
            }
        });
        ctx.saveAll(outputFolder, this);
    }

    private void convertArmorSection(ConfigurationSection armorSection, YamlConfiguration convertedConfig, String namespace, boolean requireArmorType) {
        if (this.isNull(armorSection)) {
            return;
        }

        for (String equipmentId : armorSection.getKeys(false)) {
            ConfigurationSection equipmentSection = armorSection.getConfigurationSection(equipmentId);
            if (this.isNull(equipmentSection)) {
                continue;
            }

            if (requireArmorType) {
                // ItemsAdder reads renderer, defaulting to armor, and never a type key: requiring type: armor
                // skipped every ordinary equipments entry.
                String renderer = equipmentSection.getString("renderer", "armor");
                if (!renderer.equalsIgnoreCase("armor")) {
                    continue;
                }
            }

            String layer1 = equipmentSection.getString("layer_1");
            String layer2 = equipmentSection.getString("layer_2");
            if (!this.isValidString(layer1) || !this.isValidString(layer2)) {
                continue;
            }

            // A layer may name another namespace, as other:armor/x; ItemsAdder reads it from that namespace, and
            // prefixing it whole made a textures/other:armor/x.png path that never existed.
            layer1 = this.cleanPath(layer1);
            layer2 = this.cleanPath(layer2);
            String layer1Namespace = namespace;
            String layer2Namespace = namespace;
            int colon = layer1.indexOf(':');
            if (colon >= 0) {
                layer1Namespace = layer1.substring(0, colon);
                layer1 = layer1.substring(colon + 1);
            }
            colon = layer2.indexOf(':');
            if (colon >= 0) {
                layer2Namespace = layer2.substring(0, colon);
                layer2 = layer2.substring(colon + 1);
            }

            List<ArmorConverter> convertersToProcess = Configuration.get(Keys.ARMOR_CONVERTER_TYPE).getComposition();
            Map<ArmorConverter, ConfigurationSection> converterSections = ArmorConverter.createArmorConverterSections(
                    this.getOrCreateSection(convertedConfig, "equipments"), this.namespaced(equipmentId, namespace));

            String layer1FileName = namespace + "_" + equipmentId + "_" + this.getFileName(layer1);
            String layer2FileName = namespace + "_" + equipmentId + "_" + this.getFileName(layer2);
            if (layer1Namespace.equals(layer2Namespace) && layer1.equals(layer2)) {
                // One texture for both layers: copy it twice under distinct names. The suffix belongs on the copy
                // only - added to the source path too, it pointed at a <name>_2.png that does not exist, so the
                // leggings layer was never copied.
                layer2FileName = layer2FileName + "_2";
            }

            this.addPackMapping(layer1Namespace, "textures/" + layer1 + ".png", namespace, "textures/entity/equipment/humanoid/", layer1FileName + ".png");
            this.addPackMapping(layer2Namespace, "textures/" + layer2 + ".png", namespace, "textures/entity/equipment/humanoid_leggings/", layer2FileName + ".png");

            for (ArmorConverter converter : convertersToProcess) {
                ConfigurationSection section = converterSections.get(converter);
                if (this.isNotNull(section)) {
                    String layer1Texture = converter.getTexturePath(namespace, "humanoid", layer1FileName);
                    String layer2Texture = converter.getTexturePath(namespace, "humanoid_leggings", layer2FileName);
                    ArmorConverter.addEquipmentTextures(section, "humanoid", Set.of(layer1Texture));
                    ArmorConverter.addEquipmentTextures(section, "humanoid_leggings", Set.of(layer2Texture));
                }
            }
        }
    }

    private String getFileName(@NotNull String path) {
        int lastIndexOf = path.lastIndexOf("/");
        if (lastIndexOf == -1) {
            return path;
        }
        return path.substring(lastIndexOf + 1);
    }

    @Override
    public CompletableFuture<Void> convertEmojis(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.log(Message.WARNING__CONVERTER__IA__EMOJIS__NOT_APPLICABLE, Logger.LogType.INFO, Placeholder.empty()));
    }

    @Override
    public CompletableFuture<Void> convertImages(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertImagesSync(player));
    }

    private void convertImagesSync(Optional<Player> optionalPlayer) {
        File inputFolder = new File("plugins/" + this.converterName + "/contents");
        File outputBase = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/images");
        if (!inputFolder.exists() || !inputFolder.isDirectory()) {
            this.logDebug(Message.ERROR__CONVERTER__IA__CONTENTS_FOLDER_NOT_FOUND, Logger.LogType.ERROR, Placeholder.of("path", inputFolder.getAbsolutePath()));
            return;
        }

        if (!this.resetOutputFolder(outputBase)) {
            this.logDebug(Message.ERROR__CONVERTER__IA__OUTPUT_FOLDER_CREATION_FAILED, Logger.LogType.ERROR, Placeholder.of("path", outputBase.getAbsolutePath()));
            return;
        }


        Queue<ConfigFile> toConvert = new LinkedList<>();
        int totalFontImage = this.populateQueueIA(inputFolder, inputFolder, toConvert, List.of("font_images"));

        if (toConvert.isEmpty()) {
            this.logDebug(Message.WARNING__CONVERTER__IA__IMAGES__NONE_FOUND, Logger.LogType.WARNING, Placeholder.empty());
            return;
        }

        BukkitProgressBar progressBar = this.createProgressBar(optionalPlayer, totalFontImage,
                "Converting ItemsAdder font images", "images", ConverterOption.IMAGES);
        progressBar.start();

        try {
            while (!toConvert.isEmpty()) {
                ConfigFile configFile = toConvert.poll();
                this.convertFontImageFile(configFile, outputBase, progressBar);
            }
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__IA__IMAGES__CONVERSION_EXCEPTION, e);
        } finally {
            progressBar.stop();
        }
    }

    private void convertFontImageFile(ConfigFile configFile, File outputBase, BukkitProgressBar progressBar) {
        File sourceFile = configFile.sourceFile();
        YamlConfiguration config = configFile.config();
        ConfigurationSection fontImagesSection = config.getConfigurationSection("font_images");
        if (this.isNull(fontImagesSection)) {
            return;
        }
        YamlConfiguration convertedConfig = new YamlConfiguration();
        ConfigurationSection ceImagesSection = convertedConfig.createSection("images");

        String finalFileName = sourceFile.getName().replace(".yml", "");
        String namespace = config.getString("info.namespace", finalFileName);

        int convertedImages = 0;

        for (String imageId : fontImagesSection.getKeys(false)) {
            ConfigurationSection imageSection = fontImagesSection.getConfigurationSection(imageId);
            if (this.isNull(imageSection)) {
                progressBar.increment();
                continue;
            }

            String finalImageId = namespace + ":" + imageId;
            SingleCharacterBitmapConfiguration bitmap = new SingleCharacterBitmapConfiguration(finalImageId);

            String path = imageSection.getString("path");
            if (this.isValidString(path)) {
                bitmap.setFile(this.namespaced(path, namespace));
            }

            int scaleRatio = imageSection.getInt("scale_ratio", 0);
            int yPosition = imageSection.getInt("y_position", 0);
            if (scaleRatio <= 0 && this.isValidString(path)) {
                // ItemsAdder sizes an image without scale_ratio by its PNG; a height of 0 drew nothing.
                scaleRatio = this.fontImageHeight(path, namespace);
            }

            // A font provider's ascent may not exceed its height, and serialize throws when it does: the exception
            // used to end the whole run, so one image with a large y_position dropped this file and every later one.
            int height = scaleRatio > 0 ? scaleRatio : Math.max(yPosition, 0);
            bitmap.setHeight(height).setAscent(Math.min(yPosition, height));

            try {
                bitmap.serialize(ceImagesSection);
            } catch (IllegalStateException e) {
                Logger.warn("Font image " + finalImageId + " in " + sourceFile.getName() + " was skipped: " + e.getMessage());
                progressBar.increment();
                continue;
            }

            // :name: and %img_name% look images up by bare name, so two namespaces sharing a name overwrote each
            // other's entry. The namespaced id is registered too, so %img_namespace:name% reaches either one.
            ImageConversion imageConversion = new ImageConversion(finalImageId, 0, 0);
            ImageConversion previous = CraftEngineImageUtils.getConverted(imageId);
            if (previous != null && !previous.convertedName().equals(finalImageId)) {
                Logger.warn("Font image name " + imageId + " is used by both " + previous.convertedName() + " and "
                        + finalImageId + "; :" + imageId + ": now points at " + finalImageId
                        + "; reach the other with %img_" + previous.convertedName() + "%.");
            }
            CraftEngineImageUtils.register(imageId, imageConversion);
            CraftEngineImageUtils.register(finalImageId, imageConversion);
            convertedImages++;
            progressBar.increment();
        }
        if (this.settings.dryRunEnabled()) {
            return;
        }
        if (convertedImages > 0) {
            this.saveConvertedConfig(convertedConfig, configFile, sourceFile, outputBase, "images", "image");
        }
    }

    /**
     * The pixel height of a font image's PNG, or 0 when it cannot be found. ItemsAdder keeps textures in
     * {@code contents/<namespace>/textures} or {@code contents/<folder>/resourcepack/assets/<namespace>/textures}.
     */
    private int fontImageHeight(String path, String namespace) {
        String texture = path.endsWith(".png") ? path : path + ".png";
        String textureNamespace = namespace;
        int colon = texture.indexOf(':');
        if (colon >= 0) {
            textureNamespace = texture.substring(0, colon);
            texture = texture.substring(colon + 1);
        }
        File contents = new File("plugins/" + this.converterName + "/contents");
        List<File> candidates = new ArrayList<>();
        candidates.add(new File(contents, textureNamespace + "/textures/" + texture));
        File[] packs = contents.listFiles(File::isDirectory);
        if (packs != null) {
            for (File pack : packs) {
                candidates.add(new File(pack, "resourcepack/assets/" + textureNamespace + "/textures/" + texture));
            }
        }
        for (File candidate : candidates) {
            if (!candidate.isFile()) {
                continue;
            }
            try (javax.imageio.stream.ImageInputStream input = javax.imageio.ImageIO.createImageInputStream(candidate)) {
                java.util.Iterator<javax.imageio.ImageReader> readers = javax.imageio.ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    continue;
                }
                javax.imageio.ImageReader reader = readers.next();
                try {
                    reader.setInput(input);
                    return reader.getHeight(0);
                } finally {
                    reader.dispose();
                }
            } catch (Exception ignored) {
            }
        }
        return 0;
    }

    @Override
    public CompletableFuture<Void> convertLanguages(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertLanguagesSync(player));
    }

    protected void convertLanguagesSync(Optional<Player> optionalPlayer) {
        File inputFolder = new File("plugins/" + this.converterName + "/contents");
        File outputFolder = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/languages/languages.yml");

        if (!inputFolder.exists() || !inputFolder.isDirectory()) {
            this.logDebug(Message.ERROR__CONVERTER__IA__CONTENTS_FOLDER_NOT_FOUND, Logger.LogType.ERROR, Placeholder.of("path", inputFolder.getAbsolutePath()));
            return;
        }

        Queue<ConfigFile> toConvert = new LinkedList<>();
        this.populateQueueIA(inputFolder, inputFolder, toConvert, List.of("minecraft_lang_overwrite", "dictionary"));

        if (toConvert.isEmpty()) {
            this.logDebug(Message.WARNING__CONVERTER__IA__LANGUAGES__NONE_FOUND, Logger.LogType.WARNING, Placeholder.empty());
            return;
        }

        int totalEntries = 0;
        for (ConfigFile configFile : toConvert) {
            YamlConfiguration yamlConfiguration = YamlConfiguration.loadConfiguration(configFile.sourceFile());
            if (yamlConfiguration.isConfigurationSection("minecraft_lang_overwrite")) {
                ConfigurationSection langSection = yamlConfiguration.getConfigurationSection("minecraft_lang_overwrite");
                if (langSection != null) {
                    for (String translationKey : langSection.getKeys(false)) {
                        ConfigurationSection translationSection = langSection.getConfigurationSection(translationKey);
                        if (translationSection == null) {
                            continue;
                        }
                        ConfigurationSection entries = translationSection.getConfigurationSection("entries");
                        List<String> languages = translationSection.getStringList("languages");
                        if (entries != null && translationSection.getBoolean("enabled", true)) {
                            totalEntries += langEntryKeys(entries).size() * languages.size();
                        }
                    }
                }
            }
            if (yamlConfiguration.isConfigurationSection("dictionary")) {
                ConfigurationSection dictionarySection = yamlConfiguration.getConfigurationSection("dictionary");
                if (dictionarySection != null) {
                    totalEntries += langEntryKeys(dictionarySection).size();
                }
            }
        }

        if (totalEntries == 0) {
            this.logDebug(Message.WARNING__CONVERTER__IA__LANGUAGES__NO_ENTRIES_FOUND, Logger.LogType.WARNING, Placeholder.empty());
            return;
        }

        BukkitProgressBar progressBar = this.createProgressBar(optionalPlayer, totalEntries,
                "Converting ItemsAdder languages", "translations", ConverterOption.LANGUAGES);
        progressBar.start();

        try {
            YamlConfiguration yamlConfiguration = new YamlConfiguration();
            yamlConfiguration.options().pathSeparator('\\');

            while (!toConvert.isEmpty()) {
                ConfigFile configFile = toConvert.poll();
                this.convertLanguageFile(configFile, yamlConfiguration, progressBar);
            }

            if (!this.settings.dryRunEnabled()) {
                yamlConfiguration.save(outputFolder);
            }

        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__IA__LANGUAGES__CONVERSION_EXCEPTION, e);
        } finally {
            progressBar.stop();
        }
    }

    private void convertLanguageFile(ConfigFile configFile, YamlConfiguration ceTranslation, BukkitProgressBar progressBar) {
        YamlConfiguration toTranslate = YamlConfiguration.loadConfiguration(configFile.sourceFile());
        ConfigurationSection minecraftLangOverwrite = toTranslate.getConfigurationSection("minecraft_lang_overwrite");
        if (minecraftLangOverwrite != null) {
            for (String translationGroup : minecraftLangOverwrite.getKeys(false)) {
                ConfigurationSection section = minecraftLangOverwrite.getConfigurationSection(translationGroup);
                if (section == null || !section.getBoolean("enabled", true)) {
                    continue;
                }

                ConfigurationSection entries = section.getConfigurationSection("entries");
                List<String> languages = section.getStringList("languages");

                if (entries != null) {
                    // These replace the game's own client strings, which is CraftEngine's lang section; its
                    // translations section is the server-side i18n and never reached the client. ALL is every
                    // locale in ItemsAdder, and CraftEngine's lang section names that "all" (it was "en" here).
                    for (String langKey : languages) {
                        String ceLangKey = langKey.equalsIgnoreCase("ALL") ? "all" : langKey.toLowerCase(Locale.ROOT);
                        this.writeTranslation(configFile, ceTranslation, progressBar, entries, "lang", ceLangKey);
                    }
                }
            }
        }
        ConfigurationSection dictionarySection = toTranslate.getConfigurationSection("dictionary");
        if (dictionarySection != null) {
            String dictionaryLang = toTranslate.getString("info.dictionary-lang", "en").toLowerCase(Locale.ROOT);
            this.writeTranslation(configFile, ceTranslation, progressBar, dictionarySection, "translations", dictionaryLang);
        }
    }

    /**
     * The translation keys of an entries section. Unquoted keys such as {@code item.minecraft.stick} load as nested
     * sections, so the top level alone held only {@code item}: read every leaf, as ItemsAdder does.
     */
    private static List<String> langEntryKeys(ConfigurationSection entries) {
        List<String> keys = new ArrayList<>();
        for (String key : entries.getKeys(true)) {
            if (!entries.isConfigurationSection(key)) {
                keys.add(key);
            }
        }
        return keys;
    }

    private void writeTranslation(ConfigFile configFile, YamlConfiguration ceTranslation, BukkitProgressBar progressBar, ConfigurationSection dictionarySection, String ceSection, String dictionaryLang) {
        for (String dictKey : langEntryKeys(dictionarySection)) {
            try {
                String ceDictKey = ceSection + "\\" + dictionaryLang + "\\" + dictKey;
                ceTranslation.set(ceDictKey, dictionarySection.getString(dictKey));
            } catch (Exception e) {
                Placeholder.Builder placeholderBuilder = Placeholder.builder();
                placeholderBuilder.register("key", dictKey)
                        .register("lang", dictionaryLang)
                        .register("file", configFile.sourceFile().getName());
                this.logDebug(Message.ERROR__CONVERTER__IA__LANGUAGES__KEY_CONVERSION_FAILURE, Logger.LogType.ERROR, placeholderBuilder.build());
            }
            progressBar.increment();
        }
    }

    @Override
    public CompletableFuture<Void> convertSounds(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertSoundsSync(player));
    }

    private void convertSoundsSync(Optional<Player> optionalPlayer) {
        File inputFolder = new File("plugins/" + this.converterName + "/contents");
        File outputFolder = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/sounds");
        if (!inputFolder.exists() || !inputFolder.isDirectory()) {
            this.logDebug(Message.ERROR__CONVERTER__IA__CONTENTS_FOLDER_NOT_FOUND, Logger.LogType.ERROR, Placeholder.of("path", inputFolder.getAbsolutePath()));
            return;
        }

        if (!this.resetOutputFolder(outputFolder)) {
            this.logDebug(Message.ERROR__CONVERTER__IA__OUTPUT_FOLDER_CREATION_FAILED, Logger.LogType.ERROR, Placeholder.of("path", outputFolder.getAbsolutePath()));
            return;
        }

        Queue<ConfigFile> toConvert = new LinkedList<>();
        int totalSounds = this.populateQueueIA(inputFolder, inputFolder, toConvert, List.of("sounds"));

        if (toConvert.isEmpty()) {
            return;
        }

        BukkitProgressBar progressBar = this.createProgressBar(optionalPlayer, totalSounds, "Converting ItemsAdder sounds", "sounds", ConverterOption.SOUNDS);
        progressBar.start();

        try {
            while (!toConvert.isEmpty()) {
                ConfigFile configFile = toConvert.poll();
                this.convertSoundsFile(configFile, outputFolder, progressBar);
            }
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__IA__SOUNDS__CONVERSION_EXCEPTION, e);
        } finally {
            progressBar.stop();
        }
    }

    private void convertSoundsFile(ConfigFile configFile, File outputFolder, BukkitProgressBar progressBar) {
        String fileName = configFile.sourceFile().getName();
        File soundFile = configFile.sourceFile();
        YamlConfiguration config = configFile.config();

        YamlConfiguration convertedConfig = new YamlConfiguration();
        String finalFileName = fileName.replace(".yml", "");
        String namespace = config.getString("info.namespace", finalFileName);
        ConfigurationSection soundsSection = this.getOrCreateSection(convertedConfig, "sounds");

        ConfigurationSection originalSounds = config.getConfigurationSection("sounds");
        if (this.isNull(originalSounds)) {
            this.logDebug(Message.WARNING__CONVERTER__IA__SOUNDS__NO_SECTION, Logger.LogType.WARNING, Placeholder.of("file", fileName));
            return;
        }

        int convertedCount = 0;
        for (String soundId : originalSounds.getKeys(false)) {
            ConfigurationSection section = originalSounds.getConfigurationSection(soundId);
            if (this.isNull(section)) {
                this.logDebug(Message.WARNING__CONVERTER__IA__SOUNDS__SKIPPED_NO_SECTION, Logger.LogType.WARNING, Placeholder.of("sound", soundId, "file", fileName));
                progressBar.increment();
                continue;
            }
            if (!section.getBoolean("enabled", true)) {
                // ItemsAdder ignores disabled sounds; converting one registered it in CraftEngine.
                progressBar.increment();
                continue;
            }
            String finalSoundId = namespace + ":" + soundId;
            try {
                SoundConfiguration soundConfig = new SoundConfiguration();
                ConfigurationSection settings = section.getConfigurationSection("settings");
                soundConfig.setReplace(settings != null && settings.getBoolean("replace", false));

                // ItemsAdder takes one path, a list of paths, or variant* sections that each carry their own path
                // and may override settings. Only the single path was converted, and none of the settings.
                String path = section.getString("path");
                if (this.isValidString(path)) {
                    soundConfig.addSound(this.iaSound(path, settings, null));
                }
                for (String listedPath : section.getStringList("paths")) {
                    if (this.isValidString(listedPath)) {
                        soundConfig.addSound(this.iaSound(listedPath, settings, null));
                    }
                }
                for (String key : section.getKeys(false)) {
                    ConfigurationSection variant = key.startsWith("variant") ? section.getConfigurationSection(key) : null;
                    if (variant != null && this.isValidString(variant.getString("path"))) {
                        soundConfig.addSound(this.iaSound(variant.getString("path"), settings, variant));
                    }
                }

                String subtitle = section.getString("settings.subtitle");
                if (this.isValidString(subtitle)) {
                    soundConfig.setSubtitle(subtitle);
                }

                ConfigurationSection ceSoundSection = soundsSection.createSection(finalSoundId);
                soundConfig.serialize(ceSoundSection);

                ConfigurationSection jukeboxSection = section.getConfigurationSection("jukebox");
                if (this.isNotNull(jukeboxSection) && jukeboxSection.getBoolean("enabled", true)) {
                    JukeboxSongConfiguration jukeboxConfig = new JukeboxSongConfiguration().setSound(finalSoundId);
                    jukeboxConfig.setComparatorOutput(jukeboxSection.getInt("comparator_output", 15));
                    if (settings != null && settings.getDouble("duration_seconds", 0) > 0) {
                        jukeboxConfig.setLength(settings.getDouble("duration_seconds"));
                    }

                    String description = jukeboxSection.getString("description");
                    if (this.isValidString(description)) {
                        jukeboxConfig.setDescription(description);
                    }

                    ConfigurationSection ceJukeBoxSoundSection = this.getOrCreateSection(convertedConfig, "jukebox-songs").createSection(finalSoundId);
                    jukeboxConfig.serialize(ceJukeBoxSoundSection);
                }
                convertedCount++;
            } catch (Exception e) {
                Logger.error(Message.ERROR__CONVERTER__IA__SOUNDS__CONVERSION_FAILURE, e, Placeholder.of("sound", soundId, "file", fileName));
            }
            progressBar.increment();
        }
        if (this.settings.dryRunEnabled()) {
            return;
        }
        if (convertedCount > 0) {
            this.saveConvertedConfig(convertedConfig, configFile, soundFile, outputFolder, "sounds", "sound");
        }
    }

    /** One sound file, with a variant's own settings over the sound's {@code settings} section. */
    private ComplexSound iaSound(String path, @Nullable ConfigurationSection settings, @Nullable ConfigurationSection variant) {
        ComplexSound sound = new ComplexSound(this.cleanPath(path));
        sound.setVolume((float) iaSoundSetting(variant, settings, "volume", 1.0));
        sound.setPitch((float) iaSoundSetting(variant, settings, "pitch", 1.0));
        sound.setWeight((int) iaSoundSetting(variant, settings, "weight", 1));
        sound.setAttenuationDistance((int) iaSoundSetting(variant, settings, "attenuation_distance", 16));
        sound.setStream(iaSoundFlag(variant, settings, "stream"));
        sound.setPreload(iaSoundFlag(variant, settings, "preload"));
        return sound;
    }

    private static double iaSoundSetting(@Nullable ConfigurationSection variant, @Nullable ConfigurationSection settings, String key, double fallback) {
        if (variant != null && variant.contains(key)) {
            return variant.getDouble(key, fallback);
        }
        return settings != null ? settings.getDouble(key, fallback) : fallback;
    }

    private static boolean iaSoundFlag(@Nullable ConfigurationSection variant, @Nullable ConfigurationSection settings, String key) {
        if (variant != null && variant.contains(key)) {
            return variant.getBoolean(key, false);
        }
        return settings != null && settings.getBoolean(key, false);
    }

    @Override
    public CompletableFuture<Void> convertRecipes(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertRecipesSync(player));
    }

    private void convertRecipesSync(Optional<Player> optionalPlayer) {
        File inputFolder = new File("plugins/" + this.converterName + "/contents");
        File outputFolder = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/recipes");
        if (!inputFolder.exists() || !inputFolder.isDirectory()) {
            this.logDebug(Message.ERROR__CONVERTER__IA__CONTENTS_FOLDER_NOT_FOUND, Logger.LogType.ERROR, Placeholder.of("path", inputFolder.getAbsolutePath()));
            return;
        }
        if (!this.resetOutputFolder(outputFolder)) {
            this.logDebug(Message.ERROR__CONVERTER__IA__OUTPUT_FOLDER_CREATION_FAILED, Logger.LogType.ERROR, Placeholder.of("path", outputFolder.getAbsolutePath()));
            return;
        }

        Queue<ConfigFile> toConvert = new LinkedList<>();
        this.populateQueueIA(inputFolder, inputFolder, toConvert, List.of("recipes"));
        if (toConvert.isEmpty()) {
            return;
        }

        int totalRecipes = 0;
        for (ConfigFile configFile : toConvert) {
            YamlConfiguration config = configFile.config();
            ConfigurationSection recipesSection = config.getConfigurationSection("recipes");
            if (this.isNull(recipesSection)) {
                continue;
            }
            for (String craftingType : recipesSection.getKeys(false)) {
                ConfigurationSection craftingSection = recipesSection.getConfigurationSection(craftingType);
                if (this.isNull(craftingSection)) {
                    continue;
                }
                totalRecipes += craftingSection.getKeys(false).size();
            }
        }

        BukkitProgressBar progressBar = this.createProgressBar(optionalPlayer, totalRecipes, "Converting ItemsAdder recipes", "recipes", ConverterOption.RECIPES);
        progressBar.start();

        try {
            while (!toConvert.isEmpty()) {
                ConfigFile configFile = toConvert.poll();
                this.convertRecipesFile(configFile, outputFolder, progressBar);
            }
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__IA__RECIPES__CONVERSION_EXCEPTION, e);
        } finally {
            progressBar.stop();
        }
    }

    private void convertRecipesFile(ConfigFile configFile, File outputFolder, BukkitProgressBar progressBar) {
        String fileName = configFile.sourceFile().getName();
        File recipeFile = configFile.sourceFile();
        YamlConfiguration config = configFile.config();

        YamlConfiguration convertedConfig = new YamlConfiguration();
        String finalFileName = fileName.replace(".yml", "");
        String namespace = config.getString("info.namespace", finalFileName);
        ConfigurationSection recipes = convertedConfig.createSection("recipes");
        ConfigurationSection originalRecipes = config.getConfigurationSection("recipes");

        if (this.isNull(originalRecipes)) {
            this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__NO_SECTION, Logger.LogType.WARNING, Placeholder.of("file", fileName));
            return;
        }

        for (String craftingType : originalRecipes.getKeys(false)) {
            ConfigurationSection craftingSection = originalRecipes.getConfigurationSection(craftingType);
            if (this.isNull(craftingSection)) {
                continue;
            }

            for (String recipeId : craftingSection.getKeys(false)) {
                IARecipesTypes iaRecipesType;
                try {
                    iaRecipesType = IARecipesTypes.valueOf(craftingType.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    Placeholder.Builder placeholderBuilder = Placeholder.builder();
                    placeholderBuilder.register("type", craftingType)
                            .register("recipe", recipeId)
                            .register("file", fileName);
                    this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__SKIPPED_UNKNOWN_TYPE, Logger.LogType.WARNING, placeholderBuilder.build());
                    progressBar.increment();
                    continue;
                }

                ConfigurationSection recipeSection = craftingSection.getConfigurationSection(recipeId);
                if (this.isNull(recipeSection)) {
                    this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__SKIPPED_NO_SECTION, Logger.LogType.WARNING, Placeholder.of("recipe", recipeId, "file", fileName));
                    progressBar.increment();
                    continue;
                }

                if (!recipeSection.getBoolean("enabled", true)) {
                    // Disabled in ItemsAdder: converting it would switch it on in CraftEngine.
                    progressBar.increment();
                    continue;
                }

                String baseRecipeId = namespace + ":" + recipeId.toLowerCase(Locale.ROOT);
                try {
                    this.convertRecipe(iaRecipesType, recipeSection, recipes, baseRecipeId, recipeId, fileName);
                } catch (Exception e) {
                    Logger.error(Message.ERROR__CONVERTER__IA__RECIPES__CONVERSION_FAILURE, e, Placeholder.of("recipe", recipeId, "file", fileName));
                }
                progressBar.increment();
            }
        }

        if (this.settings.dryRunEnabled()) {
            return;
        }
        this.saveConvertedConfig(convertedConfig, configFile, recipeFile, outputFolder, "recipes", "recipe");
    }

    /** Item references the recipe being converted could not resolve; per thread, reset per recipe. */
    private final ThreadLocal<List<String>> unresolvedIngredients = ThreadLocal.withInitial(ArrayList::new);

    /**
     * True, with a warning, when an ingredient of this recipe could not be resolved. Writing the recipe without it
     * left an empty slot: a cheaper recipe than the one configured.
     */
    private boolean hasUnresolvedIngredients(String recipeId, String fileName) {
        List<String> unresolved = this.unresolvedIngredients.get();
        if (unresolved.isEmpty()) {
            return false;
        }
        Logger.warn("Recipe " + recipeId + " in " + fileName + " was skipped: could not resolve " + unresolved
                + ". Convert the items first, then the recipes.");
        return true;
    }

    private void convertRecipe(IARecipesTypes type, ConfigurationSection iaRecipe, ConfigurationSection recipesSection, String baseRecipeId, String recipeId, String fileName) {
        this.unresolvedIngredients.get().clear();
        AbstractRecipe recipe = null;
        switch (type) {
            case CRAFTING_TABLE -> recipe = this.convertCraftingTableRecipe(iaRecipe, recipeId, fileName);
            case COOKING -> {
                this.convertCookingRecipes(iaRecipe, recipesSection, baseRecipeId, recipeId, fileName);
                return;
            }
            case ANVIL_REPAIR -> //TODO: Implement Anvil Repair conversion
                    this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__ANVIL_REPAIR_NOT_IMPLEMENTED, Logger.LogType.WARNING, Placeholder.of("recipe", recipeId));
            case SMITHING -> recipe = this.convertSmithingRecipe(iaRecipe, recipeId, fileName);
            default ->
                    this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__UNSUPPORTED_TYPE, Logger.LogType.WARNING, Placeholder.of("type", String.valueOf(type), "recipe", recipeId));
        }

        if (recipe != null && !this.hasUnresolvedIngredients(recipeId, fileName)) {
            String finalRecipeId = uniqueRecipeId(recipesSection, baseRecipeId, type.name().toLowerCase(Locale.ROOT), fileName);
            ConfigurationSection ceRecipe = recipesSection.createSection(finalRecipeId);
            recipe.serialize(ceRecipe);
        }
    }

    /**
     * The id to save a recipe under. Every crafting type of a file shares one recipes section, and ids are
     * lowercased, so the same id under two types, or in two cases, used to overwrite the first recipe silently.
     */
    static String uniqueRecipeId(ConfigurationSection recipesSection, String recipeId, String typeSuffix, String fileName) {
        if (!recipesSection.contains(recipeId)) {
            return recipeId;
        }
        String candidate = recipeId + "_" + typeSuffix;
        for (int n = 2; recipesSection.contains(candidate); n++) {
            candidate = recipeId + "_" + typeSuffix + "_" + n;
        }
        Logger.warn("Recipe id " + recipeId + " in " + fileName + " is used more than once; this one was saved as " + candidate + ".");
        return candidate;
    }

    private AbstractRecipe convertCraftingTableRecipe(ConfigurationSection iaRecipe,
                                                      String recipeId, String fileName) {
        boolean shapeless = iaRecipe.getBoolean("shapeless", false);
        AbstractRecipe recipe;

        if (shapeless) {
            ShapelessRecipe shapelessRecipe = new ShapelessRecipe();
            ConfigurationSection ingredients = iaRecipe.getConfigurationSection("ingredients");
            if (this.isNotNull(ingredients)) {
                for (String key : ingredients.getKeys(false)) {
                    String ingredientName = this.ingredientReference(ingredients, key);
                    String convertedIngredient = this.convertItemReference(ingredientName, recipeId, fileName);
                    if (this.isValidString(convertedIngredient)) {
                        shapelessRecipe.addIngredient(new CraftingIngredient(convertedIngredient));
                    }
                }
            }
            recipe = shapelessRecipe;
        } else {
            ShapedRecipe shapedRecipe = new ShapedRecipe();
            List<String> pattern = iaRecipe.getStringList("pattern");

            ConfigurationSection ingredients = iaRecipe.getConfigurationSection("ingredients");
            Set<String> definedKeys = new HashSet<>();
            if (this.isNotNull(ingredients)) {
                for (String key : ingredients.getKeys(false)) {
                    String ingredientName = this.ingredientReference(ingredients, key);
                    String convertedIngredient = this.convertItemReference(ingredientName, recipeId, fileName);
                    if (this.isValidString(convertedIngredient)) {
                        shapedRecipe.addIngredient(key, new CraftingIngredient(convertedIngredient));
                        definedKeys.add(key);
                    }
                }
            }
            List<String> cleanedPattern = new ArrayList<>();
            for (String row : pattern) {
                StringBuilder cleanedRow = new StringBuilder();
                for (char c : row.toCharArray()) {
                    if (definedKeys.contains(String.valueOf(c))) {
                        cleanedRow.append(c);
                    } else {
                        cleanedRow.append(' ');
                    }
                }
                cleanedPattern.add(cleanedRow.toString());
            }

            shapedRecipe.setPattern(cleanedPattern);
            recipe = shapedRecipe;
        }

        RecipeResult result = this.convertRecipeResult(iaRecipe, recipeId, fileName);
        if (result == null) {
            this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__SKIPPED_NO_RESULT, Logger.LogType.WARNING, Placeholder.of("recipe", recipeId, "file", fileName));
            return null;
        }
        recipe.setResult(result);

        return recipe;
    }

    private void convertCookingRecipes(ConfigurationSection iaRecipe, ConfigurationSection recipesSection,
                                       String baseRecipeId, String recipeId, String fileName) {
        List<String> machines = iaRecipe.getStringList("machines");

        if (machines.isEmpty()) {
            machines = List.of("FURNACE");
        }

        for (int i = 0; i < machines.size(); i++) {
            String machine = machines.get(i);
            RecipeType recipeType = this.getCookingTypeFromMachine(machine);

            if (recipeType == null) {
                Logger.debug(Message.WARNING__CONVERTER__IA__RECIPES__UNKNOWN_MACHINE_TYPE, Placeholder.of("machine", machine, "recipe", recipeId));
                continue;
            }

            CookingRecipe cookingRecipe = this.buildCookingRecipe(iaRecipe, recipeType, recipeId, fileName);
            if (cookingRecipe == null || this.hasUnresolvedIngredients(recipeId, fileName)) {
                continue;
            }

            String finalRecipeId = machines.size() > 1 ? baseRecipeId + "_" + (i + 1) : baseRecipeId;
            finalRecipeId = uniqueRecipeId(recipesSection, finalRecipeId, recipeType.name().toLowerCase(Locale.ROOT), fileName);
            cookingRecipe.serialize(recipesSection.createSection(finalRecipeId));
        }
    }

    private @Nullable CookingRecipe buildCookingRecipe(ConfigurationSection iaRecipe, RecipeType recipeType,
                                                       String recipeId, String fileName) {
        CookingRecipe cookingRecipe = new CookingRecipe(recipeType);

        // ItemsAdder reads only ingredient.item and skips the recipe without it; saved here without an ingredient,
        // it was a broken recipe in CraftEngine.
        String ingredientItem = iaRecipe.getString("ingredient.item");
        if (!this.isValidString(ingredientItem)) {
            Logger.warn("Cooking recipe " + recipeId + " in " + fileName + " was skipped: it has no ingredient.item.");
            return null;
        }
        String convertedIngredient = this.convertItemReference(ingredientItem, recipeId, fileName);
        if (this.isValidString(convertedIngredient)) {
            cookingRecipe.setIngredient(convertedIngredient);
        }

        double exp = iaRecipe.getDouble("exp", 0.0);
        if (exp > 0) {
            cookingRecipe.setExperience((float) exp);
        }

        int cookTime = iaRecipe.getInt("cook_time", 200);
        cookingRecipe.setTime(cookTime);

        RecipeResult result = this.convertRecipeResult(iaRecipe, recipeId, fileName);
        if (result == null) {
            this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__SKIPPED_NO_RESULT, Logger.LogType.WARNING, Placeholder.of("recipe", recipeId, "file", fileName));
            return null;
        }
        cookingRecipe.setResult(result);

        cookingRecipe.setCategory(CookingRecipeCategory.MISC);
        return cookingRecipe;
    }

    private AbstractRecipe convertSmithingRecipe(ConfigurationSection iaRecipe, String recipeId, String fileName) {
        SmithingTransformRecipe smithingRecipe = new SmithingTransformRecipe();

        String template = iaRecipe.getString("template");
        if (this.isValidString(template)) {
            String convertedTemplate = this.convertItemReference(template, recipeId, fileName);
            if (this.isValidString(convertedTemplate)) {
                smithingRecipe.setTemplateType(convertedTemplate);
            }
        }

        String base = iaRecipe.getString("base");
        if (this.isValidString(base)) {
            String convertedBase = this.convertItemReference(base, recipeId, fileName);
            if (this.isValidString(convertedBase)) {
                smithingRecipe.setBase(convertedBase);
            }
        } else {
            // ItemsAdder skips a smithing recipe without a base or an addition; it was saved here regardless.
            this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__SMITHING_MISSING_BASE, Logger.LogType.WARNING, Placeholder.of("recipe", recipeId, "file", fileName));
            return null;
        }

        String addition = iaRecipe.getString("addition");
        if (this.isValidString(addition)) {
            String convertedAddition = this.convertItemReference(addition, recipeId, fileName);
            if (this.isValidString(convertedAddition)) {
                smithingRecipe.setAddition(convertedAddition);
            }
        } else {
            Logger.warn("Smithing recipe " + recipeId + " in " + fileName + " was skipped: it has no addition.");
            return null;
        }

        RecipeResult result = this.convertRecipeResult(iaRecipe, recipeId, fileName);
        if (result == null) {
            this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__SKIPPED_NO_RESULT, Logger.LogType.WARNING, Placeholder.of("recipe", recipeId, "file", fileName));
            return null;
        }
        smithingRecipe.setResult(result);

        return smithingRecipe;
    }

    private RecipeType getCookingTypeFromMachine(String machine) {
        return switch (machine.toUpperCase(Locale.ROOT)) {
            case "FURNACE" -> RecipeType.SMELTING;
            case "BLAST_FURNACE" -> RecipeType.BLASTING;
            case "SMOKER" -> RecipeType.SMOKING;
            case "CAMPFIRE" -> RecipeType.CAMPFIRE_COOKING;
            default -> null;
        };
    }

    /**
     * The item a recipe ingredient names. ItemsAdder takes {@code key: ITEM} or a section {@code key: {item: ITEM}};
     * getString read the section form as nothing, so the slot was left empty and the recipe saved cheaper than
     * configured. A slot naming no item at all is recorded as unresolved, which skips the recipe.
     */
    private @Nullable String ingredientReference(ConfigurationSection ingredients, String key) {
        String reference = ingredients.isConfigurationSection(key)
                ? ingredients.getString(key + ".item")
                : ingredients.getString(key);
        if (!this.isValidString(reference)) {
            this.unresolvedIngredients.get().add(key);
            return null;
        }
        return reference;
    }

    private @Nullable String convertItemReference(String itemReference, String recipeId, String fileName) {
        if (!this.isValidString(itemReference)) {
            return null;
        }

        // Vanilla items may be written bare (STICK) or namespaced (minecraft:stick); valueOf only knows the bare form.
        String vanillaName = itemReference.regionMatches(true, 0, "minecraft:", 0, "minecraft:".length())
                ? itemReference.substring("minecraft:".length())
                : itemReference;
        try {
            Material material = Material.valueOf(VersionProfile.target().vanillaId(vanillaName).toUpperCase(Locale.ROOT));
            return "minecraft:" + material.name().toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException ignored) {
        }

        if (itemReference.startsWith("itemsadder:")) {
            String iaItemId = itemReference.replace("itemsadder:", "");
            String mappedId = PluginNameMapper.getInstance().getNewName(Plugins.ITEMS_ADDER, iaItemId);
            if (this.isValidString(mappedId)) {
                return mappedId;
            } else {
                Placeholder.Builder placeholderBuilder = Placeholder.builder();
                placeholderBuilder.register("item", itemReference)
                        .register("recipe", recipeId)
                        .register("file", fileName);
                this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__UNKNOWN_ITEM_REFERENCE, Logger.LogType.WARNING, placeholderBuilder.build());
                this.unresolvedIngredients.get().add(itemReference);
                return null;
            }
        }

        String mappedId = PluginNameMapper.getInstance().getNewName(Plugins.ITEMS_ADDER, itemReference);
        if (this.isValidString(mappedId)) {
            return mappedId;
        }

        Placeholder.Builder placeholderBuilder = Placeholder.builder();
        placeholderBuilder.register("item", itemReference)
                .register("recipe", recipeId)
                .register("file", fileName);
        this.logDebug(Message.WARNING__CONVERTER__IA__RECIPES__ITEM_REFERENCE_CONVERSION_FAILURE, Logger.LogType.WARNING, placeholderBuilder.build());
        this.unresolvedIngredients.get().add(itemReference);
        return null;
    }

    private RecipeResult convertRecipeResult(ConfigurationSection iaRecipe, String recipeId, String fileName) {
        ConfigurationSection resultSection = iaRecipe.getConfigurationSection("result");
        if (this.isNotNull(resultSection)) {
            String resultItem = resultSection.getString("item");
            String convertedResult = this.convertItemReference(resultItem, recipeId, fileName);
            if (this.isValidString(convertedResult)) {
                RecipeResult recipeResult = new RecipeResult(convertedResult);
                int amount = resultSection.getInt("amount", 1);
                if (amount > 1) {
                    recipeResult.setCount(amount);
                }
                return recipeResult;
            }
        }
        return null;
    }

    @Override
    public CompletableFuture<Void> convertPack(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertPackSync(player));
    }

    private void convertPackSync(Optional<Player> optionalPlayer) {
        ExecutorService executor = null;
        try {
            File inputFolder = new File("plugins/" + this.converterName + "/contents");
            File outputPackFile = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/resourcepack");

            if (!inputFolder.exists() || !inputFolder.isDirectory()) {
                this.logDebug(Message.ERROR__CONVERTER__IA__CONTENTS_FOLDER_NOT_FOUND, Logger.LogType.ERROR, Placeholder.of("path", inputFolder.getAbsolutePath()));
                return;
            }

            if (!this.resetOutputFolder(outputPackFile)) {
                this.logDebug(Message.ERROR__CONVERTER__IA__OUTPUT_FOLDER_CREATION_FAILED, Logger.LogType.ERROR, Placeholder.of("path", outputPackFile.getAbsolutePath()));
                return;
            }

            int totalFiles = 0;
            List<String> blacklistedNamespacesList = new ArrayList<>(List.of(".vscode"));
            blacklistedNamespacesList.addAll(Configuration.get(Keys.ITEMS_ADDER_BLACKLISTED_CONTENT_FOLDERS_NAMESPACES));
            List<String> validMinecraftFolders = List.of("atlases", "blockstates", "equipment", "font", "items", "lang", "models", "particles", "post_effect", "shaders", "texts", "textures", "waypoint_style");
            File[] listed = inputFolder.listFiles();
            if (this.isNull(listed)) {
                return;
            }
            for (File f : listed) {
                if (f.isDirectory() && !blacklistedNamespacesList.contains(f.getName().toLowerCase(Locale.ROOT))) {
                    File[] listedFiles = f.listFiles();
                    if (this.isNull(listedFiles)) {
                        continue;
                    }
                    for (File subFile : listedFiles) {
                        if (subFile.isDirectory() && validMinecraftFolders.contains(subFile.getName().toLowerCase(Locale.ROOT))) {
                            totalFiles += this.countFilesInDirectory(subFile);
                        } else if (subFile.getName().equalsIgnoreCase("resourcepack")) {
                            File assetsDir = new File(subFile, "assets");
                            if (assetsDir.exists()) {
                                totalFiles += this.countFilesInDirectory(assetsDir);
                            } else {
                                File[] subDirs = subFile.listFiles();
                                if (subDirs != null) {
                                    for (File potentialNamespace : subDirs) {
                                        if (!potentialNamespace.isDirectory()) {
                                            continue;
                                        }
                                        File[] namespaceFolders = potentialNamespace.listFiles();
                                        if (namespaceFolders == null) {
                                            continue;
                                        }
                                        boolean looksLikeNamespace = Arrays.stream(namespaceFolders).anyMatch(nf -> nf.isDirectory() && validMinecraftFolders.contains(nf.getName().toLowerCase(Locale.ROOT)));
                                        if (looksLikeNamespace) {
                                            totalFiles += this.countFilesInDirectory(potentialNamespace);
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            BukkitProgressBar progressBar = this.createProgressBar(optionalPlayer, totalFiles,
                    "Converting ItemsAdder resource pack", "pack", ConverterOption.PACKS);

            progressBar.start();

            int threadCount = Math.max(1, this.getSettings().threadCount());
            boolean useMultiThread = threadCount > 1;

            if (useMultiThread) {
                executor = Executors.newFixedThreadPool(threadCount);
            }
            CountDownLatch latch = new CountDownLatch(1);
            AtomicReference<Exception> errorRef = new AtomicReference<>();

            try {
                File outputAssetsFolder = new File(outputPackFile, "assets");
                File contentsFolder = listed.length > 0 ? listed[0].getParentFile() : null;

                for (File namespaceDir : listed) {
                    if (namespaceDir.isDirectory() && !blacklistedNamespacesList.contains(namespaceDir.getName().toLowerCase(Locale.ROOT))) {
                        File[] namespaceFiles = namespaceDir.listFiles();
                        if (this.isNull(namespaceFiles)) {
                            continue;
                        }
                        for (File f : namespaceFiles) {
                            String folderName = f.getName().toLowerCase(Locale.ROOT);
                            if (f.isDirectory() && validMinecraftFolders.contains(folderName)) {
                                File assetsRoot = contentsFolder != null ? contentsFolder : namespaceDir.getParentFile();
                                this.copyDirectory(f, outputAssetsFolder, assetsRoot, progressBar, executor, latch, errorRef, useMultiThread);
                            } else if (folderName.equals("resourcepack")) {
                                File assetsDir = new File(f, "assets");
                                if (assetsDir.exists()) {
                                    this.copyAssetsFolder(assetsDir, outputAssetsFolder, folderName, progressBar, executor, latch, errorRef, useMultiThread);
                                } else {
                                    File[] subDirs = f.listFiles();
                                    if (subDirs != null) {
                                        for (File potentialNamespace : subDirs) {
                                            if (!potentialNamespace.isDirectory()) {
                                                continue;
                                            }
                                            File[] namespaceFolders = potentialNamespace.listFiles();
                                            if (namespaceFolders == null) {
                                                continue;
                                            }
                                            boolean looksLikeNamespace = Arrays.stream(namespaceFolders).anyMatch(nf -> nf.isDirectory() && validMinecraftFolders.contains(nf.getName().toLowerCase(Locale.ROOT)));
                                            if (looksLikeNamespace) {
                                                this.copyDirectory(potentialNamespace, outputAssetsFolder, f, progressBar, executor, latch, errorRef, useMultiThread);
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (useMultiThread) {
                    latch.countDown();
                    executor.shutdown();
                    if (!executor.awaitTermination(1, TimeUnit.HOURS)) {
                        Logger.error(Message.ERROR__FILE_OPERATIONS__TIMEOUT);
                        Logger.error(Message.ERROR__FILE_OPERATIONS__FORCE_SHUTDOWN);
                    }
                }

                if (errorRef.get() != null) {
                    throw errorRef.get();
                }

            } finally {
                progressBar.stop();
                if (executor != null && !executor.isShutdown()) {
                    executor.shutdown();
                }
            }

            if (!this.settings.dryRunEnabled()) {
                new JsonFileValidator(this.plugin, outputPackFile, optionalPlayer).validateAllJsonFiles();
            }

        } catch (Exception e) {
            Logger.error(Message.ERROR__PACK_CONVERSION__EXCEPTION, e, Placeholder.of("plugin", this.converterName));
        } finally {
            if (this.isNotNull(executor) && !executor.isShutdown()) {
                executor.shutdown();
            }
        }
    }

    protected int populateQueueIA(File baseDir, File currentDir, Queue<ConfigFile> toConvert, List<String> requiredSectionName) {
        int totalItems = 0;
        File[] listed = currentDir.listFiles();
        if (this.isNull(listed)) {
            return 0;
        }
        for (File f : listed) {
            if (f.isDirectory()) {
                if (f.getName().equals("configs")) {
                    // Already walks the whole folder: descending again would queue a nested configs/ twice.
                    totalItems += this.addAllYmlFilesRecursively(f, baseDir, toConvert, requiredSectionName);
                } else {
                    totalItems += this.populateQueueIA(baseDir, f, toConvert, requiredSectionName);
                }
            }
        }
        return totalItems;
    }

    private int addAllYmlFilesRecursively(File dir, File baseDir, Queue<ConfigFile> toConvert, List<String> requiredSectionNames) {
        int count = 0;
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) {
                if (f.isDirectory()) {
                    count += this.addAllYmlFilesRecursively(f, baseDir, toConvert, requiredSectionNames);
                } else if (f.isFile() && f.getName().endsWith(".yml")) {
                    Optional<FileCacheEntry<YamlConfiguration>> entry = FileCacheManager.getYamlCache().getEntryFile(f.toPath());
                    if (entry.isPresent()) {
                        YamlConfiguration config = entry.get().getData();
                        for (String sectionName : requiredSectionNames) {
                            ConfigurationSection itemsSection = config.getConfigurationSection(sectionName);
                            if (itemsSection != null) {
                                toConvert.add(new ConfigFile(f, baseDir, config));
                                count += itemsSection.getKeys(false).size();
                                break;
                            }
                        }
                    } else {
                        this.logDebug(Message.ERROR__FILE__LOAD_FAILURE, Logger.LogType.ERROR, Placeholder.of("file", f.getName()));
                    }
                }
            }
        }
        return count;
    }
}