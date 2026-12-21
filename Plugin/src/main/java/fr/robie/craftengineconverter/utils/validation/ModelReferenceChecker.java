package fr.robie.craftengineconverter.utils.validation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import fr.robie.craftengineconverter.utils.vanilla.VanillaAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Checks that every model and item definition of a converted pack points at files that exist, and repairs the
 * references it can.
 * <p>
 * Models are checked for their {@code parent} and {@code textures}, and for faces using a texture variable nothing
 * in their parent chain sets (see {@link TextureVariables}); item definitions ({@code assets/<ns>/items}) for
 * every model they name, however deeply it is nested in conditions, selects and range dispatches.
 * <p>
 * A reference is found when the pack has the file, when an atlas of the pack gives that name to a texture that
 * exists, or when the vanilla client has it. Only when none of those hold is a repair tried: the converters
 * sometimes write a reference in the wrong namespace or with a folder too many, and the file it meant is then
 * somewhere close by. A reference nothing explains is reported, once, with every model that uses it.
 * <p>
 * Without the vanilla files, references into {@code minecraft} the pack does not ship cannot be told apart from
 * mistakes. They are counted as unverified instead of reported, so a server without internet access does not get a
 * warning for every vanilla texture, and they are not repaired either.
 */
public final class ModelReferenceChecker {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path packRoot;
    @Nullable
    private final VanillaAssets vanilla;
    private final AtlasSprites sprites;
    private final Map<String, Boolean> packLookups = new LinkedHashMap<>();

    /**
     * @param packRoot the folder holding {@code assets}
     * @param vanilla  the client's files, or null when they are not available
     */
    public ModelReferenceChecker(@NotNull Path packRoot, @Nullable VanillaAssets vanilla, @NotNull AtlasSprites sprites) {
        this.packRoot = packRoot;
        this.vanilla = vanilla != null && vanilla.isReady() ? vanilla : null;
        this.sprites = sprites;
    }

    public boolean hasVanilla() {
        return this.vanilla != null;
    }

    /** What a checked file is. */
    public enum Source {
        MODEL("models"),
        ITEM_DEFINITION("items");

        private final String folder;

        Source(String folder) {
            this.folder = folder;
        }
    }

    /**
     * A checked file of the pack.
     *
     * @param modelPath the path inside the namespace's {@code models} or {@code items} folder, without extension
     */
    public record ModelFile(@NotNull String namespace, @NotNull String modelPath, @NotNull Path file, @NotNull Source source) {
        public ModelFile(@NotNull String namespace, @NotNull String modelPath, @NotNull Path file) {
            this(namespace, modelPath, file, Source.MODEL);
        }

        /** How reports name the file: {@code ns:item/sword} for a model, {@code item ns:sword} for an item definition. */
        public String id() {
            String id = this.namespace + ":" + this.modelPath;
            return this.source == Source.ITEM_DEFINITION ? "item " + id : id;
        }
    }

    public record Repair(@NotNull String model, @NotNull String key, @NotNull String from, @NotNull String to) {
    }

    /** What a check found. Maps are keyed by the reference as the model writes it. */
    public static final class Report {
        public int checkedModels;
        public int checkedReferences;
        public final List<Repair> repairs = new ArrayList<>();
        public final Map<String, Set<String>> missingTextures = new LinkedHashMap<>();
        /** Missing models, named as a parent or by an item definition. */
        public final Map<String, Set<String>> missingModels = new LinkedHashMap<>();
        /** Texture variables a model's elements use that nothing in its parent chain sets, by model. */
        public final Map<String, Set<String>> undefinedVariables = new LinkedHashMap<>();
        /** Models with faces Blockbench exported without a texture ({@code #missing}). */
        public final Set<String> untexturedFaces = new LinkedHashSet<>();
        public final Set<String> unverified = new LinkedHashSet<>();
        public final Map<Path, String> unreadable = new LinkedHashMap<>();
        public final List<Path> rewritten = new ArrayList<>();

        public boolean isClean() {
            return this.missingTextures.isEmpty() && this.missingModels.isEmpty() && this.undefinedVariables.isEmpty()
                    && this.untexturedFaces.isEmpty()
                    && this.unreadable.isEmpty();
        }
    }

    private enum Presence { FOUND, MISSING, UNVERIFIABLE }

    /** Every {@code assets/<namespace>/models/**.json} then every {@code items/**.json}, in a stable order. */
    @NotNull
    public List<ModelFile> collectModels() throws IOException {
        List<ModelFile> models = new ArrayList<>();
        Path assets = this.packRoot.resolve("assets");
        if (!Files.isDirectory(assets)) return models;
        List<Path> namespaces;
        try (Stream<Path> stream = Files.list(assets)) {
            namespaces = stream.filter(Files::isDirectory).sorted().toList();
        }
        for (Source source : Source.values()) {
            for (Path namespace : namespaces) {
                Path folder = namespace.resolve(source.folder);
                if (!Files.isDirectory(folder)) continue;
                try (Stream<Path> files = Files.walk(folder)) {
                    for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                        String relative = folder.relativize(file).toString().replace('\\', '/');
                        if (!relative.endsWith(".json")) continue;
                        String modelPath = relative.substring(0, relative.length() - ".json".length());
                        models.add(new ModelFile(namespace.getFileName().toString(), modelPath, file, source));
                    }
                }
            }
        }
        return models;
    }

    /**
     * Checks the given models, normally {@link #collectModels()}.
     *
     * @param onModelDone called after each model, for progress
     * @param onRewrite   called with each file that was repaired and written back
     */
    @NotNull
    public Report checkAll(@NotNull List<ModelFile> models, @NotNull Runnable onModelDone, @NotNull Consumer<Path> onRewrite) {
        Report report = new Report();
        for (ModelFile model : models) {
            try {
                this.check(model, report, onRewrite);
            } finally {
                onModelDone.run();
            }
        }
        // After the repairs, so the chains follow the parents as they are now written.
        for (Map.Entry<String, Set<String>> entry : new TextureVariables(this.packRoot, this.vanilla).undefined(models).entrySet()) {
            Set<String> variables = new LinkedHashSet<>(entry.getValue());
            if (variables.remove(TextureVariables.BLOCKBENCH_UNTEXTURED)) report.untexturedFaces.add(entry.getKey());
            if (!variables.isEmpty()) report.undefinedVariables.put(entry.getKey(), variables);
        }
        return report;
    }

    void check(@NotNull ModelFile model, @NotNull Report report, @NotNull Consumer<Path> onRewrite) {
        JsonObject json;
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(model.file(), StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                report.unreadable.put(model.file(), "the root is not an object");
                return;
            }
            json = parsed.getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            report.unreadable.put(model.file(), String.valueOf(e.getMessage()));
            return;
        }
        report.checkedModels++;
        boolean modified = model.source() == Source.ITEM_DEFINITION
                ? this.checkItemModels(model, json, report)
                : this.checkModel(model, json, report);

        if (modified) {
            try (Writer writer = Files.newBufferedWriter(model.file(), StandardCharsets.UTF_8)) {
                GSON.toJson(json, writer);
                report.rewritten.add(model.file());
                onRewrite.accept(model.file());
            } catch (IOException e) {
                report.unreadable.put(model.file(), "could not be written back: " + e.getMessage());
            }
        }
    }

    /** Checks a model's parent and textures. @return true if a reference was repaired */
    private boolean checkModel(ModelFile model, JsonObject json, Report report) {
        boolean modified = false;
        JsonElement parent = json.get("parent");
        if (isString(parent)) {
            String repaired = this.checkReference(model, "parent", parent.getAsString(), AssetRef.Kind.MODEL, report);
            if (repaired != null) {
                json.addProperty("parent", repaired);
                modified = true;
            }
        }

        JsonElement texturesElement = json.get("textures");
        if (texturesElement != null && texturesElement.isJsonObject()) {
            JsonObject textures = texturesElement.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : textures.entrySet()) {
                // Only a path string can be checked; a texture variable reference (#name) points inside the model.
                if (!isString(entry.getValue())) continue;
                String raw = entry.getValue().getAsString();
                if (raw.startsWith("#")) continue;
                String repaired = this.checkReference(model, entry.getKey(), raw, AssetRef.Kind.TEXTURE, report);
                if (repaired != null) {
                    entry.setValue(new JsonPrimitive(repaired));
                    modified = true;
                }
            }
        }

        return modified;
    }

    /**
     * Checks every model an item definition names: the {@code model} of each {@code minecraft:model} node and the
     * {@code base} of each {@code minecraft:special} node, wherever they sit in the tree.
     *
     * @return true if a reference was repaired
     */
    private boolean checkItemModels(ModelFile item, JsonElement element, Report report) {
        boolean modified = false;
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                modified |= this.checkItemModels(item, child, report);
            }
            return modified;
        }
        if (!element.isJsonObject()) return false;

        JsonObject object = element.getAsJsonObject();
        JsonElement typeElement = object.get("type");
        String type = isString(typeElement) ? typeElement.getAsString() : "";
        if (type.startsWith(AssetRef.MINECRAFT + ":")) type = type.substring(AssetRef.MINECRAFT.length() + 1);
        String key = switch (type) {
            case "model" -> "model";
            case "special" -> "base";
            default -> null;
        };
        if (key != null && isString(object.get(key))) {
            String repaired = this.checkReference(item, key, object.get(key).getAsString(), AssetRef.Kind.MODEL, report);
            if (repaired != null) {
                object.addProperty(key, repaired);
                modified = true;
            }
        }
        for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
            // The reference just checked is a string; every nested node is an object or an array.
            if (entry.getValue().isJsonObject() || entry.getValue().isJsonArray()) {
                modified |= this.checkItemModels(item, entry.getValue(), report);
            }
        }
        return modified;
    }

    /** @return the repaired reference to write instead of {@code raw}, or null to leave it */
    @Nullable
    private String checkReference(ModelFile model, String key, String raw, AssetRef.Kind kind, Report report) {
        report.checkedReferences++;
        AssetRef ref = AssetRef.parse(raw, kind);
        Map<String, Set<String>> missing = kind == AssetRef.Kind.TEXTURE ? report.missingTextures : report.missingModels;
        if (ref == null) {
            missing.computeIfAbsent(raw, k -> new LinkedHashSet<>()).add(model.id());
            return null;
        }

        if (!ref.isValidLocation()) {
            // Uppercase letters or spaces: the client cannot load it whatever the files are called.
            missing.computeIfAbsent(raw, k -> new LinkedHashSet<>()).add(model.id());
            return null;
        }

        Presence presence = this.presence(ref);
        if (presence == Presence.FOUND) return null;
        if (presence == Presence.UNVERIFIABLE) {
            // Without the vanilla files a minecraft reference may well be right; moving it to a look-alike in the
            // pack would break a model that was fine.
            report.unverified.add(ref.toString());
            return null;
        }

        for (AssetRef candidate : this.repairCandidates(model, ref, raw)) {
            if (this.presence(candidate) == Presence.FOUND) {
                report.repairs.add(new Repair(model.id(), key, raw, candidate.toString()));
                return candidate.toString();
            }
        }

        missing.computeIfAbsent(raw, k -> new LinkedHashSet<>()).add(model.id());
        return null;
    }

    private Presence presence(AssetRef ref) {
        if (ref.isBuiltin() || this.inPack(ref)) return Presence.FOUND;
        AssetRef aliased = this.sprites.resolve(ref);
        if (aliased != null && (this.inPack(aliased) || this.inVanilla(aliased))) return Presence.FOUND;
        if (!AssetRef.MINECRAFT.equals(ref.namespace())) return Presence.MISSING;
        if (this.vanilla == null) return Presence.UNVERIFIABLE;
        return this.inVanilla(ref) ? Presence.FOUND : Presence.MISSING;
    }

    private boolean inPack(AssetRef ref) {
        return this.packLookups.computeIfAbsent(ref.assetPath(), p -> AssetRef.isExactFile(this.packRoot, p));
    }

    private boolean inVanilla(AssetRef ref) {
        return this.vanilla != null && AssetRef.MINECRAFT.equals(ref.namespace()) && this.vanilla.has(ref.assetPath());
    }

    /**
     * Where a converter may have meant a reference to point, in the order they are tried. The first that exists wins.
     */
    List<AssetRef> repairCandidates(ModelFile model, AssetRef ref, String raw) {
        String own = model.namespace();
        String path = ref.path();
        boolean explicitNamespace = raw.indexOf(':') >= 0;
        Set<AssetRef> candidates = new LinkedHashSet<>();

        // Written without a namespace (or in the wrong one) but shipped in the model's own namespace.
        candidates.add(ref.withLocation(own, path));
        // A colon where a slash was meant: "folder:texture" is <own>/textures/folder/texture.
        if (explicitNamespace) candidates.add(ref.withLocation(own, ref.namespace() + "/" + path));
        // The namespace repeated as the first folder: "ns:ns/texture".
        String stripped = path;
        if (stripped.startsWith(own + "/")) stripped = stripped.substring(own.length() + 1);
        else if (stripped.startsWith(ref.namespace() + "/")) stripped = stripped.substring(ref.namespace().length() + 1);
        candidates.add(ref.withLocation(own, stripped));
        // Meant for the vanilla namespace.
        candidates.add(ref.withLocation(AssetRef.MINECRAFT, path));
        // One folder too many: "folder/texture" is <own>/textures/texture.
        int slash = path.indexOf('/');
        if (slash >= 0) candidates.add(ref.withLocation(own, path.substring(slash + 1)));
        // Moved under minecraft/<own>/ by a pack that merges namespaces.
        candidates.add(ref.withLocation(AssetRef.MINECRAFT, own + "/" + path));

        if (ref.kind() == AssetRef.Kind.TEXTURE && model.source() == Source.MODEL) {
            // The texture named after the model, next to it or at the root.
            String modelPath = model.modelPath();
            int lastSlash = modelPath.lastIndexOf('/');
            String baseName = modelPath.substring(lastSlash + 1);
            candidates.add(ref.withLocation(own, baseName));
            if (lastSlash >= 0) candidates.add(ref.withLocation(own, modelPath));
        }

        candidates.remove(ref);
        candidates.removeIf(candidate -> candidate.path().isEmpty());
        return new ArrayList<>(candidates);
    }

    private static boolean isString(@Nullable JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString();
    }
}
