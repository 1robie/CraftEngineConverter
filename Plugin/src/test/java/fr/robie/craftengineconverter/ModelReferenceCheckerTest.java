package fr.robie.craftengineconverter;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.robie.craftengineconverter.utils.validation.AssetRef;
import fr.robie.craftengineconverter.utils.validation.AtlasSprites;
import fr.robie.craftengineconverter.utils.validation.ModelReferenceChecker;
import fr.robie.craftengineconverter.utils.vanilla.VanillaAssets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The model check, run against a small pack and a hand-built client jar so it needs no network.
 */
class ModelReferenceCheckerTest {

    @TempDir
    Path temp;

    // ------------------------------------------------------------------ helpers

    private Path pack() {
        return this.temp.resolve("pack");
    }

    private void file(String path, String content) throws IOException {
        Path file = this.pack().resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private void model(String namespace, String modelPath, String json) throws IOException {
        this.file("assets/" + namespace + "/models/" + modelPath + ".json", json);
    }

    private void texture(String namespace, String path) throws IOException {
        this.file("assets/" + namespace + "/textures/" + path + ".png", "png");
    }

    private JsonObject read(String namespace, String modelPath) throws IOException {
        return JsonParser.parseString(Files.readString(
                this.pack().resolve("assets/" + namespace + "/models/" + modelPath + ".json"))).getAsJsonObject();
    }

    /** A client jar holding the given entries, plus one file outside the kept folders. */
    private Path clientJar(String... entries) throws IOException {
        Map<String, String> contents = new LinkedHashMap<>();
        for (String entry : entries) contents.put(entry, "x");
        return this.clientJar(contents);
    }

    private Path clientJar(Map<String, String> entries) throws IOException {
        Path jar = this.temp.resolve("client.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            Map<String, String> all = new LinkedHashMap<>(entries);
            all.put("net/minecraft/client/Main.class", "x");
            all.put("version.json", "{}");
            for (Map.Entry<String, String> entry : all.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return jar;
    }

    private VanillaAssets vanilla(String... entries) throws IOException {
        VanillaAssets vanilla = new VanillaAssets(this.temp.resolve("cache"), "1.21.11");
        assertTrue(vanilla.importJar(this.clientJar(entries)));
        return vanilla;
    }

    private ModelReferenceChecker.Report check(VanillaAssets vanilla) throws IOException {
        ModelReferenceChecker checker = new ModelReferenceChecker(this.pack(), vanilla, AtlasSprites.read(this.pack().toFile()));
        return checker.checkAll(checker.collectModels(), () -> {}, path -> {});
    }

    // ------------------------------------------------------------------ vanilla cache

    @Test
    void importKeepsOnlyTheFoldersItNeeds() throws IOException {
        VanillaAssets vanilla = this.vanilla("assets/minecraft/textures/block/stone.png", "assets/minecraft/sounds.json");
        assertTrue(vanilla.isReady());
        assertTrue(vanilla.has("assets/minecraft/textures/block/stone.png"));
        assertFalse(vanilla.has("assets/minecraft/sounds.json"));
        assertFalse(Files.exists(vanilla.folder().resolve("net/minecraft/client/Main.class")));
        // A new instance finds the finished cache without importing again.
        assertTrue(new VanillaAssets(this.temp.resolve("cache"), "1.21.11").isReady());
    }

    @Test
    void clearingDeletesTheCacheAndAllowsAFreshImport() throws IOException {
        VanillaAssets vanilla = this.vanilla("assets/minecraft/textures/block/stone.png", "assets/minecraft/models/block/a.json");
        // The two assets; neither version.json nor the completion marker is counted.
        assertEquals(2, vanilla.fileCount());
        assertTrue(vanilla.clear());
        assertFalse(vanilla.isReady());
        assertFalse(vanilla.has("assets/minecraft/textures/block/stone.png"));
        assertFalse(Files.exists(vanilla.folder()));
        assertFalse(vanilla.clear());
        assertTrue(vanilla.importJar(this.clientJar("assets/minecraft/textures/block/dirt.png")));
        assertTrue(vanilla.has("assets/minecraft/textures/block/dirt.png"));
    }

    @Test
    void aJarWithNothingKeptIsNotACache() throws IOException {
        VanillaAssets vanilla = new VanillaAssets(this.temp.resolve("cache"), "1.21.11");
        assertFalse(vanilla.importJar(this.clientJar()));
        assertFalse(vanilla.isReady());
    }

    @Test
    void aLocalJarIsImportedWithoutDownloading() throws IOException {
        VanillaAssets vanilla = new VanillaAssets(this.temp.resolve("cache"), "1.21.11");
        Files.createDirectories(vanilla.localJar().getParent());
        Files.move(this.clientJar("assets/minecraft/models/block/cube_all.json"), vanilla.localJar());
        assertTrue(vanilla.prepare(false));
        assertTrue(vanilla.has("assets/minecraft/models/block/cube_all.json"));
    }

    // ------------------------------------------------------------------ references

    @Test
    void referencesWithoutNamespaceAreInMinecraft() {
        AssetRef ref = AssetRef.parse("block/stone.png", AssetRef.Kind.TEXTURE);
        assertEquals("assets/minecraft/textures/block/stone.png", ref.assetPath());
        assertEquals("assets/ns/models/item/sword.json", AssetRef.parse("ns:item/sword", AssetRef.Kind.MODEL).assetPath());
        assertNull(AssetRef.parse("a:b:c", AssetRef.Kind.TEXTURE));
    }

    @Test
    void vanillaTexturesThatAreNotMaterialsAreFound() throws IOException {
        // The old check guessed from Material names, so these two were reported missing.
        this.model("ns", "block/grass", """
                {"parent": "block/cube_all", "textures": {
                  "side": "block/grass_block_side_overlay", "bow": "minecraft:item/bow_pulling_0", "all": "#side"}}""");
        ModelReferenceChecker.Report report = this.check(this.vanilla(
                "assets/minecraft/models/block/cube_all.json",
                "assets/minecraft/textures/block/grass_block_side_overlay.png",
                "assets/minecraft/textures/item/bow_pulling_0.png"));
        assertTrue(report.isClean(), () -> report.missingTextures + " " + report.missingModels);
        assertEquals(3, report.checkedReferences);
        assertTrue(report.rewritten.isEmpty());
    }

    @Test
    void missingVanillaReferencesAreReportedWithTheirModels() throws IOException {
        this.model("ns", "a", """
                {"parent": "block/does_not_exist", "textures": {"0": "entity/does_not_exist"}}""");
        this.model("ns", "b", """
                {"textures": {"0": "entity/does_not_exist"}}""");
        ModelReferenceChecker.Report report = this.check(this.vanilla("assets/minecraft/textures/block/stone.png"));
        assertEquals(List.of("ns:a", "ns:b"), List.copyOf(report.missingTextures.get("entity/does_not_exist")));
        assertEquals(List.of("ns:a"), List.copyOf(report.missingModels.get("block/does_not_exist")));
    }

    @Test
    void withoutVanillaMinecraftReferencesAreOnlyUnverified() throws IOException {
        this.model("ns", "a", """
                {"parent": "item/generated", "textures": {"layer0": "item/stick", "layer1": "ns:item/gone"}}""");
        ModelReferenceChecker.Report report = this.check(null);
        assertEquals(List.of("minecraft:item/generated", "minecraft:item/stick"), List.copyOf(report.unverified));
        assertEquals(List.of("ns:item/gone"), List.copyOf(report.missingTextures.keySet()));
    }

    @Test
    void referencesMustMatchTheFileNamesCase() throws IOException {
        // Windows and macOS would find these; the client, reading a zip, does not.
        this.texture("ns", "item/sword");
        this.texture("ns", "item/Shield");
        this.model("ns", "a", """
                {"textures": {"0": "ns:item/Sword", "1": "ns:item/shield", "2": "ns:item/sword"}}""");
        ModelReferenceChecker.Report report = this.check(this.vanilla("assets/minecraft/textures/block/stone.png"));
        assertEquals(Set.of("ns:item/Sword", "ns:item/shield"), report.missingTextures.keySet());
        assertTrue(report.repairs.isEmpty(), () -> report.repairs.toString());
    }

    @Test
    void builtinParentsHaveNoFile() throws IOException {
        this.model("ns", "a", """
                {"parent": "builtin/entity"}""");
        assertTrue(this.check(this.vanilla("assets/minecraft/textures/block/stone.png")).isClean());
    }

    @Test
    void atlasSpritesCountAsTextures() throws IOException {
        this.texture("ns", "real/sword");
        this.file("assets/minecraft/atlases/blocks.json", """
                {"sources": [{"type": "minecraft:single", "resource": "ns:real/sword", "sprite": "ns:renamed/sword"}]}""");
        this.model("ns", "item/sword", """
                {"textures": {"layer0": "ns:renamed/sword"}}""");
        ModelReferenceChecker.Report report = this.check(null);
        assertTrue(report.isClean(), () -> report.missingTextures.toString());
    }

    // ------------------------------------------------------------------ item definitions

    private void item(String namespace, String path, String json) throws IOException {
        this.file("assets/" + namespace + "/items/" + path + ".json", json);
    }

    private JsonObject readItem(String namespace, String path) throws IOException {
        return JsonParser.parseString(Files.readString(
                this.pack().resolve("assets/" + namespace + "/items/" + path + ".json"))).getAsJsonObject();
    }

    @Test
    void itemDefinitionsAreCheckedThroughEveryNestedNode() throws IOException {
        this.model("ns", "item/bow", "{}");
        this.model("ns", "item/bow_pulling", "{}");
        this.item("ns", "bow", """
                {"model": {"type": "minecraft:condition", "property": "minecraft:using_item",
                  "on_false": {"type": "minecraft:model", "model": "ns:item/bow"},
                  "on_true": {"type": "range_dispatch", "property": "minecraft:use_duration", "entries": [
                    {"threshold": 0.5, "model": {"type": "model", "model": "ns:item/bow_pulling"}},
                    {"threshold": 0.9, "model": {"type": "model", "model": "ns:item/bow_gone"}}],
                    "fallback": {"type": "minecraft:special", "base": "item/chest",
                      "model": {"type": "minecraft:chest", "texture": "minecraft:normal"}}}}}""");
        ModelReferenceChecker.Report report = this.check(this.vanilla("assets/minecraft/models/item/chest.json"));
        assertEquals(4, report.checkedReferences);
        assertEquals(List.of("ns:item/bow_gone"), List.copyOf(report.missingModels.keySet()));
        assertEquals(List.of("item ns:bow"), List.copyOf(report.missingModels.get("ns:item/bow_gone")));
    }

    @Test
    void anItemModelInTheOwnNamespaceIsRepaired() throws IOException {
        this.model("ns", "item/ruby", "{}");
        this.item("ns", "ruby", """
                {"model": {"type": "minecraft:model", "model": "item/ruby"}}""");
        ModelReferenceChecker.Report report = this.check(this.vanilla("assets/minecraft/textures/block/stone.png"));
        assertTrue(report.isClean());
        assertEquals("ns:item/ruby", this.readItem("ns", "ruby").getAsJsonObject("model").get("model").getAsString());
    }

    // ------------------------------------------------------------------ texture variables

    private static final String CUBE = """
            {"elements": [{"from": [0, 0, 0], "to": [16, 16, 16], "faces": {
              "north": {"texture": "#side"}, "up": {"texture": "#top"}}}]}""";

    @Test
    void aFaceVariableNothingSetsIsReported() throws IOException {
        this.texture("ns", "block/a");
        this.model("ns", "block/a", CUBE.replace("{\"elements\"", "{\"textures\": {\"side\": \"ns:block/a\"}, \"elements\""));
        ModelReferenceChecker.Report report = this.check(null);
        assertEquals(Map.of("ns:block/a", Set.of("#top")), report.undefinedVariables);
    }

    @Test
    void variablesResolveThroughParentsAndOtherVariables() throws IOException {
        this.texture("ns", "block/a");
        this.model("ns", "block/template", CUBE);
        this.model("ns", "block/a", """
                {"parent": "ns:block/template", "textures": {"all": "ns:block/a", "side": "#all", "top": "#all"}}""");
        this.model("ns", "block/loop", """
                {"parent": "ns:block/template", "textures": {"side": "#top", "top": "#side"}}""");
        ModelReferenceChecker.Report report = this.check(null);
        // The template is left alone: block/a and block/loop fill in its variables.
        assertEquals(Map.of("ns:block/loop", Set.of("#side", "#top")), report.undefinedVariables);
    }

    @Test
    void vanillaParentsAreReadFromTheCache() throws IOException {
        this.texture("ns", "block/a");
        this.model("ns", "block/a", """
                {"parent": "block/cube_column", "textures": {"side": "ns:block/a"}}""");
        VanillaAssets vanilla = new VanillaAssets(this.temp.resolve("cache"), "1.21.11");
        assertTrue(vanilla.importJar(this.clientJar(Map.of("assets/minecraft/models/block/cube_column.json", CUBE))));
        assertEquals(Map.of("ns:block/a", Set.of("#top")), this.check(vanilla).undefinedVariables);
    }

    @Test
    void theVariableToSetIsReportedNotTheFacesOwn() throws IOException {
        // Like vanilla block/cube_column: the faces use #up and #down, which the template points at #end.
        this.texture("ns", "block/a");
        this.model("ns", "block/column", CUBE
                .replace("\"#top\"", "\"#up\"")
                .replace("{\"elements\"", "{\"textures\": {\"up\": \"#end\"}, \"elements\""));
        this.model("ns", "block/a", """
                {"parent": "ns:block/column", "textures": {"side": "ns:block/a"}}""");
        assertEquals(Map.of("ns:block/a", Set.of("#end")), this.check(null).undefinedVariables);
    }

    @Test
    void blockbenchUntexturedFacesAreReportedApart() throws IOException {
        this.texture("ns", "block/a");
        this.model("ns", "block/leaves", """
                {"textures": {"0": "ns:block/a"}, "elements": [{"faces": {
                  "north": {"texture": "#0"}, "south": {"texture": "#missing"}, "up": {"texture": "#top"}}}]}""");
        this.model("ns", "block/bush", """
                {"textures": {"0": "ns:block/a"}, "elements": [{"faces": {"north": {"texture": "#missing"}}}]}""");
        ModelReferenceChecker.Report report = this.check(null);
        assertEquals(List.of("ns:block/bush", "ns:block/leaves"), List.copyOf(report.untexturedFaces));
        // An ordinary undefined variable in the same model is still reported as one.
        assertEquals(Map.of("ns:block/leaves", Set.of("#top")), report.undefinedVariables);
    }

    @Test
    void aChainThatCannotBeReadIsNotJudged() throws IOException {
        this.model("ns", "block/a", """
                {"parent": "block/cube_column", "textures": {"side": "block/stone"}}""");
        assertTrue(this.check(null).undefinedVariables.isEmpty());
    }

    // ------------------------------------------------------------------ repairs

    @Test
    void aTextureInTheModelsOwnNamespaceIsRepaired() throws IOException {
        this.texture("ns", "item/sword");
        this.model("ns", "item/sword", """
                {"textures": {"layer0": "item/sword"}}""");
        ModelReferenceChecker.Report report = this.check(this.vanilla("assets/minecraft/textures/block/stone.png"));
        assertTrue(report.isClean());
        assertEquals("ns:item/sword", this.read("ns", "item/sword").getAsJsonObject("textures").get("layer0").getAsString());
    }

    @Test
    void aVanillaTextureIsNotMovedIntoThePacksNamespace() throws IOException {
        // The client reads "item/stick" as minecraft:item/stick even when the pack has its own ns:item/stick.
        this.texture("ns", "item/stick");
        this.model("ns", "item/a", """
                {"textures": {"layer0": "item/stick"}}""");
        ModelReferenceChecker.Report report = this.check(this.vanilla("assets/minecraft/textures/item/stick.png"));
        assertTrue(report.repairs.isEmpty());
    }

    @Test
    void withoutVanillaAMinecraftReferenceIsNotRepaired() throws IOException {
        // item/stick may be the vanilla stick; without the client's files there is no telling, so it is left alone.
        this.texture("ns", "item/stick");
        this.model("ns", "item/a", """
                {"textures": {"layer0": "item/stick"}}""");
        ModelReferenceChecker.Report report = this.check(null);
        assertTrue(report.repairs.isEmpty(), () -> report.repairs.toString());
        assertEquals(List.of("minecraft:item/stick"), List.copyOf(report.unverified));
        assertEquals("item/stick", this.read("ns", "item/a").getAsJsonObject("textures").get("layer0").getAsString());
    }

    @Test
    void colonAndRepeatedNamespaceMistakesAreRepaired() throws IOException {
        this.texture("ns", "folder/texture");
        this.texture("ns", "plain");
        this.model("ns", "a", """
                {"textures": {"0": "folder:texture", "1": "ns:ns/plain"}}""");
        ModelReferenceChecker.Report report = this.check(null);
        assertTrue(report.isClean(), () -> report.missingTextures.toString());
        JsonObject textures = this.read("ns", "a").getAsJsonObject("textures");
        assertEquals("ns:folder/texture", textures.get("0").getAsString());
        assertEquals("ns:plain", textures.get("1").getAsString());
    }

    @Test
    void aMissingParentInTheOwnNamespaceIsRepaired() throws IOException {
        this.model("ns", "item/base", "{}");
        this.model("ns", "item/child", """
                {"parent": "item/base"}""");
        ModelReferenceChecker.Report report = this.check(this.vanilla("assets/minecraft/textures/block/stone.png"));
        assertTrue(report.isClean());
        assertEquals("ns:item/base", this.read("ns", "item/child").get("parent").getAsString());
    }

    @Test
    void repairedFilesAreWrittenAsUtf8() throws IOException {
        // A resource location cannot hold "é", but the rest of the file can, and must survive the rewrite.
        this.texture("ns", "item/epee");
        this.model("ns", "item/epee", """
                {"textures": {"layer0": "item/epee"}, "name": "<épée>"}""");
        this.check(this.vanilla("assets/minecraft/textures/block/stone.png"));
        String written = Files.readString(this.pack().resolve("assets/ns/models/item/epee.json"), StandardCharsets.UTF_8);
        assertTrue(written.contains("\"ns:item/epee\""), written);
        assertTrue(written.contains("<épée>"), written);
    }

    @Test
    void aBrokenModelIsReportedAndTheRestStillChecked() throws IOException {
        this.model("ns", "broken", "{ not json");
        this.model("ns", "fine", "{}");
        ModelReferenceChecker.Report report = this.check(null);
        assertEquals(1, report.unreadable.size());
        assertEquals(1, report.checkedModels);
    }
}
