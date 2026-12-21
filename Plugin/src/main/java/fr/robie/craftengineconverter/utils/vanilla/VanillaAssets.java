package fr.robie.craftengineconverter.utils.vanilla;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.craftengineconverter.api.configuration.Keys;
import fr.robie.craftengineconverter.api.utils.MinecraftVersion;
import fr.robie.messageflow.logger.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The models and textures of the vanilla client, for the Minecraft version the converted pack targets.
 * <p>
 * A converted pack leans on the client for everything it does not ship: {@code block/cube_all} as a parent,
 * {@code block/grass_block_side_overlay} as a texture. Checking those references needs the client's own files, so
 * this keeps the folders that matter out of the client jar Mojang publishes, in {@code cache/vanilla/<version>}.
 * <p>
 * The jar is read once, as it downloads: the SHA-1 is computed on the same stream and only the kept folders are
 * written, so the 30 MB jar itself is never stored. Files land in a temporary folder that is moved into place only
 * after the checksum matches and a completion marker is written, so a crash halfway never leaves a cache that looks
 * finished.
 * <p>
 * A server without internet access can drop the client jar at {@code cache/vanilla/<version>.jar}; it is imported
 * the same way, without a download.
 */
public final class VanillaAssets {

    private static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    static final List<String> KEPT_FOLDERS = List.of(
            "assets/minecraft/textures/",
            "assets/minecraft/models/",
            "assets/minecraft/items/",
            "assets/minecraft/atlases/"
    );
    private static final String VERSION_FILE = "version.json";
    /** Bump the number when {@link #KEPT_FOLDERS} changes, so existing caches are rebuilt. */
    private static final String COMPLETE_MARKER = ".complete-1";

    /** One instance per cache folder, so two callers never extract into the same temporary folder at once. */
    private static final Map<Path, VanillaAssets> INSTANCES = new ConcurrentHashMap<>();

    private final Path folder;
    private final Path localJar;
    private final String version;
    private final Map<String, Boolean> lookups = new ConcurrentHashMap<>();
    private volatile boolean ready;

    /**
     * @param cacheFolder the folder holding every version's cache, normally {@code <dataFolder>/cache/vanilla}
     * @param version     a Minecraft version id as Mojang lists it, such as {@code 1.21.11} or {@code 26.1}
     */
    public VanillaAssets(@NotNull Path cacheFolder, @NotNull String version) {
        this.folder = cacheFolder.resolve(version);
        this.localJar = cacheFolder.resolve(version + ".jar");
        this.version = version;
        this.ready = Files.exists(this.folder.resolve(COMPLETE_MARKER));
    }

    /**
     * The shared instance for the version the plugin targets, cached in {@code <dataFolder>/cache/vanilla}.
     *
     * @return the instance, or null when no version is known (no server and nothing configured)
     */
    @Nullable
    public static VanillaAssets forDataFolder(@NotNull Path dataFolder) {
        String version = targetVersion();
        if (version == null) return null;
        Path cacheFolder = dataFolder.resolve("cache").resolve("vanilla").toAbsolutePath().normalize();
        return INSTANCES.computeIfAbsent(cacheFolder.resolve(version), key -> new VanillaAssets(cacheFolder, version));
    }

    /** {@code vanilla-assets.version}, else the server's version, or null without either. */
    @Nullable
    public static String targetVersion() {
        String configured = Configuration.get(Keys.VANILLA_ASSETS_VERSION);
        if (configured != null && !configured.isBlank() && !configured.equalsIgnoreCase("auto")) {
            return configured.trim();
        }
        String version = MinecraftVersion.getCurrentVersion().toString();
        return version.startsWith("0.") ? null : version;
    }

    public boolean isReady() {
        return this.ready;
    }

    @NotNull
    public String version() {
        return this.version;
    }

    @NotNull
    public Path folder() {
        return this.folder;
    }

    /** Where a client jar can be dropped to be imported instead of downloaded. */
    @NotNull
    public Path localJar() {
        return this.localJar;
    }

    /**
     * @param assetPath a path as it is inside the jar, such as {@code assets/minecraft/textures/block/stone.png}
     * @return true if the client has this file; always false before the cache is ready
     */
    public boolean has(@NotNull String assetPath) {
        if (!this.ready || assetPath.contains("..")) return false;
        return this.lookups.computeIfAbsent(assetPath, path -> Files.isRegularFile(this.folder.resolve(path)));
    }

    /**
     * @param assetPath a path as it is inside the jar
     * @return the cached file, or null when the client does not have it
     */
    @Nullable
    public Path file(@NotNull String assetPath) {
        return this.has(assetPath) ? this.folder.resolve(assetPath) : null;
    }

    /**
     * Makes the cache ready if it can: imports {@link #localJar()} when it is there, else downloads the client jar.
     * <b>Blocks</b> for the download, so it must run off the server thread.
     *
     * @param mayDownload false to only import a local jar
     * @return true if the cache is ready afterwards
     */
    public synchronized boolean prepare(boolean mayDownload) {
        if (this.ready) return true;
        if (Files.isRegularFile(this.localJar)) {
            if (this.importJar(this.localJar)) return true;
        }
        return mayDownload && this.download();
    }

    /**
     * Builds the cache from a client jar already on disk. The checksum is not checked: there is nothing to check it
     * against without reaching Mojang, and the file was put there on purpose.
     */
    public synchronized boolean importJar(@NotNull Path jar) {
        if (this.ready) return true;
        Logger.info("Importing the vanilla models and textures of Minecraft " + this.version + " from " + jar);
        try (InputStream in = Files.newInputStream(jar)) {
            return this.install(in, null, null);
        } catch (IOException | RuntimeException e) {
            Logger.warn("Could not read the client jar " + jar + ": " + e.getMessage());
            return false;
        }
    }

    /** Downloads the client jar from Mojang and keeps the folders this plugin reads. */
    public synchronized boolean download() {
        if (this.ready) return true;
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(20))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        try {
            String versionUrl = null;
            for (JsonElement element : getJson(client, MANIFEST).getAsJsonArray("versions")) {
                JsonObject entry = element.getAsJsonObject();
                if (this.version.equals(entry.get("id").getAsString())) {
                    versionUrl = entry.get("url").getAsString();
                    break;
                }
            }
            if (versionUrl == null) {
                Logger.warn("Mojang does not list the Minecraft version " + this.version
                        + ", so vanilla models and textures cannot be checked. Set vanilla-assets.version to a"
                        + " released version.");
                return false;
            }

            JsonObject clientDownload = getJson(client, versionUrl).getAsJsonObject("downloads").getAsJsonObject("client");
            String jarUrl = clientDownload.get("url").getAsString();
            String expectedSha1 = clientDownload.get("sha1").getAsString();

            Logger.info("Downloading the vanilla models and textures of Minecraft " + this.version + " from Mojang...");
            HttpRequest request = HttpRequest.newBuilder(URI.create(jarUrl)).timeout(Duration.ofMinutes(5)).GET().build();
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                Logger.warn("Could not download the Minecraft " + this.version + " client: HTTP " + response.statusCode());
                return false;
            }
            try (InputStream body = response.body()) {
                return this.install(body, MessageDigest.getInstance("SHA-1"), expectedSha1);
            }
        } catch (IOException | NoSuchAlgorithmException | RuntimeException e) {
            Logger.warn("Could not download the Minecraft " + this.version + " client: " + e.getMessage()
                    + ". You can drop the client jar at " + this.localJar + " instead.");
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            client.close();
        }
    }

    /**
     * Extracts the kept folders of a jar stream into a temporary folder and moves it into place.
     *
     * @param digest       computes the checksum while reading, or null to skip the check
     * @param expectedSha1 the checksum the jar must have when {@code digest} is set
     */
    private boolean install(@NotNull InputStream jar, @Nullable MessageDigest digest, @Nullable String expectedSha1) throws IOException {
        Path temporary = this.folder.resolveSibling(this.version + ".download");
        try {
            deleteRecursively(temporary);
            Files.createDirectories(temporary);

            InputStream source = digest == null ? jar : new DigestInputStream(jar, digest);
            int kept = 0;
            try (ZipInputStream zip = new ZipInputStream(source)) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\', '/');
                    if (entry.isDirectory() || !isKept(name)) continue;
                    Path target = temporary.resolve(name).normalize();
                    if (!target.startsWith(temporary)) continue;
                    Files.createDirectories(target.getParent());
                    Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
                    if (!name.equals(VERSION_FILE)) kept++;
                }
                // The digest only sees what was read; drain the rest of the jar so the checksum covers all of it.
                source.transferTo(OutputStream.nullOutputStream());
            }

            String sha1 = digest == null ? "unchecked" : HexFormat.of().formatHex(digest.digest());
            if (digest != null && !sha1.equalsIgnoreCase(expectedSha1)) {
                Logger.warn("The downloaded Minecraft " + this.version + " client does not match its checksum"
                        + " (expected " + expectedSha1 + ", got " + sha1 + "), it was discarded");
                return false;
            }
            if (kept == 0) {
                Logger.warn("The Minecraft " + this.version + " client jar holds no models or textures, it was discarded");
                return false;
            }

            Files.writeString(temporary.resolve(COMPLETE_MARKER), sha1, StandardCharsets.UTF_8);
            deleteRecursively(this.folder);
            Files.createDirectories(this.folder.getParent());
            Files.move(temporary, this.folder, StandardCopyOption.REPLACE_EXISTING);
            this.lookups.clear();
            this.ready = true;
            Logger.info("The vanilla models and textures of Minecraft " + this.version + " are ready (" + kept + " files)");
            return true;
        } finally {
            try {
                deleteRecursively(temporary);
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * Deletes the cache of this version, so the next {@link #prepare} imports or downloads it again.
     *
     * @return true if there was a cache to delete
     */
    public synchronized boolean clear() {
        boolean existed = Files.exists(this.folder);
        try {
            this.ready = false;
            this.lookups.clear();
            deleteRecursively(this.folder);
            return existed;
        } catch (IOException e) {
            Logger.warn("Could not delete the vanilla files in " + this.folder + ": " + e.getMessage());
            return false;
        }
    }

    /** How many files the cache holds, for status messages. */
    public long fileCount() {
        if (!this.ready) return 0;
        try (Stream<Path> files = Files.walk(this.folder)) {
            return files.filter(Files::isRegularFile).count() - 1; // the completion marker
        } catch (IOException e) {
            return 0;
        }
    }

    static boolean isKept(@NotNull String name) {
        if (name.contains("..")) return false;
        if (name.equals(VERSION_FILE)) return true;
        for (String prefix : KEPT_FOLDERS) {
            if (name.startsWith(prefix)) return true;
        }
        return false;
    }

    private static JsonObject getJson(HttpClient client, String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).GET().build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode() + " for " + url);
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    private static void deleteRecursively(@NotNull Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (Stream<Path> stream = Files.walk(path)) {
            for (Path child : stream.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(child);
        }
    }
}
