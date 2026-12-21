package fr.robie.craftengineconverter.utils.validation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.robie.messageflow.logger.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/**
 * The textures a pack's atlases give another name.
 * <p>
 * An atlas {@code single} source with a {@code sprite} makes a texture known by that sprite name: ItemsAdder renames
 * every texture its models use this way. A model naming the sprite works in game even though no file has that name,
 * so the validator must look the sprite up here before calling it missing.
 */
public final class AtlasSprites {

    private final Map<String, AssetRef> sprites;

    private AtlasSprites(Map<String, AssetRef> sprites) {
        this.sprites = sprites;
    }

    public static AtlasSprites none() {
        return new AtlasSprites(Map.of());
    }

    /**
     * Reads every {@code assets/<namespace>/atlases/*.json} of a pack.
     *
     * @param packRoot the folder holding {@code assets}
     */
    @NotNull
    public static AtlasSprites read(@NotNull File packRoot) {
        Map<String, AssetRef> found = new HashMap<>();
        File[] namespaces = new File(packRoot, "assets").listFiles(File::isDirectory);
        if (namespaces == null) return none();
        for (File namespace : namespaces) {
            File[] atlases = new File(namespace, "atlases").listFiles((dir, name) -> name.endsWith(".json"));
            if (atlases == null) continue;
            for (File atlas : atlases) {
                readAtlas(atlas, found);
            }
        }
        return new AtlasSprites(Map.copyOf(found));
    }

    private static void readAtlas(File atlas, Map<String, AssetRef> found) {
        JsonObject json;
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(atlas.toPath(), StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) return;
            json = parsed.getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            Logger.warn("Could not read the atlas " + atlas + ": " + e.getMessage());
            return;
        }
        JsonElement sources = json.get("sources");
        if (sources == null || !sources.isJsonArray()) return;
        for (JsonElement element : sources.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            JsonObject source = element.getAsJsonObject();
            String type = string(source, "type");
            if (type == null || !(type.equals("single") || type.equals("minecraft:single"))) continue;
            String resource = string(source, "resource");
            String sprite = string(source, "sprite");
            if (resource == null || sprite == null) continue;
            AssetRef resourceRef = AssetRef.parse(resource, AssetRef.Kind.TEXTURE);
            AssetRef spriteRef = AssetRef.parse(sprite, AssetRef.Kind.TEXTURE);
            if (resourceRef == null || spriteRef == null || resourceRef.equals(spriteRef)) continue;
            found.putIfAbsent(spriteRef.toString(), resourceRef);
        }
    }

    @Nullable
    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    /** @return the texture the sprite stands for, or null when no atlas renames anything to this name */
    @Nullable
    public AssetRef resolve(@NotNull AssetRef sprite) {
        return sprite.kind() == AssetRef.Kind.TEXTURE ? this.sprites.get(sprite.toString()) : null;
    }

    public int size() {
        return this.sprites.size();
    }
}
