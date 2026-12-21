package fr.robie.craftengineconverter.utils.validation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.robie.craftengineconverter.utils.vanilla.VanillaAssets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Finds element faces that use a texture variable no model of the chain defines.
 * <p>
 * A face says {@code "texture": "#side"}, and {@code side} has to be set somewhere between the model and the root of
 * its parent chain, possibly through other variables ({@code "side": "#all"}). When it is not, the face renders with
 * the missing texture, purple and black, even though every file the model names exists.
 * <p>
 * Templates are left alone: a model another pack model uses as its parent is meant to have its variables filled in
 * by that child, as vanilla's {@code block/cube_all} leaves {@code #all} to the blocks using it. A chain that reaches
 * a parent that cannot be read is skipped too, since the missing definition may be in that parent.
 */
final class TextureVariables {

    /**
     * What Blockbench writes for a face left without a texture. The client draws such a face with the missing
     * texture; the fix is to texture or delete the face in Blockbench, not to define a variable named {@code missing}.
     */
    static final String BLOCKBENCH_UNTEXTURED = "#missing";

    /** Deeper than any real chain; stops a parent loop. */
    private static final int MAX_DEPTH = 32;

    private final Path packRoot;
    @Nullable
    private final VanillaAssets vanilla;
    private final Map<String, Optional<JsonObject>> models = new HashMap<>();

    TextureVariables(@NotNull Path packRoot, @Nullable VanillaAssets vanilla) {
        this.packRoot = packRoot;
        this.vanilla = vanilla;
    }

    /**
     * @return the undefined variables of each pack model that has some, keyed by the model's id
     */
    @NotNull
    Map<String, Set<String>> undefined(@NotNull List<ModelReferenceChecker.ModelFile> files) {
        List<ModelReferenceChecker.ModelFile> modelFiles = files.stream()
                .filter(file -> file.source() == ModelReferenceChecker.Source.MODEL)
                .toList();

        Set<String> templates = new HashSet<>();
        for (ModelReferenceChecker.ModelFile file : modelFiles) {
            this.parentOf(this.load(this.refOf(file)).orElse(null)).ifPresent(parent -> templates.add(parent.toString()));
        }

        Map<String, Set<String>> undefined = new LinkedHashMap<>();
        for (ModelReferenceChecker.ModelFile file : modelFiles) {
            AssetRef ref = this.refOf(file);
            if (templates.contains(ref.toString())) continue;
            Set<String> variables = this.undefinedIn(ref);
            if (!variables.isEmpty()) undefined.put(file.id(), variables);
        }
        return undefined;
    }

    private AssetRef refOf(ModelReferenceChecker.ModelFile file) {
        return new AssetRef(file.namespace(), file.modelPath(), AssetRef.Kind.MODEL);
    }

    private Set<String> undefinedIn(AssetRef model) {
        // The chain from the model up to its root; an unreadable link means the answer is unknown.
        List<JsonObject> chain = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        AssetRef current = model;
        while (current != null && !current.isBuiltin()) {
            if (chain.size() >= MAX_DEPTH || !seen.add(current.toString())) return Set.of();
            Optional<JsonObject> json = this.load(current);
            if (json.isEmpty()) return Set.of();
            chain.add(json.get());
            current = this.parentOf(json.get()).orElse(null);
        }

        // The textures of a child override those of its parents; the elements are the nearest model's.
        Map<String, String> textures = new HashMap<>();
        JsonObject elementsOwner = null;
        for (int i = chain.size() - 1; i >= 0; i--) {
            JsonElement modelTextures = chain.get(i).get("textures");
            if (modelTextures != null && modelTextures.isJsonObject()) {
                for (Map.Entry<String, JsonElement> entry : modelTextures.getAsJsonObject().entrySet()) {
                    if (isString(entry.getValue())) textures.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
        }
        for (JsonObject json : chain) {
            if (json.has("elements") && json.get("elements").isJsonArray()) {
                elementsOwner = json;
                break;
            }
        }
        if (elementsOwner == null) return Set.of();

        Set<String> undefined = new LinkedHashSet<>();
        for (JsonElement element : elementsOwner.getAsJsonArray("elements")) {
            if (!element.isJsonObject()) continue;
            JsonElement faces = element.getAsJsonObject().get("faces");
            if (faces == null || !faces.isJsonObject()) continue;
            for (Map.Entry<String, JsonElement> face : faces.getAsJsonObject().entrySet()) {
                if (!face.getValue().isJsonObject()) continue;
                JsonElement texture = face.getValue().getAsJsonObject().get("texture");
                if (!isString(texture)) continue;
                String value = texture.getAsString();
                if (!value.startsWith("#")) continue;
                String deadEnd = deadEnd(value, textures);
                if (deadEnd != null) undefined.add(deadEnd);
            }
        }
        return undefined;
    }

    /**
     * Follows {@code #a -> #b -> path}.
     *
     * @return null when it reaches a texture; else the variable that has to be set to fix it: the first one along the
     * way that nothing sets (for {@code #up -> #end}, {@code #end}), or the face's own variable when the chain loops
     */
    @Nullable
    private static String deadEnd(String faceVariable, Map<String, String> textures) {
        Set<String> seen = new HashSet<>();
        String value = faceVariable;
        while (value.startsWith("#")) {
            String name = value.substring(1);
            if (!seen.add(name)) return faceVariable;
            String next = textures.get(name);
            if (next == null) return value;
            value = next;
        }
        return null;
    }

    private Optional<AssetRef> parentOf(@Nullable JsonObject json) {
        if (json == null || !isString(json.get("parent"))) return Optional.empty();
        return Optional.ofNullable(AssetRef.parse(json.get("parent").getAsString(), AssetRef.Kind.MODEL));
    }

    private Optional<JsonObject> load(AssetRef ref) {
        return this.models.computeIfAbsent(ref.toString(), key -> {
            Path file = this.packRoot.resolve(ref.assetPath());
            if (!AssetRef.isExactFile(this.packRoot, ref.assetPath())) {
                file = this.vanilla != null && AssetRef.MINECRAFT.equals(ref.namespace())
                        ? this.vanilla.file(ref.assetPath()) : null;
            }
            if (file == null) return Optional.empty();
            try {
                JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                return parsed.isJsonObject() ? Optional.of(parsed.getAsJsonObject()) : Optional.empty();
            } catch (IOException | RuntimeException e) {
                return Optional.empty();
            }
        });
    }

    private static boolean isString(@Nullable JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString();
    }
}
