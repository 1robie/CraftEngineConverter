package fr.robie.craftengineconverter.converter.itemsadder;

import fr.robie.craftengineconverter.api.utils.VersionProfile;
import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.craftengineconverter.api.configuration.Keys;
import fr.robie.craftengineconverter.api.configuration.conditions.SurvivesExplosionCondition;
import fr.robie.craftengineconverter.api.configuration.item.LoreConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.behavior.block.BlockConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.behavior.block.BlockSettings;
import fr.robie.craftengineconverter.api.configuration.item.behavior.block.behaviors.OnLiquidBlockBehavior;
import fr.robie.craftengineconverter.api.configuration.item.behavior.block.states.SingleStateBlock;
import fr.robie.craftengineconverter.api.configuration.item.behavior.block.states.defaults.DirectionalBlockState;
import fr.robie.craftengineconverter.api.configuration.item.behavior.block.states.defaults.HorizontalFacingBlockState;
import fr.robie.craftengineconverter.api.configuration.item.behavior.block.states.defaults.PillarBlockState;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.FurnitureConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.FurnitureSettings;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.FurniturePlacement;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.FurnitureRotation;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.ItemElement;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.Placement;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.element.ItemDisplayElement;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.hitbox.BaseHitbox;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.hitbox.InteractionHitbox;
import fr.robie.craftengineconverter.api.configuration.item.models.ModelConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.behavior.furniture.hitbox.ShulkerHitbox;
import fr.robie.craftengineconverter.api.configuration.item.components.*;
import fr.robie.craftengineconverter.api.configuration.item.data.*;
import fr.robie.craftengineconverter.api.configuration.item.loottables.LootPool;
import fr.robie.craftengineconverter.api.configuration.item.loottables.LootTable;
import fr.robie.craftengineconverter.api.configuration.item.loottables.entries.FurnitureItemEntry;
import fr.robie.craftengineconverter.api.configuration.item.loottables.entries.ItemEntry;
import fr.robie.craftengineconverter.api.configuration.item.models.condition.ConditionModelConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.model.GenerationConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.model.SimpleModelConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.range_dispatch.ChargeType;
import fr.robie.craftengineconverter.api.configuration.item.models.range_dispatch.UseDurationRangeDispatchConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.select.ChargeTypeSelectConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.models.select.DisplayContent;
import fr.robie.craftengineconverter.api.configuration.item.models.select.DisplayContentSelectConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.settings.DropDisplayConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.settings.EquippableConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.settings.FuelTimeSettingConfiguration;
import fr.robie.craftengineconverter.api.configuration.item.settings.GlowDropColorConfiguration;
import fr.robie.craftengineconverter.api.enums.ComponentFlag;
import fr.robie.craftengineconverter.api.enums.item.component.ConsumableAnimation;
import fr.robie.craftengineconverter.api.enums.CraftEngineBlockState;
import fr.robie.craftengineconverter.api.enums.ItemDisplayType;
import fr.robie.craftengineconverter.api.enums.Plugins;
import fr.robie.craftengineconverter.api.format.Message;
import fr.robie.craftengineconverter.api.utils.FloatsUtils;
import fr.robie.craftengineconverter.common.enums.BukkitFlagToComponentFlag;
import fr.robie.craftengineconverter.common.utils.enums.BlockParent;
import fr.robie.craftengineconverter.common.utils.enums.ia.IADirectionalMode;
import fr.robie.craftengineconverter.common.utils.enums.ia.IAEntityTypes;
import fr.robie.craftengineconverter.common.utils.enums.ia.IAModelsKeys;
import fr.robie.craftengineconverter.common.utils.enums.ia.IAPlacedModelTypes;
import fr.robie.craftengineconverter.converter.Converter;
import fr.robie.craftengineconverter.converter.ItemConverter;
import fr.robie.messageflow.formatter.Placeholder;
import fr.robie.messageflow.logger.Logger;
import fr.robie.yamllibrary.ConfigurationSection;
import net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier;
import net.momirealms.craftengine.core.entity.EquipmentSlot;
import net.momirealms.craftengine.core.entity.furniture.AlignmentRule;
import net.momirealms.craftengine.core.entity.display.Billboard;
import org.bukkit.DyeColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.potion.PotionType;
import org.bukkit.block.BlockFace;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.bukkit.inventory.ItemFlag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public class IAItemsConverter extends ItemConverter {
    private final ConfigurationSection iaItemSection;
    private final String namespace;
    private final String rawItemId;

    public IAItemsConverter(@NotNull String itemId, Converter converter, YamlConfiguration fileConfig, ConfigurationSection iaItemSection, String namespace, String rawItemId) {
        super(itemId, converter, fileConfig);
        this.iaItemSection = iaItemSection;
        this.namespace = namespace;
        this.rawItemId = rawItemId;
    }

    @Override
    public void convertMaterial() {
        // ItemsAdder reads resource.material, then a top-level material: graphics and item_model items have no
        // resource section, and ItemsAdder's own migration to graphics writes the top-level key.
        String material = this.iaItemSection.getString("resource.material", this.iaItemSection.getString("material"));
        if (!this.isValidString(material)) {
            return;
        }
        String bareMaterial = material.regionMatches(true, 0, "minecraft:", 0, "minecraft:".length())
                ? material.substring("minecraft:".length())
                : material;
        try {
            this.craftEngineItemsConfiguration.setMaterial(Material.valueOf(VersionProfile.target().vanillaId(bareMaterial).toUpperCase(Locale.ROOT)));
        } catch (Exception ignored) {
        }
    }

    @Override
    public void convertItemName() {
        String itemName = this.iaItemSection.getString("name", this.iaItemSection.getString("display_name"));
        if (this.isValidString(itemName)) {
            if (itemName.startsWith("display-name-")) {
                itemName = "<l10n:" + itemName + ">";
            }
            this.craftEngineItemsConfiguration.addItemConfiguration(new ItemNameConfiguration(itemName, Configuration.get(Keys.DISABLE_DEFAULT_ITALIC)));
        }
    }

    @Override
    public void convertLore() {
        List<String> lore = this.iaItemSection.getStringList("lore");
        if (!lore.isEmpty()) {
            for (int i = 0; i < lore.size(); i++) {
                String line = lore.get(i);
                if (line.startsWith("lore-")) {
                    lore.set(i, "<l10n:" + line + ">");
                }
            }
            this.craftEngineItemsConfiguration.addItemConfiguration(new LoreConfiguration(lore, Configuration.get(Keys.DISABLE_DEFAULT_ITALIC)));
        }
    }

    @Override
    public void convertDyedColor() {
        // Leather horse armour carries its tint under its own property rather than under graphics.
        Object color = this.iaItemSection.get("graphics.color");
        if (this.isNull(color)) {
            color = this.iaItemSection.get("specific_properties.leather_horse_armor.color");
        }
        if (this.isNotNull(color)) {
            try {
                this.craftEngineItemsConfiguration.addItemConfiguration(DyedColorConfiguration.parse(color));
            } catch (Exception e) {
                Logger.debug("[IAItemsConverter] Invalid colour '" + color + "' for item " + this.itemId);
            }
        }
    }

    @Override
    public void convertPotionEffects() {
        ConfigurationSection potionSection = this.iaItemSection.getConfigurationSection("specific_properties.potion");
        if (this.isNull(potionSection)) {
            return;
        }

        PotionContentsConfiguration potionContents = new PotionContentsConfiguration();

        String type = potionSection.getString("type");
        if (this.isValidString(type)) {
            potionContents.setPotion(this.potionTypeKey(type));
        }

        String color = potionSection.getString("color");
        if (this.isValidString(color)) {
            try {
                potionContents.setCustomColor(DyedColorConfiguration.parseRgb(color));
            } catch (Exception e) {
                Logger.debug("[IAItemsConverter] Invalid potion colour '" + color + "' for item " + this.itemId);
            }
        }

        // ItemsAdder keys the effects by an arbitrary label rather than listing them.
        ConfigurationSection effectsSection = potionSection.getConfigurationSection("effects");
        if (this.isNotNull(effectsSection)) {
            for (String label : effectsSection.getKeys(false)) {
                ConfigurationSection effectSection = effectsSection.getConfigurationSection(label);
                if (this.isNull(effectSection)) {
                    continue;
                }
                String effectType = effectSection.getString("type");
                if (!this.isValidString(effectType)) {
                    continue;
                }

                potionContents.addEffect(new PotionContentsConfiguration.CustomEffect(
                        this.namespaced(effectType.toLowerCase(Locale.ROOT)),
                        effectSection.getInt("duration", 0),
                        effectSection.getInt("amplifier", 0),
                        effectSection.getBoolean("ambient", false),
                        effectSection.getBoolean("particles", true),
                        effectSection.getBoolean("icon", true)
                ));
            }
        }

        if (potionContents.hasContents()) {
            this.craftEngineItemsConfiguration.addItemConfiguration(potionContents);
        }
    }

    /**
     * Bukkit's PotionType names do not all match the vanilla registry - SPEED is {@code minecraft:swiftness} - so the
     * enum's own key is authoritative, with the raw name as a fallback if it is not a PotionType at all.
     */
    private String potionTypeKey(String type) {
        try {
            return PotionType.valueOf(type.toUpperCase(Locale.ROOT)).getKey().toString();
        } catch (Exception e) {
            return this.namespaced(type.toLowerCase(Locale.ROOT), "minecraft");
        }
    }

    @Override
    public void convertWrittenBookContent() {
        ConfigurationSection bookSection = this.iaItemSection.getConfigurationSection("specific_properties.book");
        if (this.isNull(bookSection)) {
            return;
        }

        // ItemsAdder titles the book with the item's display name.
        String title = this.iaItemSection.getString("name", this.iaItemSection.getString("display_name"));
        String author = bookSection.getString("author");
        int generation = this.bookGeneration(bookSection.getString("generation", "TATTERED"));

        this.craftEngineItemsConfiguration.addItemConfiguration(
                new WrittenBookContentConfiguration(title, author, generation, bookSection.getStringList("pages")));
    }

    private int bookGeneration(String generation) {
        return switch (generation.toUpperCase(Locale.ROOT)) {
            case "ORIGINAL" -> WrittenBookContentConfiguration.GENERATION_ORIGINAL;
            case "COPY_OF_ORIGINAL" -> WrittenBookContentConfiguration.GENERATION_COPY_OF_ORIGINAL;
            case "COPY_OF_COPY" -> WrittenBookContentConfiguration.GENERATION_COPY_OF_COPY;
            default -> WrittenBookContentConfiguration.GENERATION_TATTERED;
        };
    }

    @Override
    public void convertUnbreakable() {
        ConfigurationSection durabilitySection = this.iaItemSection.getConfigurationSection("durability");
        if (this.isNotNull(durabilitySection)) {
            boolean unbreakable = durabilitySection.getBoolean("unbreakable", false);
            if (unbreakable) {
                this.craftEngineItemsConfiguration.addItemConfiguration(new UnbreakableConfiguration(true));
            }
        }
    }

    @Override
    public void convertItemFlags() {
        List<String> itemFlags = this.iaItemSection.getStringList("item_flags");
        if (!itemFlags.isEmpty()) {
            List<ComponentFlag> convertedFlags = new ArrayList<>();
            for (String flag : itemFlags) {
                try {
                    ItemFlag bukkitFlag = ItemFlag.valueOf(flag.toUpperCase(Locale.ROOT));
                    ComponentFlag componentFlag = BukkitFlagToComponentFlag.fromBukkitItemFlag(bukkitFlag);
                    if (componentFlag != null) {
                        convertedFlags.add(componentFlag);
                    }
                } catch (Exception ignored) {
                }
            }
            this.craftEngineItemsConfiguration.addItemConfiguration(new HideTooltipConfiguration(convertedFlags));
        }
    }

    @Override
    public void convertAttributeModifiers() {
        ConfigurationSection attributesSection = this.iaItemSection.getConfigurationSection("attribute_modifiers");
        if (this.isNotNull(attributesSection)) {
            List<fr.robie.craftengineconverter.api.configuration.item.data.AttributeModifier> attributeModifiers = new ArrayList<>();

            for (String equipmentSlot : attributesSection.getKeys(false)) {
                ConfigurationSection slotSection = attributesSection.getConfigurationSection(equipmentSlot);
                if (this.isNull(slotSection)) {
                    continue;
                }

                net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot slot;
                try {
                    slot = net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot.valueOf(equipmentSlot.toUpperCase(Locale.ROOT));
                } catch (Exception e) {
                    Logger.debug("[IAItemsConverter] Invalid equipment slot " + equipmentSlot + " for attribute modifiers for item " + this.itemId);
                    continue;
                }

                for (String attributeKey : slotSection.getKeys(false)) {
                    fr.robie.craftengineconverter.api.configuration.item.data.AttributeModifier modifier = this.iaAttributeModifier(slotSection, attributeKey, slot);
                    if (modifier != null) {
                        attributeModifiers.add(modifier);
                    }
                }
            }

            if (!attributeModifiers.isEmpty()) {
                this.craftEngineItemsConfiguration.addItemConfiguration(new AttributeModifiersConfiguration(attributeModifiers));
            }
        }
    }

    /**
     * One ItemsAdder attribute entry: {@code <attribute>: <value>}, or a section with {@code value} and
     * {@code operation}. Null when the attribute is unknown.
     */
    @Nullable
    private fr.robie.craftengineconverter.api.configuration.item.data.AttributeModifier iaAttributeModifier(
            ConfigurationSection slotSection, String attributeKey,
            net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot slot) {
        Attribute attribute = this.getAttributeByKey(attributeKey);
        if (attribute == null) {
            return null;
        }
        double value;
        String operationName;
        ConfigurationSection attributeSection = slotSection.getConfigurationSection(attributeKey);
        if (attributeSection != null) {
            value = attributeSection.getDouble("value", 0.0);
            operationName = attributeSection.getString("operation", "add");
        } else {
            value = slotSection.getDouble(attributeKey);
            operationName = "add";
        }
        VanillaAttributeModifier.Operation operation = iaAttributeOperation(operationName);
        if (operation == VanillaAttributeModifier.Operation.ADD_VALUE && isIaToolOrWeapon(this.craftEngineItemsConfiguration.getMaterial())) {
            // On tools and weapons ItemsAdder's values are the totals the tooltip shows, so it takes off the player's
            // base: 1 attack damage and 4 attack speed. Copied as they were, every weapon hit 1 harder and swung
            // 4 faster than configured.
            String key = attribute.getKey().getKey();
            if (key.endsWith("attack_damage")) {
                value -= 1.0;
            } else if (key.endsWith("attack_speed")) {
                value -= 4.0;
            }
        }
        // The registry key (minecraft:armor), not the deprecated enum-style name, which differs between versions.
        return new fr.robie.craftengineconverter.api.configuration.item.data.AttributeModifier(
                attribute.getKey().asString(), slot, null, value, operation, null);
    }

    /** The materials ItemsAdder treats as tools or weapons: the five tool kinds of every tier, and the mace. */
    static boolean isIaToolOrWeapon(@Nullable Material material) {
        if (material == null) {
            return false;
        }
        String name = material.name();
        return name.equals("MACE") || name.endsWith("_SWORD") || name.endsWith("_PICKAXE") || name.endsWith("_AXE")
                || name.endsWith("_SHOVEL") || name.endsWith("_HOE");
    }

    /**
     * ItemsAdder's operation names: add (the default), multiply_base and multiply. Like ItemsAdder, anything else adds.
     * The vanilla names are accepted too.
     */
    static VanillaAttributeModifier.Operation iaAttributeOperation(@Nullable String operationName) {
        String name = operationName == null ? "" : operationName.toLowerCase(Locale.ROOT);
        return switch (name) {
            case "multiply_base", "add_multiplied_base" -> VanillaAttributeModifier.Operation.ADD_MULTIPLIED_BASE;
            case "multiply", "add_multiplied_total" -> VanillaAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
            default -> VanillaAttributeModifier.Operation.ADD_VALUE;
        };
    }

    public Attribute getAttributeByKey(String key) {
        try {
            return Registry.ATTRIBUTE.getOrThrow(NamespacedKey.fromString(key));
        } catch (Exception ignored) {
        }

        try {
            String fallbackKey = "minecraft:" + key.replaceAll("([A-Z])", "_$1").toLowerCase(Locale.ROOT);
            return Registry.ATTRIBUTE.getOrThrow(NamespacedKey.fromString(fallbackKey));
        } catch (Exception ignored) {
        }

        Logger.debug("[IAItemsConverter] Invalid attribute key: " + key + " for item " + this.itemId);
        return null;
    }

    @Override
    public void convertEnchantments() {
        ConfigurationSection enchantsSection = this.iaItemSection.getConfigurationSection("enchants");
        if (this.isNotNull(enchantsSection)) {
            fr.robie.craftengineconverter.api.configuration.item.data.EnchantmentConfiguration enchantmentConfiguration = new fr.robie.craftengineconverter.api.configuration.item.data.EnchantmentConfiguration();
            for (String enchantmentKey : enchantsSection.getKeys(false)) {
                int enchantLevel = enchantsSection.getInt(enchantmentKey, 1);
                enchantmentConfiguration.addEnchantment(enchantmentKey, enchantLevel);
            }
            if (enchantmentConfiguration.hasEnchantments()) {
                this.craftEngineItemsConfiguration.addItemConfiguration(enchantmentConfiguration);
            }
        }
        List<String> enchantments = this.iaItemSection.getStringList("enchants");
        if (!enchantments.isEmpty()) {
            fr.robie.craftengineconverter.api.configuration.item.data.EnchantmentConfiguration enchantmentConfiguration = new fr.robie.craftengineconverter.api.configuration.item.data.EnchantmentConfiguration();
            for (String enchantmentEntry : enchantments) {
                String enchantName;
                int enchantLevel = 1;
                int lastIndexOf = enchantmentEntry.lastIndexOf(':');
                if (lastIndexOf != -1) {
                    enchantName = enchantmentEntry.substring(0, lastIndexOf);
                    try {
                        enchantLevel = Integer.parseInt(enchantmentEntry.substring(lastIndexOf + 1));
                    } catch (NumberFormatException ignored) {
                    }
                } else {
                    enchantName = enchantmentEntry;
                }
                enchantmentConfiguration.addEnchantment(enchantName, enchantLevel);
            }
            if (enchantmentConfiguration.hasEnchantments()) {
                this.craftEngineItemsConfiguration.addItemConfiguration(enchantmentConfiguration);
            }
        }
    }

    @Override
    public void convertCustomModelData() {
        ConfigurationSection resourceSection = this.iaItemSection.getConfigurationSection("resource");
        if (this.isNotNull(resourceSection)) {
            int customModelData = resourceSection.getInt("custom_model_data", resourceSection.getInt("model_id", 0));
            if (customModelData != 0) {
                this.craftEngineItemsConfiguration.addItemConfiguration(new fr.robie.craftengineconverter.api.configuration.item.data.CustomModelDataConfiguration(customModelData));
            }
        }
    }

    @Override
    public void convertItemModel() {
        String itemModel = this.iaItemSection.getString("item_model");
        if (this.isValidString(itemModel)) {
            this.craftEngineItemsConfiguration.addItemConfiguration(new ItemModelConfiguration(itemModel));
        }
    }

    @Override
    public void convertMaxStackSize() {
        int maxStackSize = this.iaItemSection.getInt("max_stack_size", -1);
        if (maxStackSize > 0 && maxStackSize <= 99) {
            this.craftEngineItemsConfiguration.addItemConfiguration(new MaxStackSizeConfiguration(maxStackSize));
        }
    }

    @Override
    public void convertEnchantmentGlintOverride() {
        // ItemsAdder reads glint, then enchantment_glint_override; false matters too, it hides the glint of an
        // enchanted item.
        Object glint = this.iaItemSection.get("glint", this.iaItemSection.get("enchantment_glint_override"));
        if (glint instanceof Boolean glintValue) {
            this.craftEngineItemsConfiguration.addItemConfiguration(new EnchantmentGlintOverrideConfiguration(glintValue));
        }
    }

    @Override
    public void convertFireResistance() {
        // Not supported ?
    }

    @Override
    public void convertMaxDamage() {
        ConfigurationSection durability = this.iaItemSection.getConfigurationSection("durability");
        if (this.isNotNull(durability)) {
            // max_durability is the documented key; some of ItemsAdder's own examples use max_custom_durability.
            int maxDamage = durability.getInt("max_durability", durability.getInt("max_custom_durability", -1));
            if (maxDamage > 0) {
                this.craftEngineItemsConfiguration.addItemConfiguration(new fr.robie.craftengineconverter.api.configuration.item.data.MaxDamageConfiguration(maxDamage));
            }
        }
    }

    @Override
    public void convertGlowDropColor() {
        ConfigurationSection dropSection = this.iaItemSection.getConfigurationSection("drop");
        if (this.isNotNull(dropSection)) {
            ConfigurationSection glowSection = dropSection.getConfigurationSection("glow");
            if (this.isNotNull(glowSection)) {
                boolean glow = glowSection.getBoolean("enabled", false);
                if (glow) {
                    String color = glowSection.getString("color");
                    try {
                        this.craftEngineItemsConfiguration.addItemConfiguration(new GlowDropColorConfiguration(DyeColor.valueOf(color.toUpperCase(Locale.ROOT))));
                    } catch (Exception e) {
                        Placeholder.Builder builder = Placeholder.builder();
                        builder.register("converter", "IAItemsConverter")
                                .register("item", this.itemId)
                                .register("color", color)
                                .register("valid_colors", Arrays.toString(DyeColor.values()));
                        Logger.debug(Message.ERROR__CONVERTER__INVALID_GLOW_DROP_COLOR, builder.build());
                    }
                }
            }
        }
    }

    @Override
    public void convertDropShowName() {
        // ItemsAdder hides the name of a dropped item unless drop.show_name is true; CraftEngine's drop display is
        // off by default too, so only an explicit true needs writing.
        if (this.iaItemSection.getBoolean("drop.show_name", false)) {
            this.craftEngineItemsConfiguration.addItemConfiguration(new DropDisplayConfiguration(true));
        }
    }

    @Override
    public void convertHideTooltip() {
        // Not supported ?
    }

    @Override
    public void convertToolTipStyle() {
        String toolTipStyle = this.iaItemSection.getString("tooltip_style");
        if (this.isValidString(toolTipStyle)) {
            this.craftEngineItemsConfiguration.addItemConfiguration(new fr.robie.craftengineconverter.api.configuration.item.data.TooltipStyleConfiguration(toolTipStyle));
        }
    }

    @Override
    public void convertFood() {
        // ItemsAdder reads a food section first and then consumable, and the saturation from saturation or
        // saturation_modifier. Both default to 0 there, and the food component is always written: defaulting them
        // to -1 here dropped the food component of every item that left saturation out.
        ConfigurationSection consumableSection = this.iaItemSection.getConfigurationSection("food");
        if (this.isNull(consumableSection)) {
            consumableSection = this.iaItemSection.getConfigurationSection("consumable");
        }
        if (this.isNotNull(consumableSection)) {
            int nutrition = consumableSection.getInt("nutrition", 0);
            float saturation = (float) consumableSection.getDouble("saturation", consumableSection.getDouble("saturation_modifier", 0.0));
            if (nutrition >= 0 && saturation >= 0) {
                this.craftEngineItemsConfiguration.addItemConfiguration(
                        new FoodConfiguration(nutrition, saturation, consumableSection.getBoolean("can_always_eat", false)));
            }
            // ItemsAdder builds the consumable component from the same section: consume_seconds (or eat_seconds,
            // 2 by default), animation, sound and particles. None of it was converted, so custom food ate at the
            // vanilla speed, with the eating animation and sound, and a non-food material could not be eaten.
            ConsumableAnimation animation = ConsumableAnimation.EAT;
            String animationName = consumableSection.getString("animation");
            if (this.isValidString(animationName)) {
                try {
                    animation = ConsumableAnimation.valueOf(animationName.toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    this.reportUnsupported("consumable.animation." + animationName);
                }
            }
            this.craftEngineItemsConfiguration.addItemConfiguration(new ConsumableConfiguration(
                    consumableSection.getString("sound", "entity.generic.eat"),
                    consumableSection.getBoolean("particles", true),
                    consumableSection.getInt("consume_seconds", consumableSection.getInt("eat_seconds", 2)),
                    animation, List.of()));
        }
    }

    @Override
    public void convertJukeboxPlayable() {
        String song = this.iaItemSection.getString("jukebox_disc.song", this.iaItemSection.getString("behaviours.music_disc.song.name"));
        if (this.isValidString(song)) {
            this.craftEngineItemsConfiguration.addItemConfiguration(new JukeboxPlayableConfiguration(song));
        }
    }

    @Override
    public void convertEquippable() {
        this.convertEquipmentSection();
        this.convertSpecificPropertiesArmorSection();
    }

    private void convertEquipmentSection() {
        ConfigurationSection equipmentSection = this.iaItemSection.getConfigurationSection("equipment");
        if (!this.isNotNull(equipmentSection)) {
            return;
        }

        EquipmentSlot equipmentSlot = this.resolveEquipmentSlot(equipmentSection);
        // ItemsAdder's migration moves specific_properties.armor.custom_armor here, as legacy_armor_rendering_id; it
        // names an armors_rendering entry just as id names an equipments one.
        String assetId = equipmentSection.getString("id");
        if (!this.isValidString(assetId) && !this.iaItemSection.contains("specific_properties.armor.custom_armor")) {
            assetId = equipmentSection.getString("legacy_armor_rendering_id");
        }
        // ItemsAdder's equippable extras. Only the asset id and slot were read, so a custom equip sound, the entities
        // allowed to wear it, a camera overlay, and the dispensable/swappable/damage_on_hurt flags were all lost, and
        // equipment without an id (a hat with only a sound, say) got no equippable at all.
        String equipSound = equipmentSection.getString("sound", "item.armor.equip_generic");
        List<String> allowedEntities = equipmentSection.getStringList("allowed_entities").stream()
                .map(entity -> this.namespaced(entity.toLowerCase(Locale.ROOT), "minecraft"))
                .toList();
        String cameraOverlay = equipmentSection.getString("camera_overlay_id");
        if (this.isValidString(cameraOverlay)) {
            cameraOverlay = this.namespaced(cameraOverlay, this.namespace);
        }
        boolean hasExtras = equipmentSection.contains("sound") || !allowedEntities.isEmpty() || this.isValidString(cameraOverlay)
                || equipmentSection.contains("dispensable") || equipmentSection.contains("swappable")
                || equipmentSection.contains("damage_on_hurt");
        if (this.isValidString(assetId)) {
            assetId = this.namespaced(assetId, this.namespace);
            this.setAssetId(assetId);
        }
        if (this.isValidString(assetId) || (hasExtras && equipmentSlot != null)) {
            this.craftEngineItemsConfiguration.addItemConfiguration(new EquippableConfiguration(equipmentSlot, equipSound,
                    this.isValidString(assetId) ? assetId : null, allowedEntities.isEmpty() ? null : allowedEntities,
                    equipmentSection.getBoolean("dispensable", true), equipmentSection.getBoolean("swappable", true),
                    equipmentSection.getBoolean("damage_on_hurt", true), false, cameraOverlay, false,
                    "item.shears.snip", null));
        }
        if (equipmentSection.getBoolean("glider", false)) {
            this.craftEngineItemsConfiguration.addItemConfiguration(
                    new fr.robie.craftengineconverter.api.configuration.item.components.GliderConfiguration(true));
        }
        // Attributes apply with or without an equipment model.
        this.applySlotAttributeModifiers(equipmentSection, equipmentSlot);
    }

    private EquipmentSlot resolveEquipmentSlot(ConfigurationSection equipmentSection) {
        String slot = equipmentSection.getString("slot");
        if (this.isValidString(slot)) {
            EquipmentSlot configuredSlot = this.parseEquipmentSlot(slot);
            if (configuredSlot != null) {
                return configuredSlot;
            }
        }

        EquipmentSlot fromItemId = this.getEquipmentSlotFromSuffix(this.itemId);
        if (fromItemId != null) {
            return fromItemId;
        }

        return this.getEquipmentSlotFromSuffix(this.craftEngineItemsConfiguration.getMaterial().name());
    }

    private EquipmentSlot getEquipmentSlotFromSuffix(String name) {
        String upperName = name.toUpperCase(Locale.ROOT);
        if (upperName.endsWith("_HELMET") || upperName.endsWith("_SKULL") || upperName.endsWith("_HAT")) {
            return EquipmentSlot.HEAD;
        }
        if (upperName.endsWith("_CHESTPLATE") || upperName.endsWith("_ELYTRA")) {
            return EquipmentSlot.CHEST;
        }
        if (upperName.endsWith("_LEGGINGS")) {
            return EquipmentSlot.LEGS;
        }
        if (upperName.endsWith("_BOOTS")) {
            return EquipmentSlot.FEET;
        }
        return null;
    }

    private void applySlotAttributeModifiers(ConfigurationSection equipmentSection, EquipmentSlot equipmentSlot) {
        if (equipmentSlot == null) {
            return;
        }

        ConfigurationSection slotAttributeModifiers = equipmentSection.getConfigurationSection("slot_attribute_modifiers");
        if (!this.isNotNull(slotAttributeModifiers)) {
            return;
        }

        net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot attributeSlot = this.toAttributeSlot(equipmentSlot);
        if (attributeSlot == null) {
            return;
        }

        // Every key is an attribute, read like attribute_modifiers.<slot>: ItemsAdder's migration moves the whole
        // attribute_modifiers.<slot> section here, toughness and knockback resistance included. Only keys present
        // are written: armor: 0 for a section that does not set it would strip the item's vanilla armour.
        List<fr.robie.craftengineconverter.api.configuration.item.data.AttributeModifier> modifiers = new ArrayList<>();
        for (String attributeKey : slotAttributeModifiers.getKeys(false)) {
            fr.robie.craftengineconverter.api.configuration.item.data.AttributeModifier modifier = this.iaAttributeModifier(slotAttributeModifiers, attributeKey, attributeSlot);
            if (modifier != null) {
                modifiers.add(modifier);
            }
        }
        if (!modifiers.isEmpty()) {
            this.craftEngineItemsConfiguration.addItemConfiguration(new AttributeModifiersConfiguration(modifiers));
        }
    }

    private net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot toAttributeSlot(EquipmentSlot equipmentSlot) {
        return switch (equipmentSlot) {
            case HEAD -> net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot.HEAD;
            case CHEST -> net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot.CHEST;
            case LEGS -> net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot.LEGS;
            case FEET -> net.momirealms.craftengine.core.attribute.vanilla.VanillaAttributeModifier.Slot.FEET;
            default -> null;
        };
    }

    private void convertSpecificPropertiesArmorSection() {
        ConfigurationSection specificPropertiesSection = this.iaItemSection.getConfigurationSection("specific_properties");
        if (!this.isNotNull(specificPropertiesSection)) {
            return;
        }

        ConfigurationSection armorSection = specificPropertiesSection.getConfigurationSection("armor");
        if (!this.isNotNull(armorSection)) {
            return;
        }

        String color = armorSection.getString("color");
        if (this.isValidString(color)) {
            try {
                this.craftEngineItemsConfiguration.addItemConfiguration(DyedColorConfiguration.parse(color));
                Material customMaterial = this.craftEngineItemsConfiguration.getCustomMaterial();
                if (customMaterial == null) {
                    if (this.itemId.endsWith("_helmet")) {
                        this.craftEngineItemsConfiguration.setMaterial(Material.LEATHER_HELMET);
                    } else if (this.itemId.endsWith("_chestplate")) {
                        this.craftEngineItemsConfiguration.setMaterial(Material.LEATHER_CHESTPLATE);
                    } else if (this.itemId.endsWith("_leggings")) {
                        this.craftEngineItemsConfiguration.setMaterial(Material.LEATHER_LEGGINGS);
                    } else if (this.itemId.endsWith("_boots")) {
                        this.craftEngineItemsConfiguration.setMaterial(Material.LEATHER_BOOTS);
                    }
                }
            } catch (Exception e) {
                Logger.debug("[IAItemsConverter] Invalid armor color '" + color + "' for item " + this.itemId);
            }
        }

        String assetId = armorSection.getString("custom_armor");
        if (!this.isValidString(assetId)) {
            return;
        }

        assetId = this.namespaced(assetId, this.namespace);

        this.setAssetId(assetId);

        EquipmentSlot equipmentSlot = this.parseEquipmentSlot(armorSection.getString("slot"));
        this.craftEngineItemsConfiguration.addItemConfiguration(new EquippableConfiguration(assetId, equipmentSlot));
    }

    private EquipmentSlot parseEquipmentSlot(String slot) {
        if (slot == null) {
            return null;
        }
        try {
            return EquipmentSlot.valueOf(slot.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            Logger.debug("[IAItemsConverter] Invalid equipment slot '" + slot + "' for item " + this.itemId);
            return null;
        }
    }

    @Override
    public void convertItemTexture() {
        ConfigurationSection resourceSection = this.iaItemSection.getConfigurationSection("resource");

        if (this.isNotNull(resourceSection)) {
            this.handleResourceSection(resourceSection);
        } else {
            this.handleGraphicsSection();
        }
    }

    private void handleResourceSection(ConfigurationSection resourceSection) {
        boolean generate = resourceSection.getBoolean("generate", false);

        if (generate) {
            this.handleGeneratedResource(resourceSection);
        } else {
            this.handleExistingResource(resourceSection);
        }
    }

    private void handleGeneratedResource(ConfigurationSection resourceSection) {
        IADirectionalMode directionalMode = this.getDirectionalMode();

        switch (directionalMode) {
            case NONE -> this.handleNoneDirectionalMode(resourceSection);
            case ALL, LOG -> this.handleAllOrLogDirectionalMode(resourceSection);
            case FURNACE -> this.handleFurnaceDirectionalMode(resourceSection);
            case DROPPER -> this.handleDropperDirectionalMode(resourceSection);
            default ->
                    Logger.debug("[IAItemsConverter] Directional mode " + directionalMode + " is not supported for item " + this.itemId);
        }
    }

    private IADirectionalMode getDirectionalMode() {
        try {
            ConfigurationSection blockSection = this.iaBlockSection();
            String mode = blockSection == null ? "NONE" : blockSection.getString("placed_model.directional_mode", "NONE");
            return IADirectionalMode.valueOf(mode.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return IADirectionalMode.NONE;
        }
    }

    private void handleNoneDirectionalMode(ConfigurationSection resourceSection) {
        String texturePath = this.getTexturePath(resourceSection);
        if (this.isValidString(texturePath)) {
            texturePath = this.namespaced(texturePath, this.namespace);
            ConfigurationSection blockSection = this.iaBlockSection();
            if (this.isNotNull(blockSection)) {
                this.craftEngineItemsConfiguration.setModelConfiguration(new SimpleModelConfiguration(texturePath));
                this.handleBlockItem(resourceSection, blockSection);

                return;
            }
            SimpleModelConfiguration simpleModelConfiguration = new SimpleModelConfiguration(texturePath);
            GenerationConfiguration generation = new GenerationConfiguration("minecraft:item/generated");
            generation.addTexture("layer0", texturePath);
            simpleModelConfiguration.setGeneration(generation);
            this.craftEngineItemsConfiguration.setModelConfiguration(simpleModelConfiguration);
        }
    }

    private void handleAllOrLogDirectionalMode(ConfigurationSection resourceSection) {
        Map<BlockFace, String> faceTextureMap = this.buildFaceTextureMap(resourceSection, "ALL");
        if (faceTextureMap == null) {
            return;
        }

        SimpleModelConfiguration simpleModelConfiguration = this.createCubeModelTemplate(faceTextureMap);
        this.craftEngineItemsConfiguration.setModelConfiguration(simpleModelConfiguration);

        BlockConfiguration blockConfiguration = this.newConfiguredBlock();

        blockConfiguration.setStateBlock(
                new PillarBlockState(
                        Plugins.ITEMS_ADDER,
                        this.itemId,
                        CraftEngineBlockState.SOLID, simpleModelConfiguration,
                        CraftEngineBlockState.SOLID, simpleModelConfiguration,
                        CraftEngineBlockState.SOLID, simpleModelConfiguration
                )
        );

        this.craftEngineItemsConfiguration.addItemConfiguration(blockConfiguration);

    }

    private void handleDropperDirectionalMode(ConfigurationSection resourceSection) {
        Map<BlockFace, String> faceTextureMap = this.buildFaceTextureMap(resourceSection, "Dropper");
        if (faceTextureMap == null) {
            return;
        }

        SimpleModelConfiguration simpleModelConfiguration = this.createCubeModelTemplate(faceTextureMap);
        this.craftEngineItemsConfiguration.setModelConfiguration(simpleModelConfiguration);

        BlockConfiguration blockConfiguration = this.newConfiguredBlock();

        blockConfiguration.setStateBlock(new DirectionalBlockState(
                Plugins.ITEMS_ADDER,
                this.itemId,
                CraftEngineBlockState.SOLID,
                simpleModelConfiguration
        ));

        this.craftEngineItemsConfiguration.addItemConfiguration(blockConfiguration);
    }

    private void handleFurnaceDirectionalMode(ConfigurationSection resourceSection) {
        Map<BlockFace, String> faceTextureMap = this.buildFaceTextureMap(resourceSection, "Furnace");
        if (faceTextureMap == null) {
            return;
        }

        SimpleModelConfiguration simpleModelConfiguration = this.createCubeModelTemplate(faceTextureMap);
        this.craftEngineItemsConfiguration.setModelConfiguration(simpleModelConfiguration);

        BlockConfiguration blockConfiguration = this.newConfiguredBlock();

        blockConfiguration.setStateBlock(new HorizontalFacingBlockState(
                Plugins.ITEMS_ADDER,
                this.itemId,
                CraftEngineBlockState.SOLID,
                simpleModelConfiguration
        ));

        this.craftEngineItemsConfiguration.addItemConfiguration(blockConfiguration);
    }

    private Map<BlockFace, String> buildFaceTextureMap(ConfigurationSection resourceSection, String modeName) {
        List<String> faceTextures = resourceSection.getStringList("textures");

        if (faceTextures.size() != 6) {
            Logger.debug("[IAItemsConverter] Directional mode " + modeName + " requires 6 textures for item " + this.itemId);
            return null;
        }


        Map<BlockFace, String> faceTextureMap = new HashMap<>();

        for (String faceTexture : faceTextures) {
            String cleanedTexture = this.cleanPath(faceTexture);
            if (this.isNull(cleanedTexture)) {
                continue;
            }

            BlockFace face = this.determineBlockFace(cleanedTexture);
            if (face != null) {
                faceTextureMap.put(face, this.namespaced(cleanedTexture, this.namespace));
            } else {
                Logger.debug("[IAItemsConverter] Invalid texture name " + faceTexture + " for directional mode " + modeName + " for item " + this.itemId);
                return null;
            }
        }

        if (faceTextureMap.size() != 6) {
            Logger.debug("[IAItemsConverter] Directional mode " + modeName + " requires 6 valid textures for item " + this.itemId);
            return null;
        }

        return faceTextureMap;
    }

    private BlockFace determineBlockFace(String textureName) {
        if (textureName.endsWith("_down")) {
            return BlockFace.DOWN;
        }
        if (textureName.endsWith("_up")) {
            return BlockFace.UP;
        }
        if (textureName.endsWith("_north")) {
            return BlockFace.NORTH;
        }
        if (textureName.endsWith("_south")) {
            return BlockFace.SOUTH;
        }
        if (textureName.endsWith("_west")) {
            return BlockFace.WEST;
        }
        if (textureName.endsWith("_east")) {
            return BlockFace.EAST;
        }
        return null;
    }

    private SimpleModelConfiguration createCubeModelTemplate(Map<BlockFace, String> faceTextureMap) {
        GenerationConfiguration generation = new GenerationConfiguration("minecraft:block/cube");
        generation.addTexture("down", faceTextureMap.get(BlockFace.DOWN));
        generation.addTexture("up", faceTextureMap.get(BlockFace.UP));
        generation.addTexture("north", faceTextureMap.get(BlockFace.NORTH));
        generation.addTexture("south", faceTextureMap.get(BlockFace.SOUTH));
        generation.addTexture("west", faceTextureMap.get(BlockFace.WEST));
        generation.addTexture("east", faceTextureMap.get(BlockFace.EAST));

        SimpleModelConfiguration model = new SimpleModelConfiguration(faceTextureMap.get(BlockFace.NORTH));
        model.setGeneration(generation);
        return model;
    }

    private void handleExistingResource(ConfigurationSection resourceSection) {
        ConfigurationSection blockSection = this.iaBlockSection();

        if (this.isNotNull(blockSection)) {
            this.handleBlockItem(resourceSection, blockSection);
        }
        String modelPath = resourceSection.getString("model_path");
        if (!this.isValidString(modelPath)) {
            return;
        }
        modelPath = this.namespaced(modelPath, this.namespace);
        if (this.isNull(modelPath)) {
            Logger.debug("[IAItemsConverter] Missing model path for item " + this.itemId + ". Cannot convert item texture.");
            return;
        }
        Material itemMaterial = this.craftEngineItemsConfiguration.getMaterial();
        if (itemMaterial == Material.FISHING_ROD) {
            this.handleFishingRod3D(modelPath, modelPath + "_cast");
            return;
        }
        if (itemMaterial == Material.BOW) {
            this.handleBow3D(modelPath, modelPath + "_0", modelPath + "_1", modelPath + "_2");
            return;
        }
        if (itemMaterial == Material.SHIELD) {
            this.handleShield3D(modelPath, modelPath + "_blocking");
            return;
        }
        this.handleSimpleModelPath(modelPath);
    }

    /**
     * A block carrying the item's {@code specific_properties.block} settings: hardness, blast resistance, light,
     * sounds and liquid placement. Every directional mode needs these as much as a plain block does; the ALL, LOG,
     * FURNACE and DROPPER modes used to build a bare block and silently fall back to CraftEngine's defaults.
     */
    private BlockConfiguration newConfiguredBlock() {
        BlockConfiguration blockConfiguration = new BlockConfiguration(this.itemId);
        ConfigurationSection blockSection = this.iaBlockSection();
        if (this.isNotNull(blockSection)) {
            BlockSettings blockSettings = blockConfiguration.getBlockSettings();
            this.configureBlockProperties(blockSection, blockSettings);
            this.configureBlockSounds(blockSection, blockSettings);
            this.configureLiquidPlacement(blockSection, blockConfiguration);
        }
        // An ItemsAdder block drops itself unless drop_when_mined is false (its default is the opposite of
        // cancel_drop). CraftEngine drops nothing from a block without a loot table, so every converted block was
        // lost when mined.
        boolean dropWhenMined = blockSection == null
                || blockSection.getBoolean("drop_when_mined", !blockSection.getBoolean("cancel_drop", false));
        if (dropWhenMined) {
            LootTable lootTable = new LootTable();
            LootPool pool = new LootPool();
            pool.addCondition(new SurvivesExplosionCondition());
            pool.addEntry(new ItemEntry(this.itemId));
            lootTable.addPool(pool);
            blockConfiguration.setLootConfiguration(lootTable);
        }
        return blockConfiguration;
    }

    /**
     * The item's block settings. ItemsAdder reads specific_properties.block and falls back to behaviours.block, the
     * form ItemsAdder 4 configs use; reading only the first left those blocks as plain items.
     */
    @Nullable
    private ConfigurationSection iaBlockSection() {
        ConfigurationSection blockSection = this.iaItemSection.getConfigurationSection("specific_properties.block");
        return blockSection != null ? blockSection : this.iaItemSection.getConfigurationSection("behaviours.block");
    }

    /** A placeable block showing {@code model}, with the item's block settings. */
    private void addGraphicsBlock(ModelConfiguration model) {
        ConfigurationSection blockSection = this.iaBlockSection();
        if (blockSection == null) {
            return;
        }
        BlockConfiguration blockConfiguration = this.newConfiguredBlock();
        blockConfiguration.setStateBlock(new SingleStateBlock(Plugins.ITEMS_ADDER,
                this.getBlockState(this.getPlacedModelType(blockSection)), this.itemId, this.placedModel(blockSection, model)));
        this.craftEngineItemsConfiguration.addItemConfiguration(blockConfiguration);
    }

    private void handleBlockItem(ConfigurationSection resourceSection, ConfigurationSection blockSection) {
        IAPlacedModelTypes placedModelType = this.getPlacedModelType(blockSection);

        BlockConfiguration blockConfiguration = this.newConfiguredBlock();

        String modelPath = resourceSection.getString("model_path");
        if (!this.isValidString(modelPath)) {
            boolean isGenerated = resourceSection.getBoolean("generate", false);
            if (isGenerated) {
                String texturePath = this.getTexturePath(resourceSection);
                if (!this.isValidString(texturePath)) {
                    Logger.debug("[IAItemsConverter] Missing texture path for generated block item " + this.itemId + ". Cannot convert item texture.");
                    return;
                }
                texturePath = this.namespaced(texturePath, this.namespace);

                GenerationConfiguration generation = new GenerationConfiguration("minecraft:block/cube_all");
                generation.addTexture("all", texturePath);

                SimpleModelConfiguration model = new SimpleModelConfiguration(texturePath);
                model.setGeneration(generation);

                blockConfiguration.setStateBlock(new SingleStateBlock(Plugins.ITEMS_ADDER, this.getBlockState(placedModelType), this.itemId, this.placedModel(blockSection, model)));
                this.craftEngineItemsConfiguration.addItemConfiguration(blockConfiguration);
            } else {
                Logger.debug("[IAItemsConverter] Missing model path for block item " + this.itemId + ". Cannot convert item texture.");
            }
            return;
        }

        modelPath = this.namespaced(modelPath, this.namespace);

        blockConfiguration.setStateBlock(new SingleStateBlock(Plugins.ITEMS_ADDER, this.getBlockState(placedModelType), this.itemId, this.placedModel(blockSection, new SimpleModelConfiguration(modelPath))));
        this.craftEngineItemsConfiguration.addItemConfiguration(blockConfiguration);
    }

    /**
     * The block's model, turned by {@code placed_model.rotx} and {@code roty} as ItemsAdder turns it in the
     * blockstate. They were ignored, so a rotated model was placed facing its default way.
     */
    private ModelConfiguration placedModel(ConfigurationSection blockSection, ModelConfiguration model) {
        int x = blockSection.getInt("placed_model.rotx", 0);
        int y = blockSection.getInt("placed_model.roty", 0);
        if (x == 0 && y == 0) {
            return model;
        }
        return section -> {
            model.serialize(section);
            if (x != 0) {
                section.set("x", x);
            }
            if (y != 0) {
                section.set("y", y);
            }
        };
    }

    private IAPlacedModelTypes getPlacedModelType(ConfigurationSection blockSection) {
        try {
            String type = blockSection.getString("placed_model.type", "REAL");

            return IAPlacedModelTypes.valueOf(type.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return IAPlacedModelTypes.REAL;
        }
    }

    private void configureBlockProperties(ConfigurationSection iaBlockSection, BlockSettings blockSettings) {
        int lightLevel = iaBlockSection.getInt("light_level", 0);
        if (lightLevel > 0) {
            blockSettings.setLuminance(lightLevel);
        }

        // ItemsAdder's defaults: hardness 0.5, and a blast resistance of -1 (the default) means three times the hardness.
        double hardness = iaBlockSection.getDouble("hardness", 0.5);
        blockSettings.setHardness((float) hardness);

        double blastResistance = iaBlockSection.getDouble("blast_resistance", -1d);
        blockSettings.setResistance((float) (blastResistance == -1d ? hardness * 3 : blastResistance));
        if (iaBlockSection.getBoolean("no_explosion", false)) {
            // Explosions cannot break it in ItemsAdder: bedrock's resistance does the same in CraftEngine.
            blockSettings.setResistance(3_600_000f);
        }

        this.configureBreakTools(iaBlockSection, blockSettings);
    }

    /**
     * ItemsAdder's {@code break_tools_whitelist}: only matching tools break the block. An entry is a custom item id,
     * {@code HAND}, or part of a material name ({@code PICKAXE} matches every pickaxe). CraftEngine takes the matching
     * items as correct tools, and a dig speed of 0 for any other keeps them from breaking it. CraftEngine cannot
     * name an empty hand or every item but some, so {@code HAND} and the blacklist are reported instead.
     */
    private void configureBreakTools(ConfigurationSection iaBlockSection, BlockSettings blockSettings) {
        if (!iaBlockSection.getStringList("break_tools_blacklist").isEmpty()) {
            this.reportUnsupported("break_tools_blacklist");
        }
        List<String> whitelist = iaBlockSection.getStringList("break_tools_whitelist");
        if (whitelist.isEmpty()) {
            return;
        }
        Set<String> correctTools = new LinkedHashSet<>();
        boolean hand = false;
        for (String entry : whitelist) {
            if (entry.equalsIgnoreCase("HAND")) {
                hand = true;
            } else if (entry.contains(":")) {
                correctTools.add(entry.toLowerCase(Locale.ROOT));
            } else {
                String part = entry.toUpperCase(Locale.ROOT);
                for (Material material : Material.values()) {
                    if (material.isItem() && !material.isLegacy() && material.name().contains(part)) {
                        correctTools.add(material.getKey().asString());
                    }
                }
            }
        }
        if (hand) {
            this.reportUnsupported("break_tools_whitelist.HAND");
        }
        if (correctTools.isEmpty()) {
            return;
        }
        blockSettings.setRequireCorrectTools(true);
        blockSettings.setCorrectTools(new ArrayList<>(correctTools));
        if (!hand) {
            blockSettings.setIncorrectToolDigSpeed(0f);
        }
    }

    /**
     * ItemsAdder documents block sounds as {@code sound.<event>.name} (singular {@code sound}, with volume and pitch
     * beside the name), under the block section or {@code behaviours.block}. Only the older {@code sounds.<event>:
     * <id>} form was read, so blocks written the documented way kept CraftEngine's default sounds. Both are read.
     */
    private void configureBlockSounds(ConfigurationSection blockSection, BlockSettings blockSettings) {
        ConfigurationSection soundSection = blockSection.getConfigurationSection("sound");
        if (soundSection == null) {
            soundSection = blockSection.getConfigurationSection("sounds");
        }
        if (soundSection == null) {
            soundSection = this.iaItemSection.getConfigurationSection("behaviours.block.sound");
        }
        if (this.isNotNull(soundSection)) {
            blockSettings.setFallSound(this.blockSound(soundSection, "fall"));
            blockSettings.setHitSound(this.blockSound(soundSection, "hit"));
            blockSettings.setBreakSound(this.blockSound(soundSection, "break"));
            blockSettings.setStepSound(this.blockSound(soundSection, "step"));
            blockSettings.setPlaceSound(this.blockSound(soundSection, "place"));
        }
    }

    @Nullable
    private String blockSound(ConfigurationSection soundSection, String event) {
        if (soundSection.isConfigurationSection(event)) {
            return soundSection.getString(event + ".name");
        }
        return soundSection.getString(event);
    }

    private void configureLiquidPlacement(ConfigurationSection blockSection, BlockConfiguration blockConfiguration) {
        // ItemsAdder reads these under placed_model; the bare keys are kept for configs that used them.
        boolean placeableOnWater = blockSection.getBoolean("placed_model.placeable_on_water", blockSection.getBoolean("placeable_on_water", false));
        boolean placeableOnLava = blockSection.getBoolean("placed_model.placeable_on_lava", blockSection.getBoolean("placeable_on_lava", false));

        if (placeableOnWater || placeableOnLava) {
            OnLiquidBlockBehavior onLiquidBlockBehavior = new OnLiquidBlockBehavior();
            if (placeableOnWater) {
                onLiquidBlockBehavior.addLiquidType("water");
            }
            if (placeableOnLava) {
                onLiquidBlockBehavior.addLiquidType("lava");
            }
            blockConfiguration.addBehavior(onLiquidBlockBehavior);
        }
    }

    public CraftEngineBlockState getBlockState(IAPlacedModelTypes placedModelType) {
        return switch (placedModelType) {
            case REAL_TRANSPARENT -> CraftEngineBlockState.CHORUS;
            case REAL_WIRE -> CraftEngineBlockState.TRIPWIRE;
            default -> CraftEngineBlockState.SOLID;
        };
    }

    private void handleSimpleModelPath(@NotNull String namespacedModelPath) {
        this.craftEngineItemsConfiguration.setModelConfiguration(new SimpleModelConfiguration(namespacedModelPath));

    }

    private void handleGraphicsSection() {
        ConfigurationSection graphicsSection = this.iaItemSection.getConfigurationSection("graphics");
        if (this.isNull(graphicsSection)) {
            return;
        }

        if (this.handleGraphicsModel(graphicsSection)) {
            // A block whose graphics name a model places that model.
            this.addGraphicsBlock(this.craftEngineItemsConfiguration.getModelConfiguration());
            return;
        }

        boolean isBlock = this.iaBlockSection() != null;
        String texturePath = graphicsSection.getString("texture");

        if (this.isValidString(texturePath) && !isBlock) {
            this.handleSimpleTexture(texturePath);
        } else if (isBlock) {
            this.handleBlockGraphics(graphicsSection, texturePath);
        } else {
            this.handleComplexModels(graphicsSection);
        }
    }

    private boolean handleGraphicsModel(ConfigurationSection graphicsSection) {
        String modelPath = graphicsSection.getString("model");
        if (this.isValidString(modelPath)) {
            modelPath = this.namespaced(modelPath, this.namespace);
            this.craftEngineItemsConfiguration.setModelConfiguration(new SimpleModelConfiguration(modelPath));
            return true;
        }
        return false;
    }

    private void handleSimpleTexture(String texturePath) {
        texturePath = this.namespaced(texturePath, this.namespace);
        SimpleModelConfiguration modelConfiguration = new SimpleModelConfiguration(texturePath);
        GenerationConfiguration generation = new GenerationConfiguration("minecraft:item/generated");
        generation.addTexture("layer0", texturePath);
        modelConfiguration.setGeneration(generation);
        this.craftEngineItemsConfiguration.setModelConfiguration(modelConfiguration);
    }

    private void handleBlockGraphics(ConfigurationSection graphicsSection, String texturePath) {
        BlockParent parent = this.getBlockParent(graphicsSection);

        if (this.isNotNull(parent)) {
            this.handleBlockIcon(graphicsSection);

            if (parent == BlockParent.CROSS) {
                this.handleCrossBlock(graphicsSection);
            } else {
                // Any other vanilla block parent: generate it from graphics.textures, keyed as the parent names them
                // (all, side, end, top, bottom, north...). A lone texture fills all.
                String parentModel = "minecraft:block/" + parent.name().toLowerCase(Locale.ROOT);
                GenerationConfiguration generation = new GenerationConfiguration(parentModel);
                String firstTexture = null;
                ConfigurationSection texturesSection = graphicsSection.getConfigurationSection("textures");
                if (this.isNotNull(texturesSection)) {
                    for (String key : texturesSection.getKeys(false)) {
                        String texture = texturesSection.getString(key);
                        if (this.isValidString(texture)) {
                            texture = this.namespaced(texture, this.namespace);
                            generation.addTexture(key, texture);
                            firstTexture = firstTexture == null ? texture : firstTexture;
                        }
                    }
                } else if (this.isValidString(texturePath)) {
                    firstTexture = this.namespaced(texturePath, this.namespace);
                    generation.addTexture("all", firstTexture);
                }
                if (firstTexture == null) {
                    Logger.debug("[IAItemsConverter] Block " + this.itemId + " has parent " + parent + " but no textures.");
                    return;
                }
                SimpleModelConfiguration blockModel = new SimpleModelConfiguration(this.namespaced("block/" + this.itemId.split(":", 2)[1], this.namespace));
                blockModel.setGeneration(generation);
                if (this.craftEngineItemsConfiguration.getModelConfiguration() == null) {
                    this.craftEngineItemsConfiguration.setModelConfiguration(blockModel);
                }
                this.addGraphicsBlock(blockModel);
            }
        } else if (this.isValidString(texturePath)) {
            texturePath = this.namespaced(texturePath, this.namespace);
            SimpleModelConfiguration modelConfiguration = new SimpleModelConfiguration(texturePath);
            GenerationConfiguration generation = new GenerationConfiguration("minecraft:block/cube_all");
            generation.addTexture("all", texturePath);
            modelConfiguration.setGeneration(generation);
            this.craftEngineItemsConfiguration.setModelConfiguration(modelConfiguration);
            this.addGraphicsBlock(modelConfiguration);
        }
    }

    private BlockParent getBlockParent(ConfigurationSection graphicsSection) {
        try {
            String parentStr = graphicsSection.getString("parent", "");
            return BlockParent.valueOf(parentStr.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return null;
        }
    }

    private void handleBlockIcon(ConfigurationSection graphicsSection) {
        String iconPath = graphicsSection.getString("icon");
        if (this.isValidString(iconPath)) {
            iconPath = this.namespaced(iconPath, this.namespace);
            SimpleModelConfiguration modelConfiguration = new SimpleModelConfiguration(iconPath);
            GenerationConfiguration generation = new GenerationConfiguration("minecraft:item/generated");
            generation.addTexture("layer0", iconPath);
            modelConfiguration.setGeneration(generation);
            this.craftEngineItemsConfiguration.setModelConfiguration(modelConfiguration);
        }
    }

    private void handleCrossBlock(ConfigurationSection graphicsSection) {
        String crossTexture = graphicsSection.getString("textures.cross", graphicsSection.getString("texture"));
        if (!this.isValidString(crossTexture)) {
            return;
        }

        crossTexture = this.namespaced(crossTexture, this.namespace);

        if (this.craftEngineItemsConfiguration.getModelConfiguration() == null) {
            // Without graphics.icon the item had no model at all and showed as its bare material: draw the cross
            // texture flat, as a vanilla sapling's item does. Its own path, since the block model takes the texture's.
            String itemModelPath = this.namespaced("item/" + this.itemId.split(":", 2)[1], this.namespace);
            if (itemModelPath.equals(crossTexture)) {
                itemModelPath = itemModelPath + "_item";
            }
            SimpleModelConfiguration itemModel = new SimpleModelConfiguration(itemModelPath);
            GenerationConfiguration itemGeneration = new GenerationConfiguration("minecraft:item/generated");
            itemGeneration.addTexture("layer0", crossTexture);
            itemModel.setGeneration(itemGeneration);
            this.craftEngineItemsConfiguration.setModelConfiguration(itemModel);
        }

        // With the item's block settings: hardness, sounds and light applied to cross plants as to any block.
        BlockConfiguration blockConfiguration = this.newConfiguredBlock();

        GenerationConfiguration generation = new GenerationConfiguration("minecraft:block/cross");
        generation.addTexture("cross", crossTexture);

        SimpleModelConfiguration model = new SimpleModelConfiguration(crossTexture);
        model.setGeneration(generation);

        blockConfiguration.setStateBlock(new SingleStateBlock(Plugins.ITEMS_ADDER, CraftEngineBlockState.SAPLING, this.itemId, model));

        this.craftEngineItemsConfiguration.addItemConfiguration(blockConfiguration);
    }

    private void handleComplexModels(ConfigurationSection graphicsSection) {
        ConfigurationSection texturesSection = graphicsSection.getConfigurationSection("textures");
        if (this.isNotNull(texturesSection)) {
            this.handle2DModels(texturesSection);
            return;
        }

        ConfigurationSection modelsSection = graphicsSection.getConfigurationSection("models");
        if (this.isNotNull(modelsSection)) {
            this.handle3DModels(modelsSection);
        }
    }

    private void handle2DModels(ConfigurationSection texturesSection) {
        Set<String> keys = texturesSection.getKeys(false);

        if (IAModelsKeys.BOW.matches(keys)) {
            this.handleBow2D(texturesSection);
        } else if (IAModelsKeys.FISHING_ROD.matches(keys)) {
            this.handleFishingRod2D(texturesSection);
        } else if (IAModelsKeys.CROSSBOW.matches(keys)) {
            this.handleCrossbow2D(texturesSection);
        }
    }

    private void handle3DModels(ConfigurationSection modelsSection) {
        Set<String> keys = modelsSection.getKeys(false);

        if (IAModelsKeys.BOW.matches(keys)) {
            this.handleBow3D(this.namespaced(modelsSection.getString("normal"), this.namespace),
                    this.namespaced(modelsSection.getString("pulling_0"), this.namespace),
                    this.namespaced(modelsSection.getString("pulling_1"), this.namespace),
                    this.namespaced(modelsSection.getString("pulling_2"), this.namespace)
            );
        } else if (IAModelsKeys.FISHING_ROD.matches(keys)) {
            this.handleFishingRod3D(this.namespaced(modelsSection.getString("normal"), this.namespace), this.namespaced(modelsSection.getString("cast"), this.namespace));
        } else if (IAModelsKeys.CROSSBOW.matches(keys)) {
            this.handleCrossbow3D(modelsSection);
        } else if (IAModelsKeys.TRIDENT.matches(keys)) {
            this.handleTrident3D(modelsSection);
        } else if (IAModelsKeys.SHIELD.matches(keys)) {
            this.handleShield3D(this.namespaced(modelsSection.getString("normal"), this.namespace),
                    this.namespaced(modelsSection.getString("blocking"), this.namespace)
            );
        }
    }

    private void handleBow2D(ConfigurationSection texturesSection) {
        String normalTexture = this.namespaced(texturesSection.getString("normal"), this.namespace);
        String pulling0Texture = this.namespaced(texturesSection.getString("pulling_0"), this.namespace);
        String pulling1Texture = this.namespaced(texturesSection.getString("pulling_1"), this.namespace);
        String pulling2Texture = this.namespaced(texturesSection.getString("pulling_2"), this.namespace);

        UseDurationRangeDispatchConfiguration pullingDispatch = new UseDurationRangeDispatchConfiguration();
        pullingDispatch.setScale(0.05f);
        pullingDispatch.addEntry(0.65, this.buildSimpleModel("minecraft:item/bow_pulling_1", pulling1Texture));
        pullingDispatch.addEntry(0.90, this.buildSimpleModel("minecraft:item/bow_pulling_2", pulling2Texture));
        pullingDispatch.setFallback(this.buildSimpleModel("minecraft:item/bow_pulling_0", pulling0Texture));

        ConditionModelConfiguration usingItemCondition = new ConditionModelConfiguration("minecraft:using_item");
        usingItemCondition.setOnTrue(pullingDispatch);
        usingItemCondition.setOnFalse(this.buildSimpleModel("minecraft:item/bow", normalTexture));

        this.craftEngineItemsConfiguration.setModelConfiguration(usingItemCondition);
    }

    private void handleFishingRod2D(ConfigurationSection texturesSection) {
        String normalTexture = this.namespaced(texturesSection.getString("normal"), this.namespace);
        String castTexture = this.namespaced(texturesSection.getString("cast"), this.namespace);

        ConditionModelConfiguration castCondition = new ConditionModelConfiguration("minecraft:fishing_rod/cast");
        castCondition.setOnFalse(this.buildSimpleModel("minecraft:item/fishing_rod", normalTexture));
        castCondition.setOnTrue(this.buildSimpleModel("minecraft:item/fishing_rod", castTexture));

        this.craftEngineItemsConfiguration.setModelConfiguration(castCondition);
    }

    private void handleCrossbow2D(ConfigurationSection texturesSection) {
        String normalTexture = this.namespaced(texturesSection.getString("normal"), this.namespace);
        String pulling0Texture = this.namespaced(texturesSection.getString("pulling_0"), this.namespace);
        String pulling1Texture = this.namespaced(texturesSection.getString("pulling_1"), this.namespace);
        String pulling2Texture = this.namespaced(texturesSection.getString("pulling_2"), this.namespace);
        String rocketTexture = this.namespaced(texturesSection.getString("rocket"), this.namespace);
        String arrowTexture = this.namespaced(texturesSection.getString("arrow"), this.namespace);

        ChargeTypeSelectConfiguration chargeTypeSelect = new ChargeTypeSelectConfiguration();
        chargeTypeSelect.addCase(ChargeType.ARROW, this.buildSimpleModel("minecraft:item/crossbow_arrow", arrowTexture));
        chargeTypeSelect.addCase(ChargeType.ROCKET, this.buildSimpleModel("minecraft:item/crossbow_firework", rocketTexture));
        chargeTypeSelect.setFallback(this.buildSimpleModel("minecraft:item/crossbow", normalTexture));

        UseDurationRangeDispatchConfiguration pullingDispatch = new UseDurationRangeDispatchConfiguration();
        pullingDispatch.addEntry(0.58, this.buildSimpleModel("minecraft:item/crossbow_pulling_1", pulling1Texture));
        pullingDispatch.addEntry(1.0, this.buildSimpleModel("minecraft:item/crossbow_pulling_2", pulling2Texture));
        pullingDispatch.setFallback(this.buildSimpleModel("minecraft:item/crossbow_pulling_0", pulling0Texture));

        ConditionModelConfiguration usingItemCondition = new ConditionModelConfiguration("minecraft:using_item");
        usingItemCondition.setOnFalse(chargeTypeSelect);
        usingItemCondition.setOnTrue(pullingDispatch);

        this.craftEngineItemsConfiguration.setModelConfiguration(usingItemCondition);
    }

    private void handleBow3D(String defaultModelPath, String pulling0ModelPath, String pulling1ModelPath, String pulling2ModelPath) {
        UseDurationRangeDispatchConfiguration pullingDispatch = new UseDurationRangeDispatchConfiguration();
        pullingDispatch.setScale(0.05f);
        pullingDispatch.addEntry(0.65, new SimpleModelConfiguration(pulling1ModelPath));
        pullingDispatch.addEntry(0.90, new SimpleModelConfiguration(pulling2ModelPath));
        pullingDispatch.setFallback(new SimpleModelConfiguration(pulling0ModelPath));

        ConditionModelConfiguration usingItemCondition = new ConditionModelConfiguration("minecraft:using_item");
        usingItemCondition.setOnFalse(new SimpleModelConfiguration(defaultModelPath));
        usingItemCondition.setOnTrue(pullingDispatch);

        this.craftEngineItemsConfiguration.setModelConfiguration(usingItemCondition);
    }

    private void handleFishingRod3D(String defaultModelPath, String castingModelPath) {
        ConditionModelConfiguration castCondition = new ConditionModelConfiguration("minecraft:fishing_rod/cast");
        castCondition.setOnFalse(new SimpleModelConfiguration(defaultModelPath));
        castCondition.setOnTrue(new SimpleModelConfiguration(castingModelPath));

        this.craftEngineItemsConfiguration.setModelConfiguration(castCondition);
    }

    private void handleCrossbow3D(ConfigurationSection modelsSection) {
        String normalModel = this.namespaced(modelsSection.getString("normal"), this.namespace);
        String pulling0Model = this.namespaced(modelsSection.getString("pulling_0"), this.namespace);
        String pulling1Model = this.namespaced(modelsSection.getString("pulling_1"), this.namespace);
        String pulling2Model = this.namespaced(modelsSection.getString("pulling_2"), this.namespace);
        String rocketModel = this.namespaced(modelsSection.getString("rocket"), this.namespace);
        String arrowModel = this.namespaced(modelsSection.getString("arrow"), this.namespace);

        ChargeTypeSelectConfiguration chargeTypeSelect = new ChargeTypeSelectConfiguration();
        chargeTypeSelect.addCase(ChargeType.ARROW, new SimpleModelConfiguration(arrowModel));
        chargeTypeSelect.addCase(ChargeType.ROCKET, new SimpleModelConfiguration(rocketModel));
        chargeTypeSelect.setFallback(new SimpleModelConfiguration(normalModel));

        UseDurationRangeDispatchConfiguration pullingDispatch = new UseDurationRangeDispatchConfiguration();
        pullingDispatch.addEntry(0.58, new SimpleModelConfiguration(pulling1Model));
        pullingDispatch.addEntry(1.0, new SimpleModelConfiguration(pulling2Model));
        pullingDispatch.setFallback(new SimpleModelConfiguration(pulling0Model));

        ConditionModelConfiguration usingItemCondition = new ConditionModelConfiguration("minecraft:using_item");
        usingItemCondition.setOnFalse(chargeTypeSelect);
        usingItemCondition.setOnTrue(pullingDispatch);

        this.craftEngineItemsConfiguration.setModelConfiguration(usingItemCondition);
    }

    private void handleTrident3D(ConfigurationSection modelsSection) {
        String normalModel = this.namespaced(modelsSection.getString("normal"), this.namespace);
        String throwingModel = this.namespaced(modelsSection.getString("throwing"), this.namespace);

        ConditionModelConfiguration usingItemCondition = new ConditionModelConfiguration("minecraft:using_item");
        usingItemCondition.setOnTrue(new SimpleModelConfiguration(throwingModel));
        usingItemCondition.setOnFalse(new SimpleModelConfiguration(normalModel));

        DisplayContentSelectConfiguration displayContentSelect = new DisplayContentSelectConfiguration();
        displayContentSelect.addCase(new SimpleModelConfiguration(normalModel),
                DisplayContent.GUI,
                DisplayContent.GROUND,
                DisplayContent.FIXED
        );
        displayContentSelect.setFallback(usingItemCondition);

        this.craftEngineItemsConfiguration.setModelConfiguration(displayContentSelect);
    }

    private void handleShield3D(String defaultModelPath, String blockingModelPath) {
        ConditionModelConfiguration usingItemCondition = new ConditionModelConfiguration("minecraft:using_item");
        usingItemCondition.setOnTrue(new SimpleModelConfiguration(blockingModelPath));
        usingItemCondition.setOnFalse(new SimpleModelConfiguration(defaultModelPath));

        this.craftEngineItemsConfiguration.setModelConfiguration(usingItemCondition);
    }

    @Override
    public void convertOther() {
        ConfigurationSection behavioursSection = this.iaItemSection.getConfigurationSection("behaviours");
        if (this.isNotNull(behavioursSection)) {
            for (String behaviourKey : behavioursSection.getKeys(false)) {
                switch (behaviourKey) {
                    case "furniture" -> {
                        ConfigurationSection furnitureSection = behavioursSection.getConfigurationSection("furniture");
                        if (this.isNotNull(furnitureSection)) {
                            this.convertFurniture(furnitureSection, behavioursSection);
                        }
                    }
                    case "music_disc" -> {
                        // song.name is converted by convertJukeboxPlayable; anything else under it is not.
                        this.reportUnhandledKeys("behaviours.music_disc",
                                behavioursSection.getConfigurationSection("music_disc"), Set.of("song"));
                    }
                    case "furniture_sit" -> {
                        // sit_height is read by convertFurniture; anything else under it is not converted.
                        ConfigurationSection sitSection = behavioursSection.getConfigurationSection("furniture_sit");
                        this.reportUnhandledKeys("behaviours.furniture_sit", sitSection,
                                Set.of("sit_height", "sit_all_solid_blocks"));
                    }
                    case "block" -> {
                        // Converted with the item's model, as specific_properties.block is.
                    }
                    case "fuel" -> {
                        ConfigurationSection fuelSection = behavioursSection.getConfigurationSection("fuel");
                        if (this.isNotNull(fuelSection)) {
                            // ItemsAdder burns a fuel for 1600 ticks, as long as coal, when burn_ticks is not set,
                            // and caps it at 32767.
                            int burnTicks = Math.min(fuelSection.getInt("burn_ticks", 1600), 32767);
                            if (burnTicks > 0) {
                                this.craftEngineItemsConfiguration.addItemConfiguration(new FuelTimeSettingConfiguration(burnTicks));
                            }
                            // machines fuel type not supported
                        }
                    }
                    default -> this.reportUnsupported("behaviours." + behaviourKey);
                }
            }
        }
    }

    /** Every key this converter reads off the item itself; anything else is reported as left out. */
    private static final Set<String> HANDLED_ITEM_KEYS = Set.of(
            "name", "display_name", "lore", "resource", "graphics", "durability", "item_flags",
            "attribute_modifiers", "enchants", "item_model", "max_stack_size", "glint", "drop", "tooltip_style",
            "consumable", "food", "jukebox_disc", "equipment", "specific_properties", "behaviours",
            "material", "enchantment_glint_override",
            // Consumed before conversion, by IAConverter, which skips disabled items.
            "enabled");

    /** Keys under behaviours.furniture that convertFurniture reads; the rest are reported as left out. */
    private static final Set<String> HANDLED_FURNITURE_KEYS = Set.of(
            "entity", "small", "placeable_on", "display_transformation", "light_level", "hitbox", "sound", "solid",
            "opposite_direction", "fixed_rotation");

    private static final Set<String> HANDLED_SPECIFIC_PROPERTIES = Set.of(
            "armor", "block", "potion", "book", "leather_horse_armor");

    @Override
    public void reportUnsupportedConfiguration() {
        this.reportUnhandledKeys("", this.iaItemSection, HANDLED_ITEM_KEYS);
        this.reportUnhandledKeys("specific_properties",
                this.iaItemSection.getConfigurationSection("specific_properties"), HANDLED_SPECIFIC_PROPERTIES);
    }

    private void convertFurniture(ConfigurationSection furnitureSection, ConfigurationSection behavioursSection) {
        // ItemsAdder's default furniture entity is an armor stand.
        IAEntityTypes entityType = IAEntityTypes.ARMOR_STAND;
        boolean glowFrame = "GLOW_ITEM_FRAME".equalsIgnoreCase(furnitureSection.getString("entity", ""));
        try {
            String entity = furnitureSection.getString("entity", "ARMOR_STAND").toUpperCase(Locale.ROOT);
            // A glow item frame renders like an item frame.
            entityType = IAEntityTypes.valueOf(entity.equals("GLOW_ITEM_FRAME") ? "ITEM_FRAME" : entity);
        } catch (Exception ignored) {
        }

        boolean small = furnitureSection.getBoolean("small", false);

        Set<FurniturePlacement> placements = new HashSet<>();
        ConfigurationSection placeableSection = furnitureSection.getConfigurationSection("placeable_on");
        if (this.isNotNull(placeableSection)) {
            if (placeableSection.getBoolean("floor", true)) {
                placements.add(FurniturePlacement.GROUND);
            }
            if (placeableSection.getBoolean("ceiling", true)) {
                placements.add(FurniturePlacement.CEILING);
            }
            // ItemsAdder's key is "walls"; "wall" is kept as a fallback for hand-written configs.
            if (placeableSection.getBoolean("walls", placeableSection.getBoolean("wall", true))) {
                placements.add(FurniturePlacement.WALL);
            }
        } else {
            placements.addAll(List.of(FurniturePlacement.values()));
        }

        if (placements.isEmpty()) {
            return;
        }

        FurnitureConfiguration furnitureConfiguration = new FurnitureConfiguration();

        // Keys under behaviours.furniture that are not converted are reported, not silently dropped.
        this.reportUnhandledKeys("behaviours.furniture", furnitureSection, HANDLED_FURNITURE_KEYS);

        // --- Sounds ---
        ConfigurationSection furnitureSoundSection = furnitureSection.getConfigurationSection("sound");
        if (this.isNotNull(furnitureSoundSection)) {
            FurnitureSettings furnitureSettings = furnitureConfiguration.getOrCreateSettings(this.itemId);
            furnitureSettings.setPlaceSound(furnitureSoundSection.getString("place.name"));
            furnitureSettings.setBreakSound(furnitureSoundSection.getString("break.name"));
        }

        // --- Display properties ---
        // Armor stand and item frame furniture is drawn with an item display taking the old entity's preset, as
        // ItemsAdder 4's "furniture_to_item_display" migration does: adjust_legacy_model names the preset, small
        // picks the small armor stand one. ItemsAdder only migrates with auto_convert_to_item_display, off by
        // default; otherwise it still spawns the real entity, and a real item frame faces its item differently.
        String legacyModel = null;
        boolean legacyEntity = entityType != IAEntityTypes.ITEM_DISPLAY;
        boolean realEntities = !(this.getConverter() instanceof IAConverter iaConverter) || iaConverter.keepsLegacyFurnitureEntities();
        boolean realItemFrame = legacyEntity && realEntities && entityType == IAEntityTypes.ITEM_FRAME;
        if (legacyEntity) {
            legacyModel = entityType == IAEntityTypes.ITEM_FRAME ? "item_frame" : small ? "small_armor_stand" : "armor_stand";
        }
        double rawWidthOffset = furnitureSection.getDouble("hitbox.width_offset", 0.0);
        // The migration turns hitbox.width_offset round. A real armor stand's hitbox still takes it as written; a
        // real item frame's hitbox comes out where the migrated one does (see the placement loop).
        boolean armorStandStaysReal = legacyEntity && realEntities && entityType != IAEntityTypes.ITEM_FRAME;
        // Checked in game: a real armor stand takes width_offset as written, an item frame and an item display
        // (fairysky:bench and fairysky:golden_bench, the same box) take it the other way round.
        double widthOffset = armorStandStaysReal ? rawWidthOffset : -rawWidthOffset;
        // ItemsAdder moves an item display's box further along when it is exactly 2 wide, and its barriers then
        // round the half blocks the box straddles. Fitted to what was checked in game: golden_bench (offset -0.5)
        // fills its block and the one to its left, cec_test_bench_display_wall (offset 0.5) leaves its block empty
        // and fills the two to the right of it, on the floor and on a wall. Other offsets are not checked.
        if (!armorStandStaysReal && entityType != IAEntityTypes.ITEM_FRAME
                && furnitureSection.getDouble("hitbox.width", 1.0) == 2) {
            widthOffset = -2 * rawWidthOffset - 1;
        }

        Billboard transformType = Billboard.FIXED;
        // ItemsAdder renders furniture with FIXED unless display_transformation names another transform, which
        // applies the model's display.fixed entry: often the scale and rotation the model was built to rely on.
        ItemDisplayType displayType = ItemDisplayType.FIXED;
        FloatsUtils displayTranslation = new FloatsUtils(3, new float[]{0f, 0f, 0f});
        FloatsUtils scale = new FloatsUtils(3, new float[]{1f, 1f, 1f});
        float[] leftRotation = null;
        float[] rightRotation = null;

        ConfigurationSection displayTransformationSection = furnitureSection.getConfigurationSection("display_transformation");
        if (this.isNotNull(displayTransformationSection) && legacyModel == null) {
            String adjust = displayTransformationSection.getString("adjust_legacy_model", "").toLowerCase(Locale.ROOT);
            if (!adjust.isEmpty()) {
                legacyModel = adjust;
            }
        }
        if (legacyModel != null) {
            // The preset replaces the whole transformation, as ItemsAdder does.
            switch (legacyModel) {
                case "armor_stand", "small_armor_stand" -> {
                    boolean smallStand = legacyModel.equals("small_armor_stand");
                    displayType = ItemDisplayType.HEAD;
                    // ItemsAdder shifts the preset a block sideways when width_offset is exactly 0.5 once migrated to
                    // an item display. A real armor stand stays where it stands (checked in game with
                    // fairysky:cec_test_bench_armor_stand, width_offset -0.5).
                    boolean shifted = !armorStandStaysReal && (legacyEntity ? -rawWidthOffset : rawWidthOffset) == 0.5;
                    displayTranslation.setValue(0, shifted ? -1f : 0f);
                    displayTranslation.setValue(1, smallStand ? 0.92f : 1.7f);
                    displayTranslation.setValue(2, 0f);
                    float size = smallStand ? 0.45f : 0.65f;
                    scale.setValue(0, size);
                    scale.setValue(1, size);
                    scale.setValue(2, size);
                }
                case "item_frame" -> {
                    displayType = ItemDisplayType.FIXED;
                    scale.setValue(0, 0.5f);
                    scale.setValue(1, 0.5f);
                    scale.setValue(2, 0.5f);
                    // 270 degrees about X, as the frame's item lies flat; ItemsAdder puts it in the right rotation, so
                    // it survives the ceiling replacing the left one.
                    rightRotation = QUARTER_TURN_BACK_X.clone();
                }
                default -> {
                    Logger.debug("[IAItemsConverter] Unknown adjust_legacy_model '" + legacyModel + "' for item " + this.itemId);
                    legacyModel = null;
                }
            }
        } else if (this.isNotNull(displayTransformationSection)) {
            leftRotation = iaRotation(displayTransformationSection, "left_rotation");
            rightRotation = iaRotation(displayTransformationSection, "right_rotation");
            try {
                displayType = ItemDisplayType.valueOf(displayTransformationSection.getString("transform", "FIXED").toUpperCase(Locale.ROOT));
            } catch (Exception e) {
                Logger.debug(Message.WARNING__CONVERTER__IA__FURNITURE__UNKNOWN_DISPLAY_TRANSFORM, Placeholder.of("item", this.itemId, "transform", displayTransformationSection.getString("transform")));
            }
            ConfigurationSection translationSection = displayTransformationSection.getConfigurationSection("translation");
            if (this.isNotNull(translationSection)) {
                double x = translationSection.getDouble("x");
                double y = translationSection.getDouble("y");
                double z = translationSection.getDouble("z");
                if (x != 0d) {
                    displayTranslation.setValue(0, (float) x);
                }
                if (y != 0d) {
                    displayTranslation.setValue(1, (float) y);
                }
                if (z != 0d) {
                    displayTranslation.setValue(2, (float) z);
                }
            }
            ConfigurationSection scaleSection = displayTransformationSection.getConfigurationSection("scale");
            if (this.isNotNull(scaleSection)) {
                double x = scaleSection.getDouble("x", 1.0);
                double y = scaleSection.getDouble("y", 1.0);
                double z = scaleSection.getDouble("z", 1.0);
                if (x != 1.0) {
                    scale.setValue(0, (float) x);
                }
                if (y != 1.0) {
                    scale.setValue(1, (float) y);
                }
                if (z != 1.0) {
                    scale.setValue(2, (float) z);
                }
            }
        }

        // On the floor or ceiling ItemsAdder faces furniture the way the player looks, half a turn more with
        // opposite_direction; CraftEngine faces it towards the player. So unless opposite_direction is set, the
        // model and its hitboxes turn half a turn inside the furniture to land where ItemsAdder put them.
        boolean turnHalf = !furnitureSection.getBoolean("opposite_direction", false);
        // fixed_rotation snaps ItemsAdder's placement yaw to the four directions.
        boolean fixedRotation = furnitureSection.getBoolean("fixed_rotation", false);

        Double sitHeight = null;
        if (behavioursSection.contains("furniture_sit.sit_height")) {
            sitHeight = behavioursSection.getDouble("furniture_sit.sit_height", 0d);
        }

        for (FurniturePlacement placement : placements) {


            // On a ceiling ItemsAdder hangs the furniture upside down: the left rotation becomes half a turn about
            // Z, and the armor stand presets move down to meet the ceiling.
            float[] left = placement == FurniturePlacement.CEILING ? HALF_TURN_Z : leftRotation;
            float[] right = rightRotation;
            if (realItemFrame) {
                // A real item frame's item, worked out from Minecraft's item frame renderer against the display's:
                // on the floor it is the preset, on the ceiling a quarter turn forward about X, and on a wall the
                // frame holds it upright with no turn at all; opposite_direction there flips it about Z.
                left = null;
                right = switch (placement) {
                    case GROUND -> QUARTER_TURN_BACK_X;
                    case CEILING -> QUARTER_TURN_X;
                    case WALL -> furnitureSection.getBoolean("opposite_direction", false) ? HALF_TURN_Z : null;
                };
            }
            FloatsUtils translation = displayTranslation;
            if (placement == FurniturePlacement.CEILING && legacyModel != null && legacyModel.endsWith("armor_stand")) {
                translation = new FloatsUtils(3, new float[]{displayTranslation.getValue(0), displayTranslation.getValue(1), displayTranslation.getValue(2)});
                translation.addValue(1, legacyModel.equals("small_armor_stand") ? -0.82f : -2.45f);
            }
            // A display has one rotation in CraftEngine: the left and right rotations combine into it, which is exact
            // when the scale is the same on every axis.
            float[] rotation = left == null && right == null ? null
                    : multiplyQuaternions(left != null ? left : IDENTITY_QUATERNION, right != null ? right : IDENTITY_QUATERNION);

            ItemDisplayElement itemDisplay = new ItemDisplayElement(this.itemId);
            int light = furnitureSection.getInt("light_level", -1);
            if (light >= 0) {
                itemDisplay.display().setBrightness(light, -1);
            } else if (glowFrame) {
                // A glow item frame draws its item at full brightness, whatever the light around it.
                itemDisplay.display().setBrightness(15, 15);
            }
            itemDisplay.setDisplayTransform(displayType);
            // A real item frame turns its item by the frame's rotation, which ItemsAdder sets from the player's yaw
            // in eighths of a turn: that lands half a turn from the yaw a display would take, so the turn goes the
            // other way round. On a ceiling the item hangs upside down and shows its front half a turn further
            // round (checked in game with fairysky:spruce_mailbox); the hitboxes do not take that extra turn.
            boolean modelTurnsHalf = realItemFrame ? !turnHalf : turnHalf;
            boolean yawTurnsHalf = modelTurnsHalf != (realItemFrame && placement == FurniturePlacement.CEILING);
            if (yawTurnsHalf && placement != FurniturePlacement.WALL) {
                itemDisplay.setYaw(180f);
            }
            if (placement == FurniturePlacement.WALL && !realItemFrame) {
                // On a wall ItemsAdder faces the furniture out from the face it was put on, as CraftEngine does, and
                // pitches it 90 degrees: the model lies on its back, its base against the wall. opposite_direction
                // plays no part there.
                itemDisplay.setPitch(90f);
            }
            itemDisplay.display().setBillboard(transformType);
            // Only the configured translation: ItemsAdder stands the display on the floor (or the wall, or the
            // ceiling) and lifts the model no further.
            if (translation.isUpdated()) {
                itemDisplay.display().setTranslation(translation.getValue(0), translation.getValue(1), translation.getValue(2));
            }
            if (scale.isUpdated()) {
                itemDisplay.display().setScale(scale.getValue(0), scale.getValue(1), scale.getValue(2));
            }
            if (rotation != null) {
                itemDisplay.display().setRotationQuaternion(rotation[0], rotation[1], rotation[2], rotation[3]);
            }
            ItemElement element = itemDisplay;
            List<BaseHitbox> hitboxList = new ArrayList<>();
            // ItemsAdder gives furniture a 1x1x1 hitbox when it has no hitbox section; without one the converted
            // furniture could not be hit, broken or sat on.
            ConfigurationSection iaHitboxesSection = furnitureSection.getConfigurationSection("hitbox");
            // Walk-through unless solid: true, ItemsAdder's default.
            boolean solid = furnitureSection.getBoolean("solid", false);
            // ItemsAdder seats the player on a full-size armor stand put sit_height - 2.185 above the furniture's
            // entity, which leaves the player's feet sit_height - 0.81 above it; CraftEngine puts them at the seat's
            // height above the furniture. An item frame stands 1/32 off the floor.
            Double seatHeight = sitHeight == null ? null
                    : sitHeight - 0.81 + (realItemFrame && placement == FurniturePlacement.GROUND ? 1.0 / 32 : 0);
            // sit_all_solid_blocks lets the player sit on any block of the furniture, not only its own.
            boolean seatEverywhere = behavioursSection.getBoolean("furniture_sit.sit_all_solid_blocks", false);
            switch (placement) {
                // On the floor ItemsAdder stands the furniture in the middle of its block, 0.001 above the floor.
                case GROUND -> this.parseItemsAdderHitboxes(iaHitboxesSection, solid, hitboxList, seatHeight,
                        seatEverywhere, widthOffset, 0, 0, 0.001, 0, 0.5, 0.5, false);
                // On a wall the box starts half a block below the middle of the face and reaches out from it, laid
                // out as on the floor: ItemsAdder does not tip it over with the model.
                case WALL -> {
                    if (realItemFrame) {
                        this.parseItemFrameWallHitboxes(iaHitboxesSection, solid, hitboxList, seatHeight,
                                seatEverywhere, rawWidthOffset);
                    } else {
                        this.parseItemsAdderHitboxes(iaHitboxesSection, solid, hitboxList, seatHeight,
                                seatEverywhere, widthOffset, -0.5, 0.5, 0.5, 0.5, 0.001, 0, false);
                    }
                }
                case CEILING -> this.parseItemsAdderHitboxes(iaHitboxesSection, solid, hitboxList, seatHeight,
                        seatEverywhere, widthOffset, 0, 0, 0.001, 0, 0.5, 0.5, true);
            }

            Placement placementConfig = furnitureConfiguration.getOrCreatePlacement(placement);
            if (fixedRotation && placement != FurniturePlacement.WALL) {
                placementConfig.getRules().setRotation(FurnitureRotation.FOUR);
            } else if (realItemFrame && placement != FurniturePlacement.WALL) {
                // An item frame only turns in eighths.
                placementConfig.getRules().setRotation(FurnitureRotation.EIGHT);
            }
            // ItemsAdder stands furniture in the middle of its block, or of the wall face it was put on, and its
            // hitbox cells are whole blocks; CraftEngine places it where the player clicked unless told otherwise.
            placementConfig.getRules().setAlignment(AlignmentRule.CENTER);
            placementConfig.addElement(element);
            // A real item frame lays its box out from the frame's rotation (ItemsAdder's own routine for frames), so
            // the box turns with the model.
            boolean hitboxTurnsHalf = realItemFrame ? modelTurnsHalf : turnHalf;
            hitboxList.forEach(baseHitbox -> {
               if (hitboxTurnsHalf && placement != FurniturePlacement.WALL) {
                   baseHitbox.turnHalf();
               }
               placementConfig.addHitbox(baseHitbox);
            });
        }

        // --- Loot ---
        LootTable lootConfiguration = new LootTable();
        LootPool pool = new LootPool();
        pool.addCondition(new SurvivesExplosionCondition());
        pool.addEntry(new FurnitureItemEntry(this.itemId));
        lootConfiguration.addPool(pool);
        furnitureConfiguration.setLoot(lootConfiguration);

        this.getCraftEngineItemsConfiguration().addItemConfiguration(furnitureConfiguration);
    }

    /**
     * ItemsAdder's hitbox, laid out as its own code does. In the furniture's frame, x to its right and z ahead, the box
     * is {@code width} wide centred on {@code -width_offset}, {@code length} deep centred on {@code +length_offset},
     * and {@code height} tall from {@code height_offset}. A walk-through one is that box. A solid one puts a barrier
     * in every block reached by walking a one-block grid through the box shrunk by half a block on every side.
     * <p>
     * The grid depends on where ItemsAdder stands the furniture within its block ({@code ia...}) and where CraftEngine
     * does ({@code ce...}): vertically, and along the facing, where a wall moves it to the face behind it. Across the
     * facing both stand it in the middle.
     *
     * @param downward hung from a ceiling: the box hangs down from it
     */
    private void parseItemsAdderHitboxes(
            @Nullable ConfigurationSection iaHitboxesSection,
            boolean solid,
            List<BaseHitbox> hitboxes,
            Double seatPosition,
            boolean seatEverywhere,
            double widthOffset,
            double bottom, double aheadCentre,
            double iaY, double ceY,
            double iaAhead, double ceAhead,
            boolean downward
    ) {
        double width = iaDouble(iaHitboxesSection, "width", 1.0);
        double height = iaDouble(iaHitboxesSection, "height", 1.0);
        double length = iaDouble(iaHitboxesSection, "length", 1.0);
        double heightOffset = iaDouble(iaHitboxesSection, "height_offset", 0.0);
        double lengthOffset = iaDouble(iaHitboxesSection, "length_offset", 0.0);

        // Every whole block the box covers. A solid box fills them with barriers; a walk-through one gets an
        // interaction box in each, since CraftEngine's interaction box is square and one wide box would cover more.
        List<float[]> cells = new ArrayList<>();
        {
            // Read as ItemsAdder reads it facing south, where its right is west: a cell east of the middle is on
            // its left. Placing is the same in every facing, turned.
            List<Double> across = gridCells(-width / 2 + widthOffset, width / 2 + widthOffset, 0.5, 0.5);
            List<Double> ahead = gridCells(-length / 2 + lengthOffset, length / 2 + lengthOffset, iaAhead, ceAhead);
            List<Double> up = gridCells(bottom + heightOffset, bottom + height + heightOffset, iaY, ceY);
            for (double east : across) {
                for (double cellAhead : ahead) {
                    for (double centre : up) {
                        double cellBottom = centre - 0.5;
                        cells.add(new float[]{(float) (0.0 - east), (float) (downward ? 0.0 - cellBottom - 1 : cellBottom), (float) cellAhead});
                    }
                }
            }
        }

        if (cells.isEmpty()) {
            // A box too small to reach a whole block, which ItemsAdder leaves without barriers: one interaction
            // box, which can be hit and sat on but does not collide.
            InteractionHitbox hitbox = new InteractionHitbox();
            hitbox.setWidth((float) Math.max(width, length));
            hitbox.setHeight((float) height);
            hitbox.setPosition((float) (0.0 - widthOffset),
                    (float) (downward ? 0.0 - heightOffset - height : bottom + heightOffset),
                    (float) (lengthOffset + aheadCentre));
            if (seatPosition != null) {
                hitbox.addSeat(0, seatPosition.floatValue(), 0, 180);
            }
            hitboxes.add(hitbox);
            return;
        }

        addCellHitboxes(cells, solid, hitboxes, seatPosition, seatEverywhere);
    }

    /**
     * One hitbox per whole block of the furniture's box: a barrier-like shulker when solid, else an interaction box
     * a block wide. The seat goes where ItemsAdder's armor stand sits, over the furniture's own block, or over every
     * block with sit_all_solid_blocks. CraftEngine measures a seat from the furniture, not from its hitbox.
     */
    private static void addCellHitboxes(List<float[]> cells, boolean solid, List<BaseHitbox> hitboxes,
                                        Double seatPosition, boolean seatEverywhere) {
        for (int i = 0; i < cells.size(); i++) {
            float[] cell = cells.get(i);
            BaseHitbox hitbox;
            if (solid) {
                hitbox = new ShulkerHitbox();
            } else {
                InteractionHitbox interaction = new InteractionHitbox();
                interaction.setWidth(1f);
                interaction.setHeight(1f);
                hitbox = interaction;
            }
            hitbox.setPosition(cell[0], cell[1], cell[2]);
            if (seatPosition != null && seatEverywhere) {
                hitbox.addSeat(cell[0], seatPosition.floatValue(), cell[2], 180);
            } else if (seatPosition != null && i == 0) {
                hitbox.addSeat(0, seatPosition.floatValue(), 0, 180);
            }
            hitboxes.add(hitbox);
        }
    }

    /**
     * ItemsAdder's hitbox for a real item frame on a wall, which its frame routine tips over: {@code width} runs along
     * the wall centred on {@code width_offset} to the frame's right, {@code length} runs up and down centred on the
     * frame, and {@code height} is how far it reaches out from the wall. The frame hangs in the middle of the face, a
     * 32nd of a block out, where CraftEngine anchors wall furniture.
     */
    private void parseItemFrameWallHitboxes(@Nullable ConfigurationSection iaHitboxesSection, boolean solid,
                                            List<BaseHitbox> hitboxes, Double seatPosition, boolean seatEverywhere,
                                            double widthOffset) {
        double width = iaDouble(iaHitboxesSection, "width", 1.0);
        double height = iaDouble(iaHitboxesSection, "height", 1.0);
        double length = iaDouble(iaHitboxesSection, "length", 1.0);
        double heightOffset = iaDouble(iaHitboxesSection, "height_offset", 0.0);
        double lengthOffset = iaDouble(iaHitboxesSection, "length_offset", 0.0);

        List<float[]> cells = new ArrayList<>();
        {
            List<Double> across = gridCells(-width / 2 + widthOffset, width / 2 + widthOffset, 0.5, 0.5);
            List<Double> up = gridCells(-length / 2 + heightOffset, length / 2 + heightOffset, 0.5, 0.5);
            // length_offset pushes the box back into the wall (ItemsAdder does so on three faces of four).
            List<Double> out = gridCells(-lengthOffset, height - lengthOffset, 1.0 / 32, 0);
            for (double right : across) {
                for (double centre : up) {
                    for (double ahead : out) {
                        cells.add(new float[]{(float) right, (float) (centre - 0.5), (float) ahead});
                    }
                }
            }
        }

        if (cells.isEmpty()) {
            InteractionHitbox hitbox = new InteractionHitbox();
            hitbox.setWidth((float) Math.max(width, height));
            hitbox.setHeight((float) length);
            hitbox.setPosition((float) widthOffset, (float) (heightOffset - length / 2), (float) (height / 2 - lengthOffset));
            if (seatPosition != null) {
                hitbox.addSeat(0, seatPosition.floatValue(), 0, 180);
            }
            hitboxes.add(hitbox);
            return;
        }

        addCellHitboxes(cells, solid, hitboxes, seatPosition, seatEverywhere);
    }

    /**
     * The centres of the blocks ItemsAdder fills along one axis of a box spanning {@code min} to {@code max} from the
     * furniture: it walks from half a block inside one end in steps of one, while it is still half a block inside the
     * other, and takes the block under each step. {@code ia} and {@code ce} are where ItemsAdder and CraftEngine stand
     * the furniture within its block on that axis; the centres are returned from where CraftEngine stands it.
     */
    public static List<Double> gridCells(double min, double max, double ia, double ce) {
        Set<Double> centres = new LinkedHashSet<>();
        for (double step = min + 0.5; step <= max - 0.5 + 1e-6; step += 1) {
            centres.add(Math.floor(ia + step) + 0.5 - ce);
        }
        return new ArrayList<>(centres);
    }

    private static final float[] IDENTITY_QUATERNION = {0f, 0f, 0f, 1f};
    /** Half a turn about Z, the rotation ItemsAdder gives furniture hung from a ceiling. */
    private static final float[] HALF_TURN_Z = {0f, 0f, 1f, 0f};
    /** 270 degrees about X: ItemsAdder's item frame preset. */
    private static final float[] QUARTER_TURN_BACK_X = {(float) Math.sqrt(0.5), 0f, 0f, -(float) Math.sqrt(0.5)};
    /** 90 degrees about X. */
    private static final float[] QUARTER_TURN_X = {(float) Math.sqrt(0.5), 0f, 0f, (float) Math.sqrt(0.5)};

    /**
     * An ItemsAdder rotation: {@code quaternion} (x, y, z, w) or {@code axis_angle} (angle in degrees and an axis), as
     * a quaternion {x, y, z, w}. Null when the key is absent.
     */
    @Nullable
    public static float[] iaRotation(ConfigurationSection section, String key) {
        if (section.isConfigurationSection(key + ".quaternion")) {
            return new float[]{
                    (float) section.getDouble(key + ".quaternion.x"),
                    (float) section.getDouble(key + ".quaternion.y"),
                    (float) section.getDouble(key + ".quaternion.z"),
                    (float) section.getDouble(key + ".quaternion.w")};
        }
        if (section.isConfigurationSection(key + ".axis_angle")) {
            double angle = Math.toRadians(section.getDouble(key + ".axis_angle.angle"));
            double x = section.getDouble(key + ".axis_angle.axis.x");
            double y = section.getDouble(key + ".axis_angle.axis.y");
            double z = section.getDouble(key + ".axis_angle.axis.z");
            double length = Math.sqrt(x * x + y * y + z * z);
            if (length == 0) {
                return IDENTITY_QUATERNION.clone();
            }
            double sin = Math.sin(angle / 2) / length;
            return new float[]{(float) (x * sin), (float) (y * sin), (float) (z * sin), (float) Math.cos(angle / 2)};
        }
        return null;
    }

    /** The Hamilton product a * b of two quaternions {x, y, z, w}: rotate by b, then by a. */
    public static float[] multiplyQuaternions(float[] a, float[] b) {
        return new float[]{
                a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
                a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
                a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
                a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]};
    }

    private static double iaDouble(@Nullable ConfigurationSection section, String key, double fallback) {
        return section == null ? fallback : section.getDouble(key, fallback);
    }

}
