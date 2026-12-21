package fr.robie.craftengineconverter.utils;

import fr.robie.craftengineconverter.api.configuration.Configuration;
import fr.robie.craftengineconverter.api.configuration.Keys;
import fr.robie.craftengineconverter.api.manager.FileCacheManager;
import fr.robie.craftengineconverter.api.progress.BukkitProgressBar;
import fr.robie.craftengineconverter.api.utils.MinecraftVersion;
import fr.robie.craftengineconverter.common.CraftEngineConverterPlugin;
import fr.robie.craftengineconverter.utils.validation.AtlasSprites;
import fr.robie.craftengineconverter.utils.validation.ModelReferenceChecker;
import fr.robie.craftengineconverter.utils.vanilla.VanillaAssets;
import fr.robie.messageflow.logger.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Checks the models of a converted pack once it is written: every parent and texture they name must exist in the
 * pack, in one of its atlases, or in the vanilla client. References that are close to a real file are repaired;
 * the rest are reported once each, with the models that use them.
 * <p>
 * The vanilla files come from {@link VanillaAssets}, for the server's Minecraft version unless
 * {@code vanilla-assets.version} says otherwise.
 */
public class JsonFileValidator {
    /** How many model names a missing reference lists before it says "and N more". */
    private static final int LISTED_MODELS = 5;

    private final CraftEngineConverterPlugin plugin;
    private final File outputPackFile;
    private final Optional<Player> optionalPlayer;

    public JsonFileValidator(CraftEngineConverterPlugin plugin, File outputPackFile, Optional<Player> optionalPlayer) {
        this.plugin = plugin;
        this.outputPackFile = outputPackFile;
        this.optionalPlayer = optionalPlayer;
    }

    public void validateAllJsonFiles() {
        BukkitProgressBar progressBar = null;
        try {
            VanillaAssets vanilla = this.prepareVanilla();
            ModelReferenceChecker checker = new ModelReferenceChecker(
                    this.outputPackFile.toPath(), vanilla, AtlasSprites.read(this.outputPackFile));

            List<ModelReferenceChecker.ModelFile> models = checker.collectModels();
            BukkitProgressBar.Builder builder = new BukkitProgressBar.Builder(models.size());
            if (this.optionalPlayer.isPresent()) {
                builder.player(this.optionalPlayer.get());
                builder.showBar(false);
            }
            progressBar = builder.prefix("Validating JSON files :").build(this.plugin);
            progressBar.start();

            BukkitProgressBar bar = progressBar;
            ModelReferenceChecker.Report report = checker.checkAll(models, bar::increment,
                    path -> FileCacheManager.getJsonCache().invalidateCache(path));
            log(report, vanilla);
        } catch (Exception e) {
            Logger.error("An error occurred during JSON validation: " + e.getMessage());
        } finally {
            if (progressBar != null) progressBar.stop();
        }
    }

    /**
     * The vanilla files, or null when they cannot be had. Never downloads on the server thread: there it only imports
     * a local jar, and starts the download in the background for the next conversion.
     */
    @Nullable
    private VanillaAssets prepareVanilla() {
        String version = targetVersion();
        if (version == null) return null;
        VanillaAssets vanilla = new VanillaAssets(this.plugin.getDataFolder().toPath().resolve("cache").resolve("vanilla"), version);
        if (vanilla.isReady()) return vanilla;

        boolean mayDownload = Configuration.get(Keys.VANILLA_ASSETS_DOWNLOAD);
        if (mayDownload && Bukkit.isPrimaryThread()) {
            if (vanilla.prepare(false)) return vanilla;
            Logger.info("The vanilla files of Minecraft " + version + " are downloading in the background;"
                    + " vanilla references are checked from the next conversion on.");
            Thread.ofVirtual().name("craftengineconverter-vanilla-assets").start(() -> vanilla.prepare(true));
            return null;
        }
        return vanilla.prepare(mayDownload) ? vanilla : null;
    }

    /** The configured version, else the server's, or null without either. */
    @Nullable
    private static String targetVersion() {
        String configured = Configuration.get(Keys.VANILLA_ASSETS_VERSION);
        if (configured != null && !configured.isBlank() && !configured.equalsIgnoreCase("auto")) {
            return configured.trim();
        }
        MinecraftVersion current = MinecraftVersion.getCurrentVersion();
        String version = current.toString();
        return version.startsWith("0.") ? null : version;
    }

    private static void log(@NotNull ModelReferenceChecker.Report report, @Nullable VanillaAssets vanilla) {
        for (ModelReferenceChecker.Repair repair : report.repairs) {
            Logger.debug("Repaired " + repair.key() + " '" + repair.from() + "' -> '" + repair.to() + "' in " + repair.model());
        }
        for (Map.Entry<Path, String> entry : report.unreadable.entrySet()) {
            Logger.warn("Could not check the model " + entry.getKey() + ": " + entry.getValue());
        }
        logMissing("model", report.missingModels);
        logMissing("texture", report.missingTextures);
        for (Map.Entry<String, Set<String>> entry : report.undefinedVariables.entrySet()) {
            Logger.warn("Model " + entry.getKey() + " uses texture variables nothing defines, which render as the"
                    + " missing texture: " + String.join(", ", entry.getValue()));
        }

        StringBuilder summary = new StringBuilder("Checked ")
                .append(report.checkedReferences).append(" references in ").append(report.checkedModels).append(" models and item definitions: ")
                .append(report.repairs.size()).append(" repaired in ").append(report.rewritten.size()).append(" files, ")
                .append(report.missingModels.size() + report.missingTextures.size()).append(" missing, ")
                .append(report.undefinedVariables.size()).append(" models with undefined texture variables");
        if (vanilla != null) {
            summary.append(" (vanilla files of Minecraft ").append(vanilla.version()).append(")");
        } else if (!report.unverified.isEmpty()) {
            summary.append("; ").append(report.unverified.size())
                    .append(" references to vanilla files were not checked because the vanilla files are not available");
        }
        if (report.isClean()) Logger.info(summary.toString());
        else Logger.warn(summary.toString());
    }

    private static void logMissing(@NotNull String what, @NotNull Map<String, Set<String>> missing) {
        for (Map.Entry<String, Set<String>> entry : missing.entrySet()) {
            Set<String> models = entry.getValue();
            String listed = String.join(", ", models.stream().limit(LISTED_MODELS).toList());
            if (models.size() > LISTED_MODELS) listed += " and " + (models.size() - LISTED_MODELS) + " more";
            Logger.warn("Missing " + what + " '" + entry.getKey() + "', used by " + models.size()
                    + (models.size() == 1 ? " file: " : " files: ") + listed);
        }
    }
}
