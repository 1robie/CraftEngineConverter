package fr.robie.craftengineconverter.utils.validation;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A reference from one pack file to another, such as a model's {@code "parent": "block/cube_all"} or a texture
 * {@code "ns:item/sword"}.
 * <p>
 * Read the way the Java client reads it: a reference without a namespace is in {@code minecraft}, not in the
 * namespace of the model that names it.
 *
 * @param namespace the namespace, {@code minecraft} when the reference has none
 * @param path      the path inside that namespace's folder for {@code kind}, without extension
 * @param kind      what the reference points at
 */
public record AssetRef(@NotNull String namespace, @NotNull String path, @NotNull Kind kind) {

    public static final String MINECRAFT = "minecraft";

    public enum Kind {
        TEXTURE("textures", ".png"),
        MODEL("models", ".json");

        private final String folder;
        private final String extension;

        Kind(String folder, String extension) {
            this.folder = folder;
            this.extension = extension;
        }

        public String folder() {
            return this.folder;
        }

        public String extension() {
            return this.extension;
        }
    }

    /**
     * @return the reference, or null when {@code raw} is empty or not a single {@code namespace:path}
     */
    @Nullable
    public static AssetRef parse(@NotNull String raw, @NotNull Kind kind) {
        String value = raw.trim();
        if (value.endsWith(kind.extension())) {
            value = value.substring(0, value.length() - kind.extension().length());
        }
        String namespace = MINECRAFT;
        int colon = value.indexOf(':');
        if (colon >= 0) {
            namespace = value.substring(0, colon);
            value = value.substring(colon + 1);
            if (namespace.isEmpty()) namespace = MINECRAFT;
        }
        if (value.isEmpty() || value.indexOf(':') >= 0) return null;
        return new AssetRef(namespace, value, kind);
    }

    public AssetRef withLocation(@NotNull String namespace, @NotNull String path) {
        return new AssetRef(namespace, path, this.kind);
    }

    /** The path of the file inside a pack or the client jar, such as {@code assets/minecraft/textures/block/stone.png}. */
    @NotNull
    public String assetPath() {
        return "assets/" + this.namespace + "/" + this.kind.folder() + "/" + this.path + this.kind.extension();
    }

    /** True for the parents the client builds in code, which have no file: {@code builtin/generated}, {@code builtin/entity}. */
    public boolean isBuiltin() {
        return this.kind == Kind.MODEL && MINECRAFT.equals(this.namespace) && this.path.startsWith("builtin/");
    }

    /** The reference as it is written in a model file. */
    @Override
    @NotNull
    public String toString() {
        return this.namespace + ":" + this.path;
    }
}
