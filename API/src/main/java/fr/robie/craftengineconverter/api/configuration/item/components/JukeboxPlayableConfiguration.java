package fr.robie.craftengineconverter.api.configuration.item.components;

import fr.robie.craftengineconverter.api.configuration.item.ItemConfigurationSerializable;
import fr.robie.yamllibrary.ConfigurationSection;
import fr.robie.yamllibrary.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;

public class JukeboxPlayableConfiguration implements ItemConfigurationSerializable {
    private final String song;

    public JukeboxPlayableConfiguration(@NotNull String song) {
        this.song = song;
    }

    @Override
    public void serialize(@NotNull YamlConfiguration yamlConfiguration, @NotNull String path, @NotNull ConfigurationSection itemSection, @NotNull String itemId) {
        ConfigurationSection jukeboxPlayableComponent = this.getComponentSection(itemSection, "minecraft:jukebox_playable");
        if (jukeboxPlayableComponent == null) return;
        jukeboxPlayableComponent.set("song", this.song);
    }
}
