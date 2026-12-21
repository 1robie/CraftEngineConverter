package fr.robie.craftengineconverter.utils.validation;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.regex.Pattern;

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
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH = Pattern.compile("[a-z0-9_./-]+");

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

    /**
     * True when the client accepts this as a resource location: lowercase letters, digits, {@code _ . -}, and
     * {@code /} in the path. The client rejects anything else, such as {@code ns:item/Sword}, so the reference is
     * broken even where a file of that name exists.
     */
    public boolean isValidLocation() {
        return NAMESPACE.matcher(this.namespace).matches() && PATH.matcher(this.path).matches();
    }

    /**
     * Whether {@code root/relativePath} is a file, with the exact case of {@code relativePath}. Windows and macOS
     * find {@code Sword.png} when asked for {@code sword.png}, but the client reads the pack from a zip, where case
     * matters, so a file found only under another case is not there for it.
     *
     * @param relativePath a path with {@code /} separators, without {@code ..}
     */
    public static boolean isExactFile(@NotNull Path root, @NotNull String relativePath) {
        if (relativePath.contains("..")) return false;
        Path file = root.resolve(relativePath);
        if (!Files.isRegularFile(file)) return false;
        try {
            Path realRoot = root.toRealPath(LinkOption.NOFOLLOW_LINKS);
            Path realFile = file.toRealPath(LinkOption.NOFOLLOW_LINKS);
            if (!realFile.startsWith(realRoot)) return true; // reached through a link; the name cannot be compared
            return realRoot.relativize(realFile).toString().replace('\\', '/').equals(relativePath);
        } catch (IOException e) {
            return false;
        }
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
