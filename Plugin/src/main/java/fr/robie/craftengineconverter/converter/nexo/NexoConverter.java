package fr.robie.craftengineconverter.converter.nexo;

import fr.robie.craftengineconverter.CraftEngineConverter;
import fr.robie.craftengineconverter.api.cache.FileCacheEntry;
import fr.robie.craftengineconverter.api.configuration.image.Bitmap;
import fr.robie.craftengineconverter.api.configuration.image.MultipleCharactersBitmapConfiguration;
import fr.robie.craftengineconverter.api.configuration.image.SingleCharacterBitmapConfiguration;
import fr.robie.craftengineconverter.api.configuration.recipe.*;
import fr.robie.craftengineconverter.api.configuration.recipe.ingredient.CraftingIngredient;
import fr.robie.craftengineconverter.api.configuration.recipe.ingredient.RecipeResult;
import fr.robie.craftengineconverter.api.configuration.recipe.postprocessor.KeepComponentsProcessor;
import fr.robie.craftengineconverter.api.configuration.recipe.postprocessor.KeepCustomDataProcessor;
import fr.robie.craftengineconverter.api.configuration.recipe.postprocessor.MergeEnchantmentsProcessor;
import fr.robie.craftengineconverter.api.configuration.recipe.smithing.SmithingTransformRecipe;
import fr.robie.craftengineconverter.api.configuration.recipe.smithing.SmithingTrimRecipe;
import fr.robie.craftengineconverter.api.configuration.sound.*;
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
import fr.robie.craftengineconverter.common.utils.CraftEngineImageUtils;
import fr.robie.craftengineconverter.converter.Converter;
import fr.robie.craftengineconverter.utils.ConfigFile;
import fr.robie.craftengineconverter.utils.JsonFileValidator;
import fr.robie.messageflow.formatter.Placeholder;
import fr.robie.messageflow.logger.Logger;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import net.momirealms.craftengine.core.item.recipe.CookingRecipeCategory;
import net.momirealms.craftengine.core.item.recipe.CraftingRecipeCategory;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.io.*;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class NexoConverter extends Converter {
    public NexoConverter(CraftEngineConverter plugin) {
        super(plugin, "Nexo", Plugins.NEXO);
    }

    @Override
    public CompletableFuture<Void> convertItems(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertItemsSync(player));
    }

    private void convertItemsSync(Optional<Player> player) {
        File inputBase = new File("plugins/" + this.converterName + "/items");
        File outputBase = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/items");

        if (!inputBase.exists() || !inputBase.isDirectory()) {
            this.log(Message.WARNING__CONVERTER__ITEMS_DIRECTORY_NOT_FOUND, Logger.LogType.ERROR, Placeholder.of("path", inputBase.getAbsolutePath()));
            return;
        }

        if (!this.resetOutputFolder(outputBase)) {
            this.logDebug(Message.ERROR__MKDIR_FAILURE, Logger.LogType.ERROR, Placeholder.of("directory", outputBase.getName(), "path", outputBase.getAbsolutePath()));
            return;
        }

        Queue<ConfigFile> toConvert = new LinkedList<>();
        this.populateQueue(inputBase, inputBase, toConvert);

        if (toConvert.isEmpty()) {
            return;
        }

        // Templates span every file, so they have to be known before anything is counted: an item that only exists to
        // be inherited from is never converted, and must not be counted towards the progress bar either.
        NexoItemTemplates templates = NexoItemTemplates.collect(toConvert);

        int totalItems = 0;
        for (ConfigFile configFile : toConvert) {
            totalItems += this.countConvertibleItems(configFile.config(), templates);
        }

        BukkitProgressBar progress = this.createProgressBar(player, totalItems, "Converting Nexo items", "items", ConverterOption.ITEMS);

        progress.start();

        PluginNameMapper.getInstance().clearMappingsForPlugin(this.pluginType);
        BlockStatesMapper.getInstance().clearMappingsForPlugin(this.pluginType);
        // Rebuilt by this run; left from the previous one, mappings for removed items would still move textures.
        this.packMappings.clear();
        this.unsupportedFeatures.clear();

        try {
            this.processConfigs(toConvert, outputBase, progress, templates);
            this.logUnsupportedFeatures();
            toConvert.clear();
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__NEXO__ITEMS__CONVERSION_EXCEPTION, e);
        } finally {
            progress.stop();
        }
    }

    private int countItemsInConfig(YamlConfiguration config) {
        Set<String> keys = config.getKeys(false);
        return keys.size();
    }

    private int countConvertibleItems(YamlConfiguration config, NexoItemTemplates templates) {
        int count = 0;
        for (String itemId : config.getKeys(false)) {
            if (!templates.isTemplate(itemId)) {
                count++;
            }
        }
        return count;
    }

    private void processConfigs(Queue<ConfigFile> toConvert, File outputBase, BukkitProgressBar progress, NexoItemTemplates templates) {
        ItemConversionContext<NexoItemConverter> ctx = new ItemConversionContext<>(new ArrayList<>(toConvert),
                (configFile, rawItemId, finalItemId, itemSection, convertedConfig) ->
                        new NexoItemConverter(this, itemSection, finalItemId, convertedConfig),
                null,
                configFile -> {
                    Set<String> itemIds = new LinkedHashSet<>(configFile.config().getKeys(false));
                    itemIds.removeIf(templates::isTemplate);
                    return itemIds;
                },
                (configFile, rawItemId) -> {
                    ConfigurationSection itemSection = configFile.config().getConfigurationSection(rawItemId);
                    return itemSection == null ? null : templates.resolve(rawItemId, itemSection);
                },
                (configFile, rawItemId) -> nexoItemNamespace(configFile.sourceFile().getName()) + ":" + rawItemId
        );
        ctx.scanWithDependencies();
        ctx.convertInOrder(progress, (rawItemId, converter) ->
                PluginNameMapper.getInstance().storeMapping(Plugins.NEXO, rawItemId, converter.getItemId())
        );
        ctx.saveAll(outputBase, this);
    }

    /**
     * The namespace of the items of one Nexo file: its name without {@code .yml}, made a valid resource location
     * namespace ({@code Furniture.yml} -> {@code furniture}, {@code my items.yml} -> {@code my_items}).
     */
    public static String nexoItemNamespace(String fileName) {
        String name = fileName.endsWith(".yml") ? fileName.substring(0, fileName.length() - ".yml".length()) : fileName;
        String namespace = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        return namespace.isEmpty() ? "nexo" : namespace;
    }

    @Override
    public CompletableFuture<Void> convertEmojis(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertEmojisSync(player));
    }

    /** Nexo's height for a glyph that does not set one. */
    private static final int DEFAULT_GLYPH_HEIGHT = 8;

    private void convertEmojisSync(Optional<Player> player) {
        File inputEmojisFolder = new File("plugins/" + this.converterName + "/glyphs");
        File outputEmojisFolder = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/emojis");

        if (!inputEmojisFolder.exists() || !inputEmojisFolder.isDirectory()) {
            this.logDebug(Message.WARNING__CONVERTER__EMOJIS_DIRECTORY_NOT_FOUND, Logger.LogType.INFO, Placeholder.of("path", inputEmojisFolder.getAbsolutePath()));
            return;
        }

        if (!this.resetOutputFolder(outputEmojisFolder)) {
            this.logDebug(Message.ERROR__MKDIR_FAILURE, Logger.LogType.ERROR, Placeholder.of("directory", outputEmojisFolder.getName(), "path", outputEmojisFolder.getAbsolutePath()));
            return;
        }

        Queue<ConfigFile> toConvert = new LinkedList<>();
        this.populateQueue(inputEmojisFolder, inputEmojisFolder, toConvert);

        if (toConvert.isEmpty()) {
            this.log(Message.WARNING__CONVERTER__NO_EMOJIS_FOUND, Logger.LogType.INFO, Placeholder.empty());
            return;
        }

        int totalEmojis = 0;
        for (ConfigFile configFile : toConvert) {
            totalEmojis += this.countItemsInConfig(configFile.config());
        }

        BukkitProgressBar progress = this.createProgressBar(player, totalEmojis, "Converting Nexo emojis", "emojis", ConverterOption.EMOJIS);

        progress.start();

        try {
            this.processEmojisConfigs(toConvert, outputEmojisFolder, progress);
            toConvert.clear();
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__NEXO__EMOJIS__CONVERSION_EXCEPTION, e);
        } finally {
            progress.stop();
        }
    }

    private void processEmojisConfigs(Queue<ConfigFile> toConvert, File outputBaseDir, BukkitProgressBar progress) {
        // A reference glyph names its grid in another glyph, possibly in another file.
        Map<String, ConfigurationSection> glyphsById = new HashMap<>();
        for (ConfigFile configFile : toConvert) {
            for (String key : configFile.config().getKeys(false)) {
                ConfigurationSection glyph = configFile.config().getConfigurationSection(key);
                if (glyph != null) glyphsById.putIfAbsent(key, glyph);
            }
        }
        for (ConfigFile configFile : toConvert) {
            this.convertEmojiFile(configFile, outputBaseDir, progress, glyphsById);
        }
    }

    /**
     * The 0-based {@code row:column} cell a Nexo glyph index points at. Nexo's index is 1-based (or a
     * range {@code 1..3}, whose first value is used) and walks the grid row by row.
     */
    public static String nexoGridCell(String rawIndex, int columns) {
        if (rawIndex == null || columns <= 0) return "0:0";
        String first = rawIndex.split("\\.\\.", 2)[0].trim();
        int index;
        try {
            index = Integer.parseInt(first);
        } catch (NumberFormatException e) {
            return "0:0";
        }
        if (index < 1) return "0:0";
        return ((index - 1) / columns) + ":" + ((index - 1) % columns);
    }

    /**
     * What {@code <glyph:key>} renders: the bitmap the glyph draws from (the glyph itself, or the one it
     * {@code reference}s) and the cell of that bitmap's grid its {@code index} points at.
     */
    public static ImageConversion nexoGlyphConversion(String key, ConfigurationSection glyph, Map<String, ConfigurationSection> glyphsById) {
        String reference = glyph.getString("reference");
        String imageId = key;
        ConfigurationSection gridSource = glyph;
        if (reference != null && !reference.isBlank()) {
            imageId = reference;
            ConfigurationSection referenced = glyphsById.get(reference);
            if (referenced != null) gridSource = referenced;
        }
        String[] cell = nexoGridCell(glyph.getString("index"), gridSource.getInt("columns", 0)).split(":");
        return new ImageConversion("default:" + imageId, Integer.parseInt(cell[0]), Integer.parseInt(cell[1]));
    }

    private void convertEmojiFile(ConfigFile configFile, File outputBaseDir, BukkitProgressBar progress, Map<String, ConfigurationSection> glyphsById) {
        File emojiFile = configFile.sourceFile();
        YamlConfiguration config = configFile.config();

        Set<String> keys = config.getKeys(false);
        YamlConfiguration convertedConfig = new YamlConfiguration();
        ConfigurationSection convertedEmojiSection = convertedConfig.createSection("emoji");

        int convertedCount = 0;

        for (String key : keys) {
            ConfigurationSection emojiSection = config.getConfigurationSection(key);

            if (emojiSection == null) {
                progress.increment();
                continue;
            }

            String finalKey = "default:" + key;
            String permission = emojiSection.getString("permission");
            List<String> placeholders = emojiSection.getStringList("placeholders");

            if (placeholders.isEmpty()) {
                progress.increment();
                continue;
            }

            try {
                ConfigurationSection ceEmojiSection = convertedEmojiSection.createSection(finalKey);

                if (permission != null) {
                    ceEmojiSection.set("permission", permission);
                }

                ceEmojiSection.set("keywords", placeholders);

                String reference = emojiSection.getString("reference");
                ConfigurationSection gridSource = emojiSection;
                String imageKey = finalKey;
                if (this.isValidString(reference)) {
                    imageKey = "default:" + reference;
                    ConfigurationSection referenced = glyphsById.get(reference);
                    if (referenced != null) gridSource = referenced;
                }
                int columns = gridSource.getInt("columns", 0);

                ceEmojiSection.set("image", imageKey + ":" + nexoGridCell(emojiSection.getString("index"), columns));

                CraftEngineImageUtils.register(key, nexoGlyphConversion(key, emojiSection, glyphsById));
                convertedCount++;
            } catch (Exception e) {
                this.logDebug(Message.ERROR__CONVERTER__FAILED_CONVERT_EMOJI, Logger.LogType.ERROR, Placeholder.of("emoji", finalKey, "file", emojiFile.getAbsolutePath()));
            }

            progress.increment();
        }
        if (this.settings.dryRunEnabled()) {
            return;
        }
        if (convertedCount > 0) {
            this.saveConvertedConfig(convertedConfig, configFile, emojiFile, outputBaseDir, "emojis", "emoji");
        }
    }

    @Override
    public CompletableFuture<Void> convertImages(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertImagesSync(player));
    }

    @Override
    public CompletableFuture<Void> convertLanguages(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertLanguagesSync(player));
    }

    @Override
    public CompletableFuture<Void> convertSounds(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertSoundsSync(player));
    }

    @Override
    public CompletableFuture<Void> convertRecipes(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertRecipesSync(player));
    }

    private void convertRecipesSync(Optional<Player> player) {
        File recipesFolder = new File("plugins/" + this.converterName + "/recipes");
        File outputFolder = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/recipes");
        if (!recipesFolder.exists() || !recipesFolder.isDirectory()) {
            this.logDebug(Message.WARNING__CONVERTER__RECIPES_DIRECTORY_NOT_FOUND, Logger.LogType.INFO, Placeholder.of("path", recipesFolder.getAbsolutePath()));
            return;
        }
        if (!this.resetOutputFolder(outputFolder)) {
            this.logDebug(Message.ERROR__MKDIR_FAILURE, Logger.LogType.ERROR, Placeholder.of("directory", outputFolder.getName(), "path", outputFolder.getAbsolutePath()));
            return;
        }
        Map<RecipeType, List<ConfigFile>> toConvert = new HashMap<>();
        this.populateRecipeQueue(recipesFolder, recipesFolder, toConvert);

        int totalRecipes = 0;
        for (List<ConfigFile> configFiles : toConvert.values()) {
            for (ConfigFile configFile : configFiles) {
                totalRecipes += this.countItemsInConfig(configFile.config());
            }
        }

        BukkitProgressBar progress = this.createProgressBar(player, totalRecipes, "Converting Nexo recipes", "recipes", ConverterOption.RECIPES);

        progress.start();

        try {
            this.processRecipeConfigs(toConvert, outputFolder, progress);
            toConvert.clear();
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__NEXO__RECIPES__CONVERSION_EXCEPTION, e);
        } finally {
            progress.stop();
        }
    }

    private void processRecipeConfigs(Map<RecipeType, List<ConfigFile>> toConvert, File outputFolder, BukkitProgressBar progress) {
        for (Map.Entry<RecipeType, List<ConfigFile>> entry : toConvert.entrySet()) {
            RecipeType recipeType = entry.getKey();
            List<ConfigFile> configFiles = entry.getValue();

            for (ConfigFile configFile : configFiles) {
                this.processRecipeConfigFile(configFile, outputFolder, recipeType, progress);
            }
        }
    }

    private void processRecipeConfigFile(ConfigFile configFile, File outputFolder, @Nullable RecipeType fileRecipeType, BukkitProgressBar progress) {
        File recipeFile = configFile.sourceFile();
        YamlConfiguration config = configFile.config();

        if (recipeFile.getName().equalsIgnoreCase("disabled_recipes.yml")) {
            List<String> disabledRecipes = config.getStringList("disabled_recipes");

            if (!disabledRecipes.isEmpty() && !this.settings.dryRunEnabled()) {
                YamlConfiguration convertedConfig = new YamlConfiguration();
                ConfigurationSection disableRecipeSection = this.getOrCreateSection(this.getOrCreateSection(convertedConfig, "recipe"), "disable-vanilla-recipes");
                disableRecipeSection.set("list", disabledRecipes);
                convertedConfig.setComments("recipe", List.of("Please Merge this file with the config.yml already inside CraftEngine"));
                try {
                    convertedConfig.save(new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/config.yml"));
                } catch (IOException e) {
                    Logger.error(Message.ERROR__CONVERTER__FAILED_SAVE_FILE, e, Placeholder.of("file", recipeFile.getAbsolutePath()));
                }
            }
            progress.increment();
            return;
        }

        Set<String> keys = config.getKeys(false);

        if (fileRecipeType == null) {
            this.logDebug(Message.WARNING__CONVERTER__NEXO__RECIPE__COULD_NOT_DETERMINE_RECIPE_TYPE, Logger.LogType.WARNING, Placeholder.of("file", recipeFile.getAbsolutePath()));
            keys.forEach(key -> progress.increment());
            return;
        }

        YamlConfiguration convertedConfig = new YamlConfiguration();
        ConfigurationSection recipesSection = convertedConfig.createSection("recipes");
        int convertedCount = 0;

        for (String key : keys) {
            ConfigurationSection recipeSection = config.getConfigurationSection(key);
            if (recipeSection == null) {
                progress.increment();
                continue;
            }

            // Nexo has one smithing type: a recipe naming a trim_pattern applies that trim, any other transforms.
            RecipeType recipeType = fileRecipeType == RecipeType.SMITHING_TRANSFORM && this.isValidString(recipeSection.getString("trim_pattern"))
                    ? RecipeType.SMITHING_TRIM
                    : fileRecipeType;
            String finalRecipeId = recipeType.name().toLowerCase(Locale.ROOT) + ":" + key;
            ConfigurationSection ceRecipeSection = recipesSection.createSection(finalRecipeId);
            AbstractRecipe recipe = null;
            this.unresolvedIngredients.get().clear();

            switch (recipeType) {
                case SHAPELESS -> {
                    ShapelessRecipe shapeless = new ShapelessRecipe();
                    this.setCategory(recipeSection, shapeless, CraftingRecipeCategory.class);
                    this.setGroup(shapeless, recipeSection);

                    // Nexo takes the ingredients as named sections or as a list of them.
                    for (ConfigurationSection ingredient : shapelessIngredients(recipeSection)) {
                        String ingredientStr = this.convertIngredient(ingredient, finalRecipeId);
                        if (this.isValidString(ingredientStr)) {
                            shapeless.addIngredient(new CraftingIngredient(ingredientStr));
                        }
                    }
                    if (shapeless.getIngredients().isEmpty() && this.unresolvedIngredients.get().isEmpty()) {
                        this.logDebug(Message.ERROR__CONVERTER__RECIPES__NO_VALID_INGREDIENTS, Logger.LogType.WARNING, Placeholder.of("recipe", finalRecipeId, "file", recipeFile.getAbsolutePath()));
                        recipesSection.set(finalRecipeId, null);
                    } else {
                        recipe = shapeless;
                    }
                }

                case SHAPED -> {
                    ShapedRecipe shaped = new ShapedRecipe();
                    this.setCategory(recipeSection, shaped, CraftingRecipeCategory.class);
                    this.setGroup(shaped, recipeSection);

                    List<String> pattern = recipeSection.getStringList("shape");
                    if (!pattern.isEmpty()) {
                        shaped.setPattern(pattern);
                    }

                    ConfigurationSection ingredientsSection = recipeSection.getConfigurationSection("ingredients");
                    if (this.isNotNull(ingredientsSection)) {
                        for (String letter : ingredientsSection.getKeys(false)) {
                            String ingredientStr = this.convertItemOrTag(ingredientsSection, letter, finalRecipeId);
                            if (this.isValidString(ingredientStr)) {
                                shaped.addIngredient(letter, new CraftingIngredient(ingredientStr));
                            }
                        }
                    }
                    recipe = shaped;
                }

                case SMELTING, BLASTING, SMOKING, CAMPFIRE_COOKING -> {
                    CookingRecipe cooking = new CookingRecipe(recipeType);
                    this.setCategory(recipeSection, cooking, CookingRecipeCategory.class);
                    this.setGroup(cooking, recipeSection);

                    cooking.setExperience((float) recipeSection.getDouble("experience", 0.0));
                    cooking.setTime(recipeSection.getInt("cookingTime", 200));

                    String ingredient = this.getIngredient(recipeSection, "input", finalRecipeId);
                    if (this.isValidString(ingredient)) {
                        cooking.setIngredient(ingredient);
                    }
                    recipe = cooking;
                }

                case STONECUTTING -> {
                    StonecuttingRecipe stonecutting = new StonecuttingRecipe();
                    this.setGroup(stonecutting, recipeSection);

                    String ingredient = this.getIngredient(recipeSection, "input", finalRecipeId);
                    if (this.isValidString(ingredient)) {
                        stonecutting.setIngredient(ingredient);
                    }
                    recipe = stonecutting;
                }

                case BREWING -> {
                    BrewingRecipe brewing = new BrewingRecipe();

                    String container = this.getIngredient(recipeSection, "input", finalRecipeId);
                    if (this.isValidString(container)) {
                        brewing.setContainer(container);
                    }

                    String ingredient = this.getIngredient(recipeSection, "ingredient", finalRecipeId);
                    if (this.isValidString(ingredient)) {
                        brewing.setIngredient(ingredient);
                    }
                    recipe = brewing;
                }

                case SMITHING_TRANSFORM -> {
                    SmithingTransformRecipe transform = new SmithingTransformRecipe();

                    String template = this.getIngredient(recipeSection, "template", finalRecipeId);
                    if (this.isValidString(template)) {
                        transform.setTemplateType(template);
                    }

                    String base = this.getIngredient(recipeSection, "base", finalRecipeId);
                    if (this.isValidString(base)) {
                        transform.setBase(base);
                    }

                    String addition = this.getIngredient(recipeSection, "addition", finalRecipeId);
                    if (this.isValidString(addition)) {
                        transform.setAddition(addition);
                    }

                    // copy_components is Nexo's key; copy_meta is the older name it still migrates.
                    if (!recipeSection.getBoolean("copy_components", true)
                            || (recipeSection.contains("copy_meta") && !recipeSection.getBoolean("copy_meta", true))) {
                        transform.setMergeComponents(false);
                    }

                    if (recipeSection.getBoolean("keep_durability", false)) {
                        KeepComponentsProcessor processor = new KeepComponentsProcessor();
                        processor.addComponent("minecraft:damage");
                        transform.addPostProcessor(processor);
                    }

                    if (recipeSection.getBoolean("copy_enchantments", false)) {
                        transform.addPostProcessor(new MergeEnchantmentsProcessor());
                    }

                    if (recipeSection.getBoolean("copy_trim", true)) {
                        KeepComponentsProcessor processor = new KeepComponentsProcessor();
                        processor.addComponent("minecraft:trim");
                        transform.addPostProcessor(processor);
                    }

                    if (recipeSection.getBoolean("copy_pdc", false)) {
                        transform.addPostProcessor(new KeepCustomDataProcessor());
                    }

                    recipe = transform;
                }

                case SMITHING_TRIM -> {
                    SmithingTrimRecipe trim = new SmithingTrimRecipe();

                    String template = this.getIngredient(recipeSection, "template", finalRecipeId);
                    if (this.isValidString(template)) {
                        trim.setTemplateType(template);
                    }

                    String base = this.getIngredient(recipeSection, "base", finalRecipeId);
                    if (this.isValidString(base)) {
                        trim.setBase(base);
                    }

                    String addition = this.getIngredient(recipeSection, "addition", finalRecipeId);
                    if (this.isValidString(addition)) {
                        trim.setAddition(addition);
                    }

                    String pattern = recipeSection.getString("trim_pattern");
                    if (this.isValidString(pattern)) {
                        trim.setPattern(pattern.contains(":") ? pattern : "minecraft:" + pattern);
                    }

                    recipe = trim;
                }

                default -> {
                    Placeholder.Builder placeholderBuilder = Placeholder.builder();
                    placeholderBuilder.register("type", recipeType.name())
                            .register("recipe", finalRecipeId)
                            .register("file", recipeFile.getAbsolutePath());
                    this.logDebug(Message.ERROR__CONVERTER__NEXO__UNSUPPORTED_RECIPE_TYPE, Logger.LogType.WARNING, placeholderBuilder.build());
                }
            }

            List<String> unresolved = this.unresolvedIngredients.get();
            if (recipe != null && !unresolved.isEmpty()) {
                // Dropping the ingredient and keeping the recipe left its slot empty: a cheaper recipe than the one
                // configured. Skip it instead, loudly, so it can be converted once those items are.
                Logger.warn("Recipe " + finalRecipeId + " was skipped: no converted item for " + unresolved
                        + ". Convert the items first, then the recipes.");
                recipesSection.set(finalRecipeId, null);
                recipe = null;
            }

            if (recipe != null) {
                RecipeResult result = this.convertResult(recipeSection, finalRecipeId);
                if (result != null || recipeType == RecipeType.SMITHING_TRIM) {
                    if (result != null) {
                        recipe.setResult(result);
                    }
                    recipe.serialize(ceRecipeSection);
                    convertedCount++;
                } else {
                    recipesSection.set(finalRecipeId, null);
                }
            }
            progress.increment();
        }

        if (this.settings.dryRunEnabled()) {
            return;
        }
        if (convertedCount > 0) {
            this.saveConvertedConfig(convertedConfig, configFile, recipeFile, outputFolder, "recipes", "recipe");
        }
    }


    private <T extends Enum<T>> void setCategory(ConfigurationSection source, CraftingAbstractRecipe<T> target, Class<T> enumClass) {
        String category = source.getString("category");
        if (this.isValidString(category)) {
            try {
                target.setCategory(Enum.valueOf(enumClass, category.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    private void setGroup(AbstractRecipe target, ConfigurationSection source) {
        String group = source.getString("group");
        if (!this.isValidString(group)) {
            return;
        }
        if (target instanceof CraftingAbstractRecipe<?> craftingRecipe) {
            craftingRecipe.setGroup(group);
        } else if (target instanceof StonecuttingRecipe stonecuttingRecipe) {
            stonecuttingRecipe.setGroup(group);
        }
    }

    private @Nullable String getIngredient(ConfigurationSection parentSection, String key, String finalRecipeId) {
        ConfigurationSection section = parentSection.getConfigurationSection(key);
        if (this.isNotNull(section)) {
            String tag = section.getString("tag");
            if (this.isValidString(tag)) {
                return "#" + tag;
            }

            String minecraftType = section.getString("minecraft_type");
            if (this.isValidString(minecraftType)) {
                return this.namespaced(minecraftType.toLowerCase(Locale.ROOT));
            }

            String minecraftItem = section.getString("minecraft_item");
            if (this.isValidString(minecraftItem)) {
                return this.namespaced(minecraftItem.toLowerCase(Locale.ROOT));
            }

            String nexoItem = section.getString("nexo_item");
            if (this.isValidString(nexoItem)) {
                String newName = PluginNameMapper.getInstance().getNewName(Plugins.NEXO, nexoItem);
                if (this.isValidString(newName)) {
                    return newName;
                } else {
                    this.unresolvedIngredients.get().add(nexoItem);
                    this.logDebug(Message.WARNING__CONVERTER__NEXO__RECIPE__NO_MAPPING_INPUT, Logger.LogType.WARNING, Placeholder.of("item", nexoItem, "recipe", finalRecipeId));
                }
            }
        }
        return null;
    }

    /** Nexo items the recipe being converted refers to but no converted item maps; per thread, reset per recipe. */
    private final ThreadLocal<List<String>> unresolvedIngredients = ThreadLocal.withInitial(ArrayList::new);

    /** A shapeless recipe's ingredients: the sections under {@code ingredients}, or the entries of its list form. */
    public static List<ConfigurationSection> shapelessIngredients(ConfigurationSection recipeSection) {
        List<ConfigurationSection> ingredients = new ArrayList<>();
        ConfigurationSection ingredientsSection = recipeSection.getConfigurationSection("ingredients");
        if (ingredientsSection != null) {
            for (String key : ingredientsSection.getKeys(false)) {
                ConfigurationSection ingredient = ingredientsSection.getConfigurationSection(key);
                if (ingredient != null) ingredients.add(ingredient);
            }
            return ingredients;
        }
        for (Object entry : recipeSection.getList("ingredients", List.of())) {
            // List entries load as maps: wrap them, detached from the source file.
            if (entry instanceof Map<?, ?> map) {
                ingredients.add(new YamlConfiguration().createSection("ingredient", map));
            } else if (entry instanceof ConfigurationSection section) {
                ingredients.add(section);
            }
        }
        return ingredients;
    }

    private String convertItemOrTag(ConfigurationSection section, String key, String recipeId) {
        ConfigurationSection ingredient = section.getConfigurationSection(key);
        return ingredient == null ? null : this.convertIngredient(ingredient, recipeId);
    }

    private String convertIngredient(ConfigurationSection ingredient, String recipeId) {
        String tag = ingredient.getString("tag");
        if (this.isValidString(tag)) {
            return "#" + tag;
        }

        String minecraftType = ingredient.getString("minecraft_type");
        if (this.isValidString(minecraftType)) {
            return this.namespaced(minecraftType.toLowerCase(Locale.ROOT));
        }

        String minecraftItem = ingredient.getString("minecraft_item");
        if (this.isValidString(minecraftItem)) {
            return this.namespaced(minecraftItem.toLowerCase(Locale.ROOT));
        }

        String nexoItem = ingredient.getString("nexo_item");
        if (this.isValidString(nexoItem)) {
            String newName = PluginNameMapper.getInstance().getNewName(Plugins.NEXO, nexoItem);
            if (this.isValidString(newName)) {
                return newName;
            } else {
                this.unresolvedIngredients.get().add(nexoItem);
                this.logDebug(Message.WARNING__CONVERTER__NEXO__RECIPE__NO_MAPPING_INGREDIENT, Logger.LogType.WARNING, Placeholder.of("item", nexoItem, "recipe", recipeId));
            }
        }


        return null;
    }

    private RecipeResult convertResult(ConfigurationSection recipeSection, String finalRecipeId) {
        ConfigurationSection resultSection = recipeSection.getConfigurationSection("result");
        if (this.isNotNull(resultSection)) {
            String id = null;

            String minecraftType = resultSection.getString("minecraft_type");
            if (this.isValidString(minecraftType)) {
                id = this.namespaced(minecraftType.toLowerCase(Locale.ROOT));
            }

            String minecraftItem = resultSection.getString("minecraft_item");
            if (this.isValidString(minecraftItem)) {
                id = this.namespaced(minecraftItem.toLowerCase(Locale.ROOT));
            }

            String nexoItem = resultSection.getString("nexo_item");
            if (this.isValidString(nexoItem)) {
                String newName = PluginNameMapper.getInstance().getNewName(Plugins.NEXO, nexoItem);
                if (this.isValidString(newName)) {
                    id = newName;
                } else {
                    this.logDebug(Message.WARNING__CONVERTER__NEXO__RECIPE__NO_MAPPING_RESULT, Logger.LogType.WARNING, Placeholder.of("item", nexoItem, "recipe", finalRecipeId));
                }
            }
            if (this.isValidString(id)) {
                RecipeResult recipeResult = new RecipeResult(id);

                int amount = resultSection.getInt("amount", 1);
                if (amount != 1) {
                    recipeResult.setCount(amount);
                }

                return recipeResult;
            }


        }
        return null;
    }


    private void populateRecipeQueue(File baseDir, File currentDir, Map<RecipeType, List<ConfigFile>> toConvert) {
        File[] files = currentDir.listFiles();
        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file.isDirectory()) {
                this.populateRecipeQueue(baseDir, file, toConvert);
            } else if (file.isFile() && file.getName().endsWith(".yml")) {
                Optional<FileCacheEntry<YamlConfiguration>> entry = FileCacheManager.getYamlCache().getEntryFile(file.toPath());
                if (entry.isPresent()) {
                    RecipeType recipeType = this.determineRecipeType(file, baseDir);
                    if (recipeType != null || file.getName().equalsIgnoreCase("disabled_recipes.yml")) {
                        ConfigFile configFile = new ConfigFile(file, baseDir, entry.get().getData());
                        toConvert.computeIfAbsent(recipeType, k -> new ArrayList<>()).add(configFile);
                    } else {
                        this.logDebug(Message.WARNING__CONVERTER__NEXO__RECIPE__COULD_NOT_DETERMINE_RECIPE_TYPE, Logger.LogType.WARNING, Placeholder.of("file", file.getAbsolutePath()));
                    }
                } else {
                    this.logDebug(Message.WARNING__CONVERTER__NEXO__RECIPE__ERROR__FAILED_LOAD_RECIPE_FILE, Logger.LogType.WARNING, Placeholder.of("file", file.getAbsolutePath()));
                }
            }
        }
    }

    private @Nullable RecipeType determineRecipeType(File file, File baseDir) {
        String relativePath = baseDir.toURI().relativize(file.getParentFile().toURI()).getPath();

        String[] pathParts = relativePath.split("/");
        if (pathParts.length > 0) {
            RecipeType fromDirectory = this.parseRecipeType(pathParts[0]);
            if (fromDirectory != null) {
                return fromDirectory;
            }
        }

        // Nexo also accepts a flat layout where the file itself names the type, e.g. recipes/smithing.yml
        String fileName = file.getName();
        return this.parseRecipeType(fileName.substring(0, fileName.length() - ".yml".length()));
    }

    private @Nullable RecipeType parseRecipeType(String name) {
        if (!this.isValidString(name)) {
            return null;
        }

        // Nexo's own ids where they differ from the vanilla recipe type names.
        switch (name.toLowerCase(Locale.ROOT)) {
            case "smithing" -> {
                return RecipeType.SMITHING_TRANSFORM;
            }
            case "furnace" -> {
                return RecipeType.SMELTING;
            }
            case "campfire" -> {
                return RecipeType.CAMPFIRE_COOKING;
            }
            default -> {
            }
        }

        try {
            return RecipeType.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void convertSoundsSync(Optional<Player> player) {
        File inputSoundFile = new File("plugins/" + this.converterName + "/sounds.yml");
        File outputSoundFile = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/sounds/sounds.yml");

        if (!inputSoundFile.exists() || !inputSoundFile.isFile()) {
            this.logDebug(Message.WARNING__CONVERTER__NEXO__SOUND__FILE_NOT_FOUND, Logger.LogType.INFO, Placeholder.of("path", inputSoundFile.getAbsolutePath()));
            return;
        }

        if (!outputSoundFile.getParentFile().exists()) {
            if (!outputSoundFile.getParentFile().mkdirs()) {
                this.log(Message.ERROR__MKDIR_FAILURE, Logger.LogType.ERROR, Placeholder.of("directory", outputSoundFile.getName(), "path", outputSoundFile.getAbsolutePath()));
                return;
            }
        }

        fr.robie.yamllibrary.file.YamlConfiguration configuration = fr.robie.yamllibrary.file.YamlConfiguration.loadConfiguration(inputSoundFile);
        List<fr.robie.yamllibrary.ConfigurationSection> sounds = configuration.getSectionList("sounds");

        int totalSounds = sounds.size();


        BukkitProgressBar progress = this.createProgressBar(player, totalSounds, "Converting Nexo sounds", "sounds", ConverterOption.SOUNDS);

        progress.start();

        fr.robie.yamllibrary.file.YamlConfiguration convertedConfig = new fr.robie.yamllibrary.file.YamlConfiguration();
        // Sound ids are dotted (nexo:music.something): with the default '.' separator each dot would nest a section.
        convertedConfig.options().pathSeparator('\n');
        fr.robie.yamllibrary.ConfigurationSection soundsSection = convertedConfig.createSection("sounds");
        fr.robie.yamllibrary.ConfigurationSection jukeboxSongsSection = convertedConfig.createSection("jukebox-songs");

        for (fr.robie.yamllibrary.ConfigurationSection soundEntry : sounds) {
            try {
//                this.convertSoundEntry(soundEntry.getValues(false), soundsSection, jukeboxSongsSection, progress);

                String id = soundEntry.getString("id");
                if (id == null || id.isEmpty()) {
                    progress.increment();
                    continue;
                }

                SoundConfiguration soundConfiguration = new SoundConfiguration()
                        .setReplace(soundEntry.getBoolean("replace", false));

                String sound = soundEntry.getString("sound");
                if (sound != null && !sound.isEmpty()) {
                    soundConfiguration.addSound(this.createSound(sound, soundEntry));
                }

                List<?> soundsList = soundEntry.getList("sounds", List.of());
                for (Object soundObj : soundsList) {
                    // The YAML loader keeps list entries as maps: wrap them, detached from the source file.
                    if (soundObj instanceof Map<?, ?> soundMap) {
                        soundObj = new YamlConfiguration().createSection("sound", soundMap);
                    }
                    if (soundObj instanceof ConfigurationSection soundSection) {
                        String name = soundSection.getString("name");
                        if (name != null && !name.isEmpty()) {
                            soundConfiguration.addSound(this.createSound(name, soundSection));
                        }
                    } else if (soundObj instanceof String soundName) {
                        soundConfiguration.addSound(this.createSound(soundName, soundEntry));
                    }
                }

                fr.robie.yamllibrary.ConfigurationSection soundIdSection = soundsSection.createSection(id);
                soundConfiguration.serialize(soundIdSection);

                fr.robie.yamllibrary.ConfigurationSection jukeboxPlayable = soundEntry.getConfigurationSection("jukebox_playable");
                if (jukeboxPlayable != null) {
                    fr.robie.yamllibrary.ConfigurationSection jukeboxSoundSectionId = jukeboxSongsSection.createSection(id);
                    JukeboxSongConfiguration jukeboxConfig = new JukeboxSongConfiguration()
                            .setSound(id);

                    // A Nexo duration: a plain number of seconds or a string with units (180, "3m", "2m30s").
                    // length_in_seconds is the older key Nexo migrates to it.
                    Object rawDuration = jukeboxPlayable.get("duration", jukeboxPlayable.get("length_in_seconds"));
                    if (rawDuration != null) {
                        double length = fr.robie.craftengineconverter.converter.nexo.NexoItemConverter.nexoSeconds(rawDuration, -1);
                        if (length > 0) {
                            jukeboxConfig.setLength(length);
                        } else {
                            this.logDebug(Message.ERROR__CONVERTER__NEXO__SOUND__INVALID_DURATION_FORMAT, Logger.LogType.INFO, Placeholder.of("duration", String.valueOf(rawDuration), "sound", id));
                        }
                    }
                    String description = jukeboxPlayable.getString("description");
                    if (description != null) {
                        jukeboxConfig.setDescription(description);
                    }
                    int comparatorOutput = jukeboxPlayable.getInt("comparator_output", 15);
                    jukeboxConfig.setComparatorOutput(comparatorOutput);

                    int range = jukeboxPlayable.getInt("range", 32);
                    jukeboxConfig.setRange(range);

                    jukeboxConfig.serialize(jukeboxSoundSectionId);
                }

                progress.increment();

            } catch (Exception e) {
                Object idObj = soundEntry.get("id");
                String soundId = idObj != null ? idObj.toString() : "unknown";
                this.logDebug(Message.ERROR__CONVERTER__FAILED_CONVERT_SOUND, Logger.LogType.ERROR, Placeholder.of("sound", soundId, "file", String.valueOf(inputSoundFile)));
                progress.increment();
            }
        }

        if (!this.settings.dryRunEnabled()) {
            if (jukeboxSongsSection.getKeys(false).isEmpty()) {
                convertedConfig.set("jukebox-songs", null);
            }
            if (soundsSection.getKeys(false).isEmpty()) {
                convertedConfig.set("sounds", null);
            }
            try {
                convertedConfig.save(outputSoundFile);
            } catch (IOException e) {
                Logger.error(Message.ERROR__CONVERTER__FAILED_SAVE_FILE, e, Placeholder.of("file", outputSoundFile.getAbsolutePath()));
            }
        }
        progress.stop();
    }

    /** Nexo lets a sound name its file ({@code nexo:music/song.ogg}); the sound event wants it without the extension. */
    public static String nexoSoundName(String soundName) {
        return soundName.endsWith(".ogg") ? soundName.substring(0, soundName.length() - ".ogg".length()) : soundName;
    }

    private Sound createSound(String soundName, fr.robie.yamllibrary.ConfigurationSection configurationSection) {
        soundName = nexoSoundName(soundName);
        boolean stream = configurationSection.getBoolean("stream");
        boolean preload = configurationSection.getBoolean("preload");
        float volume = (float) configurationSection.getDouble("volume",1.0);
        float pitch = (float) configurationSection.getDouble("pitch", 1.0);
        int weight = configurationSection.getInt("weight",1);
        int attenuationDistance = configurationSection.getInt("attenuation_distance",16);

        if (!stream && !preload && volume == 1.0f && pitch == 1.0f && weight == 1 && attenuationDistance == 16) {
            return new SimpleSound(soundName);
        }

        return new ComplexSound(soundName)
                .setStream(stream)
                .setPreload(preload)
                .setVolume(volume)
                .setPitch(pitch)
                .setWeight(weight)
                .setAttenuationDistance(attenuationDistance);
    }

    /**
     * Loads languages.yml keeping its keys whole: translation keys are dotted ({@code chat.greeting}), and the
     * default '.' separator would turn each of them into nested sections.
     */
    private static YamlConfiguration loadNexoLanguages(File languagesFile) {
        YamlConfiguration configuration = new YamlConfiguration();
        configuration.options().pathSeparator('\n');
        try {
            configuration.load(languagesFile);
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__NEXO__LANGUAGES__LOAD_FAILURE, e, Placeholder.of("file", languagesFile.getAbsolutePath()));
        }
        return configuration;
    }

    /**
     * The translations of one language, key to text. A section loaded with {@link #loadNexoLanguages} keeps dotted
     * keys whole; a key written as nested sections is joined back with dots. Only text values are translations.
     */
    public static Map<String, String> nexoTranslations(ConfigurationSection langSection) {
        char separator = langSection.getRoot() != null ? langSection.getRoot().options().pathSeparator() : '.';
        Map<String, String> translations = new LinkedHashMap<>();
        for (String path : langSection.getKeys(true)) {
            if (langSection.isConfigurationSection(path)) continue;
            Object value = langSection.get(path);
            if (value == null) continue;
            translations.put(path.replace(separator, '.'), String.valueOf(value));
        }
        return translations;
    }

    private void convertLanguagesSync(Optional<Player> player) {
        File languagesFile = new File("plugins/" + this.converterName + "/languages.yml");
        File outputFile = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/languages/languages.yml");

        if (!languagesFile.exists() || !languagesFile.isFile()) {
            this.logDebug(Message.WARNING__CONVERTER__LANGUAGES_FILE_NOT_FOUND, Logger.LogType.INFO, Placeholder.of("path", languagesFile.getAbsolutePath()));
            return;
        }

        YamlConfiguration yamlConfiguration = loadNexoLanguages(languagesFile);
        Set<String> languagesKeys = yamlConfiguration.getKeys(false);

        int totalTranslations = 0;
        for (String langKey : languagesKeys) {
            ConfigurationSection langSection = yamlConfiguration.getConfigurationSection(langKey);
            if (langSection != null) {
                totalTranslations += nexoTranslations(langSection).size();
            }
        }

        if (totalTranslations == 0) {
            this.log(Message.WARNING__CONVERTER__NEXO__LANGUAGE__NO_LANGUAGES_FOUND, Logger.LogType.INFO, Placeholder.empty());
            return;
        }

        BukkitProgressBar progress = this.createProgressBar(player, totalTranslations, "Converting Nexo languages", "translations", ConverterOption.LANGUAGES);
        progress.start();

        try {
            YamlConfiguration craftEngineLanguages = new YamlConfiguration();
            craftEngineLanguages.options().pathSeparator('\\');

            for (String langKey : languagesKeys) {
                ConfigurationSection langSection = yamlConfiguration.getConfigurationSection(langKey);
                if (langSection == null) {
                    continue;
                }

                for (Map.Entry<String, String> translation : nexoTranslations(langSection).entrySet()) {
                    String translationKey = translation.getKey();
                    try {
                        String translationValue = translation.getValue();
                        String craftEngineLangKey = langKey.equals("global") ? "en" : langKey;
                        String finalTranslationKey = "translations\\" + craftEngineLangKey + "\\" + translationKey;
                        craftEngineLanguages.set(finalTranslationKey, translationValue);
                    } catch (Exception e) {
                        this.logDebug(Message.ERROR__CONVERTER__NEXO__LANGUAGE__FAILED_CONVERT_TRANSLATION, Logger.LogType.ERROR, Placeholder.of("key", translationKey, "lang", langKey));
                    }
                    progress.increment();
                }
            }

            if (!this.settings.dryRunEnabled()) {
                craftEngineLanguages.save(outputFile);
            }
        } catch (IOException e) {
            Logger.error(Message.ERROR__CONVERTER__FAILED_SAVE_FILE, e, Placeholder.of("file", outputFile.getAbsolutePath()));
        } finally {
            progress.stop();
        }
    }


    private void convertImagesSync(Optional<Player> player) {
        File inputBase = new File("plugins/" + this.converterName + "/glyphs");
        File outputFolder = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/configuration/images");

        if (!inputBase.exists() || !inputBase.isDirectory()) {
            this.logDebug(Message.WARNING__CONVERTER__GLYPH_DIRECTORY_NOT_FOUND, Logger.LogType.INFO, Placeholder.of("path", inputBase.getAbsolutePath()));
            return;
        }

        if (!this.resetOutputFolder(outputFolder)) {
            this.logDebug(Message.ERROR__MKDIR_FAILURE, Logger.LogType.ERROR, Placeholder.of("directory", outputFolder.getName(), "path", outputFolder.getAbsolutePath()));
            return;
        }

        Queue<ConfigFile> toConvert = new LinkedList<>();
        this.populateQueue(inputBase, inputBase, toConvert);

        if (toConvert.isEmpty()) {
            this.log(Message.WARNING__CONVERTER__NEXO__GLYPH__NO_GLYPHS_FOUND, Logger.LogType.INFO, Placeholder.empty());
            return;
        }

        int totalImages = 0;
        for (ConfigFile configFile : toConvert) {
            totalImages += this.countItemsInConfig(configFile.config());
        }

        BukkitProgressBar progress = this.createProgressBar(player, totalImages, "Converting Nexo images", "images", ConverterOption.IMAGES);

        progress.start();

        try {
            this.processImagesConfigs(toConvert, outputFolder, progress);
            toConvert.clear();
        } catch (Exception e) {
            Logger.error(Message.ERROR__CONVERTER__NEXO__IMAGES__CONVERSION_EXCEPTION, e);
        } finally {
            progress.stop();
        }
    }

    private void processImagesConfigs(Queue<ConfigFile> toConvert, File outputBase, BukkitProgressBar progress) {
        Map<String, ConfigurationSection> glyphsById = new HashMap<>();
        for (ConfigFile configFile : toConvert) {
            for (String key : configFile.config().getKeys(false)) {
                ConfigurationSection glyph = configFile.config().getConfigurationSection(key);
                if (glyph != null) glyphsById.putIfAbsent(key, glyph);
            }
        }
        for (ConfigFile configFile : toConvert) {
            this.processImageFile(configFile, outputBase, progress, glyphsById);
        }
    }

    private void processImageFile(ConfigFile configFile, File outputBase, BukkitProgressBar progress, Map<String, ConfigurationSection> glyphsById) {
        String fileName = configFile.sourceFile().getName();
        YamlConfiguration config = configFile.config();

        YamlConfiguration convertedConfig = new YamlConfiguration();
        ConfigurationSection imagesSection = convertedConfig.createSection("images");
        Set<String> keys = config.getKeys(false);

        int convertedCount = 0;

        for (String key : keys) {
            ConfigurationSection imageSection = config.getConfigurationSection(key);

            if (imageSection == null) {
                progress.increment();
                continue;
            }

            try {
                String finalKey = "default:" + key;

                // A reference glyph has no texture of its own: it draws a cell of the glyph it names, whose bitmap
                // is written there. Written here it would be a bitmap without a file, which CraftEngine rejects.
                String reference = imageSection.getString("reference");
                if (this.isValidString(reference)) {
                    if (glyphsById.containsKey(reference)) {
                        CraftEngineImageUtils.register(key, nexoGlyphConversion(key, imageSection, glyphsById));
                    } else {
                        this.logDebug(Message.ERROR__CONVERTER__NEXO__GLYPH__FAILED_CONVERT, Logger.LogType.WARNING, Placeholder.of("glyph", key, "file", fileName));
                    }
                    progress.increment();
                    continue;
                }

                int rows = imageSection.getInt("rows", 0);
                int cols = imageSection.getInt("columns", 0);

                Bitmap<?> bitmap;
                if (rows > 0 && cols > 0) {
                    bitmap = new MultipleCharactersBitmapConfiguration(finalKey)
                            .setGridSizeRow(rows)
                            .setGridSizeColumn(cols);
                } else {
                    SingleCharacterBitmapConfiguration single = new SingleCharacterBitmapConfiguration(finalKey);
                    String charStr = imageSection.getString("char");
                    if (this.isValidString(charStr)) {
                        single.setCharacter(charStr.charAt(0));
                    }
                    bitmap = single;
                }

                String texture = imageSection.getString("texture");
                if (this.isValidString(texture)) {
                    bitmap.setFile(this.namespaced(texture));
                }

                // Nexo defaults both to 8, each on its own: an ascent alone does not change the height.
                int ascent = imageSection.getInt("ascent", DEFAULT_GLYPH_HEIGHT);
                int height = imageSection.getInt("height", DEFAULT_GLYPH_HEIGHT);

                bitmap.setAscent(ascent).setHeight(height);

                String font = imageSection.getString("font");
                if (this.isValidString(font)) {
                    bitmap.setFont(font);
                }

                bitmap.serialize(imagesSection);

                CraftEngineImageUtils.register(key, nexoGlyphConversion(key, imageSection, glyphsById));
                convertedCount++;
            } catch (Exception e) {
                this.logDebug(Message.ERROR__CONVERTER__NEXO__GLYPH__FAILED_CONVERT, Logger.LogType.ERROR, Placeholder.of("glyph", key, "file", fileName));
            }

            progress.increment();
        }
        if (this.settings.dryRunEnabled()) {
            return;
        }
        if (convertedCount > 0) {
            try {
                Path relative = configFile.baseDir().toPath().relativize(configFile.sourceFile().toPath());
                File output = new File(outputBase, relative.toString());

                if (!output.getParentFile().exists()) {
                    if (!output.getParentFile().mkdirs()) {
                        this.logDebug(Message.ERROR__MKDIR_FAILURE, Logger.LogType.ERROR, Placeholder.of("directory", output.getParentFile().getName(), "path", output.getParentFile().getAbsolutePath()));
                    }
                }

                convertedConfig.save(output);
            } catch (IOException e) {
                Logger.error(Message.ERROR__CONVERTER__NEXO__IMAGES__SAVE_FAILURE, e, Placeholder.of("file", fileName));
            } catch (IllegalArgumentException e) {
                Logger.error(Message.ERROR__CONVERTER__NEXO__IMAGES__RELATIVE_PATH_FAILURE, e, Placeholder.of("file", configFile.sourceFile().getPath()));
            }
        }
    }

    @Override
    public CompletableFuture<Void> convertPack(boolean async, Optional<Player> player) {
        return this.executeTask(async, () -> this.convertPackSync(player));
    }

    private int countFilesInZip(File zipFile) {
        int count = 0;

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(Files.newInputStream(zipFile.toPath())))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                try {
                    validateZipEntryName(entry.getName());
                    if (!entry.isDirectory()) {
                        count++;
                    }
                } catch (IOException ignored) {
                }
                zis.closeEntry();
            }
        } catch (IOException e) {
            this.logDebug(Message.ERROR__FAILED_COUNT_FILES_ZIP, Logger.LogType.ERROR, Placeholder.of("zip", zipFile.getName(), "message", e.getMessage()));
        }

        return count;
    }

    private void convertPackSync(Optional<Player> optionalPlayer) {
        ExecutorService executor = null;
        try {
            File inputPackFile = new File("plugins/" + this.converterName + "/pack");
            File outputPackFile = new File(this.plugin.getDataFolder(), "converted/" + this.converterName + "/CraftEngine/resources/craftengineconverter/resourcepack");

            if (!inputPackFile.exists() || !inputPackFile.isDirectory()) {
                this.log(Message.WARNING__CONVERTER__PACK_DIRECTORY_NOT_FOUND, Logger.LogType.WARNING, Placeholder.of("path", inputPackFile.getAbsolutePath()));
                return;
            }

            if (!this.resetOutputFolder(outputPackFile)) {
                this.logDebug(Message.ERROR__MKDIR_FAILURE, Logger.LogType.ERROR, Placeholder.of("directory", outputPackFile.getName(), "path", outputPackFile.getAbsolutePath()));
                return;
            }

            int totalFiles = 0;

            File mainAssetsFolder = new File(inputPackFile, "assets");
            totalFiles += this.countFilesInDirectory(mainAssetsFolder);

            File nexoExternalPacksFolder = new File(inputPackFile, "external_packs");
            if (nexoExternalPacksFolder.exists() && nexoExternalPacksFolder.isDirectory()) {
                File[] externalPacks = nexoExternalPacksFolder.listFiles();
                if (externalPacks != null) {
                    for (File externalPack : externalPacks) {
                        if (externalPack.isDirectory()) {
                            File externalPackAssetsFolder = new File(externalPack, "assets");
                            totalFiles += this.countFilesInDirectory(externalPackAssetsFolder);
                        } else if (externalPack.isFile() && externalPack.getName().endsWith(".zip")) {
                            totalFiles += this.countFilesInZip(externalPack);
                        }
                    }
                }
            }

            BukkitProgressBar progress = this.createProgressBar(optionalPlayer, totalFiles, "Converting Nexo resource pack", "files", ConverterOption.PACKS);

            progress.start();

            int threadCount = Math.max(1, this.getSettings().threadCount());
            boolean useMultiThread = threadCount > 1;

            if (useMultiThread) {
                executor = Executors.newFixedThreadPool(threadCount);
            }
            CountDownLatch latch = new CountDownLatch(1);
            AtomicReference<Exception> errorRef = new AtomicReference<>();
            // Zips extracted for copying; queued copies read from them, so they go only once those copies are done.
            List<File> extractedZips = new ArrayList<>();

            try {
                File outputAssetsFolder = new File(outputPackFile, "assets");

                this.copyAssetsFolder(new File(inputPackFile, "assets"), outputAssetsFolder, "main", progress, executor, latch, errorRef, useMultiThread);

                if (nexoExternalPacksFolder.exists() && nexoExternalPacksFolder.isDirectory()) {
                    File[] externalPacks = nexoExternalPacksFolder.listFiles();
                    if (externalPacks != null) {
                        for (File externalPack : externalPacks) {
                            if (externalPack.isDirectory()) {
                                File externalPackAssetsFolder = new File(externalPack, "assets");
                                this.copyAssetsFolder(externalPackAssetsFolder, outputAssetsFolder, externalPack.getName(), progress, executor, latch, errorRef, useMultiThread);
                            } else if (externalPack.isFile() && externalPack.getName().endsWith(".zip")) {
                                this.extractAndCopyZipAssets(externalPack, outputAssetsFolder, externalPack.getName().replace(".zip", ""), progress, executor, latch, errorRef, useMultiThread, extractedZips);
                            }
                        }
                    }
                }

                if (useMultiThread) {
                    latch.countDown();
                    executor.shutdown();
                    if (!executor.awaitTermination(1, TimeUnit.HOURS)) {
                        this.logDebug(Message.ERROR__FILE_OPERATIONS__TIMEOUT, Logger.LogType.ERROR, Placeholder.empty());
                        this.logDebug(Message.ERROR__FILE_OPERATIONS__FORCE_SHUTDOWN, Logger.LogType.ERROR, Placeholder.empty());
                    }
                }

                if (errorRef.get() != null) {
                    throw errorRef.get();
                }

            } finally {
                progress.stop();
                if (executor != null && !executor.isShutdown()) {
                    executor.shutdownNow();
                }
                for (File extracted : extractedZips) {
                    FileUtils.deleteDirectory(extracted);
                }
            }

            if (!this.settings.dryRunEnabled()) {
                new JsonFileValidator(this.plugin, outputPackFile, optionalPlayer).validateAllJsonFiles();
            }

        } catch (Exception e) {
            Logger.error(Message.ERROR__PACK_CONVERSION__EXCEPTION, e, Placeholder.of("plugin", this.converterName));
        } finally {
            if (executor != null && !executor.isShutdown()) {
                executor.shutdownNow();
            }
        }
    }

    private void extractAndCopyZipAssets(File zipFile, File outputAssetsFolder, String packName,
                                         BukkitProgressBar progress, ExecutorService executor,
                                         CountDownLatch latch, AtomicReference<Exception> errorRef,
                                         boolean useMultiThread, List<File> extractedZips) {
        File tempDir = new File(this.plugin.getDataFolder(), "temp/zip_extract_" + System.nanoTime());

        if (!this.settings.dryRunEnabled() && !tempDir.exists() && !tempDir.mkdirs()) {
            this.logDebug(Message.ERROR__MKDIR_FAILURE, Logger.LogType.ERROR, Placeholder.of("directory", tempDir.getName(), "path", tempDir.getAbsolutePath()));
            return;
        }

        // With several threads, the copies below are only queued: they run once every pack has been queued, and read
        // from tempDir when they do. Extraction therefore has to finish first, and tempDir has to outlive the copies -
        // deleting it here left every queued copy failing with NoSuchFileException, and the zip's assets missing.
        boolean deleteHere = true;
        try {
            this.extractZip(zipFile.toPath(), tempDir.toPath(), progress, executor, latch, errorRef, false);

            File extractedAssetsFolder = new File(tempDir, "assets");
            if (extractedAssetsFolder.exists() && extractedAssetsFolder.isDirectory()) {
                this.copyAssetsFolder(extractedAssetsFolder, outputAssetsFolder, packName, progress, executor, latch, errorRef, useMultiThread);
                if (useMultiThread) {
                    extractedZips.add(tempDir);
                    deleteHere = false;
                }
            } else if (!this.settings.dryRunEnabled()) {
                this.logDebug(Message.WARNING__NO_ASSETS_FOLDER, Logger.LogType.INFO, Placeholder.of("zip", zipFile.getName()));
            }
        } catch (IOException e) {
            Logger.error(Message.ERROR__CONVERTER__NEXO__PACK__ZIP_EXTRACT_FAILURE, e, Placeholder.of("file", zipFile.getName()));
            errorRef.compareAndSet(null, e);
        } finally {
            if (deleteHere && !this.settings.dryRunEnabled() && tempDir.exists()) {
                FileUtils.deleteDirectory(tempDir);
            }
        }
    }

    private void extractZip(Path zipPath, Path targetDir, BukkitProgressBar progress,
                            ExecutorService executor, CountDownLatch latch,
                            AtomicReference<Exception> errorRef, boolean useMultiThread) throws IOException {
        if (this.settings.dryRunEnabled()) {
            try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(Files.newInputStream(zipPath)))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    // Counted as countFilesInZip does: an entry that would be skipped is not counted.
                    if (!entry.isDirectory() && isSafeZipEntryName(entry.getName())) {
                        progress.increment();
                    }
                    zis.closeEntry();
                }
            }
            return;
        }

        Files.createDirectories(targetDir);
        File canonicalTargetDir = targetDir.toFile().getCanonicalFile();

        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(Files.newInputStream(zipPath)))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                // One unsafe entry is skipped, not the whole pack: the rest of it is still extracted.
                String entryName;
                File canonicalDestination;
                try {
                    entryName = validateZipEntryName(entry.getName());
                    canonicalDestination = new File(canonicalTargetDir, entryName).getCanonicalFile();
                    if (!canonicalDestination.toPath().startsWith(canonicalTargetDir.toPath())) {
                        if (!entry.isDirectory()) progress.increment(); // counted by countFilesInZip
                        throw new IOException("Entry outside target: " + entry.getName());
                    }
                } catch (IOException e) {
                    this.logDebug(Message.ERROR__EXTRACT_FILE_FROM_ZIP, Logger.LogType.WARNING, Placeholder.builder()
                            .register("file", String.valueOf(entry.getName()))
                            .register("zip", zipPath.getFileName().toString())
                            .register("message", e.getMessage())
                            .build());
                    zis.closeEntry();
                    continue;
                }

                if (entry.isDirectory()) {
                    Files.createDirectories(canonicalDestination.toPath());
                    zis.closeEntry();
                    continue;
                }

                Files.createDirectories(canonicalDestination.getParentFile().toPath());

                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] tempBuffer = new byte[8192];
                int len;
                while ((len = zis.read(tempBuffer)) > 0) {
                    buffer.write(tempBuffer, 0, len);
                }
                byte[] fileContent = buffer.toByteArray();

                Path finalPath = canonicalDestination.toPath();
                if (useMultiThread) {
                    executor.submit(() -> {
                        try {
                            latch.await();
                            try (OutputStream out = Files.newOutputStream(finalPath,
                                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                                out.write(fileContent);
                            }
                            progress.increment();
                        } catch (Exception e) {
                            Placeholder.Builder placeholderBuilder = Placeholder.builder();
                            placeholderBuilder.register("file", entryName)
                                    .register("zip", zipPath.getFileName().toString())
                                    .register("message", e.getMessage());
                            this.logDebug(Message.ERROR__EXTRACT_FILE_FROM_ZIP, Logger.LogType.ERROR, placeholderBuilder.build());
                            errorRef.compareAndSet(null, e);
                        }
                    });
                } else {
                    try (OutputStream out = Files.newOutputStream(finalPath,
                            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING)) {
                        out.write(fileContent);
                    }
                    progress.increment();
                }

                zis.closeEntry();
            }
        }
    }


    private static boolean hasParentSegment(String path) {
        for (String segment : path.split("/")) {
            if (segment.equals("..")) return true;
        }
        return false;
    }

    /** Whether a zip entry name stays inside the folder it is extracted to; see {@link #validateZipEntryName}. */
    public static boolean isSafeZipEntryName(@Nullable String entryName) {
        try {
            validateZipEntryName(entryName);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static String validateZipEntryName(@Nullable String entryName) throws IOException {
        // Reject null or empty names
        if (entryName == null || entryName.isEmpty()) {
            throw new IOException("Invalid zip entry: empty name");
        }

        // Decode URL encoding to catch obfuscated attacks like "..%2F..%2Fetc%2Fpasswd"
        String decoded;
        try {
            decoded = URLDecoder.decode(entryName, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            decoded = entryName; // Keep original if decoding fails
        }

        // Block UNC paths: \\server\share\file
        if (entryName.startsWith("\\\\") || decoded.startsWith("\\\\")) {
            throw new IOException("Invalid zip entry: UNC path detected - " + entryName);
        }

        // Block network paths: //server/share/file
        if (entryName.startsWith("//") || decoded.startsWith("//")) {
            throw new IOException("Invalid zip entry: network path detected - " + entryName);
        }

        // Block absolute paths: /etc/passwd or \Windows\System32
        if (entryName.startsWith("/") || entryName.startsWith("\\") ||
                decoded.startsWith("/") || decoded.startsWith("\\")) {
            throw new IOException("Invalid zip entry: absolute path - " + entryName);
        }

        // Block Windows drive letters: C:\file or D:/document
        if ((entryName.length() >= 2 && entryName.charAt(1) == ':') ||
                (decoded.length() >= 2 && decoded.charAt(1) == ':')) {
            throw new IOException("Invalid zip entry: drive letter - " + entryName);
        }

        // Normalize path separators for consistent checking
        String normalized = entryName.replace("\\", "/");
        String decodedNormalized = decoded.replace("\\", "/");

        // Block parent directory references: ../../../etc/passwd. Only a whole ".." segment climbs: a name that merely
        // starts with dots (..hidden.png) stays inside the target.
        if (hasParentSegment(normalized) || hasParentSegment(decodedNormalized)) {
            throw new IOException("Invalid zip entry: parent reference - " + entryName);
        }

        return entryName;
    }
}