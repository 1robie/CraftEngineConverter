package fr.robie.craftengineconverter.command;

import fr.robie.craftengineconverter.CraftEngineConverter;
import fr.robie.craftengineconverter.api.format.Message;
import fr.robie.craftengineconverter.common.CraftEngineConverterPlugin;
import fr.robie.craftengineconverter.common.permission.Permission;
import fr.robie.craftengineconverter.utils.vanilla.VanillaAssets;
import fr.robie.messageflow.formatter.MessageFormatter;
import fr.robie.messageflow.formatter.Placeholder;
import fr.robie.messageflow.logger.Logger;
import fr.robie.paperdispatch.command.CommandDispatch;
import fr.robie.paperdispatch.command.CommandResultType;
import fr.robie.paperdispatch.command.SubCommand;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Files;

/**
 * Shows, fetches or deletes the vanilla files converted packs are checked against.
 * <p>
 * A conversion prepares them on its own, so this mostly moves the download out of a conversion: an admin can fetch
 * them up front, see where they are, or fetch them again after changing {@code vanilla-assets.version}.
 * <ul>
 *     <li>no flag: where the files are, or how to get them</li>
 *     <li>{@code --download}: import the local jar or download from Mojang</li>
 *     <li>{@code --clear}: delete the files; with {@code --download}, fetch them again</li>
 * </ul>
 */
public class CraftEngineConverterCommandVanillaAssets extends SubCommand<CraftEngineConverter> {
    private final MessageFormatter<CraftEngineConverterPlugin, ?> messageFormatter;

    public CraftEngineConverterCommandVanillaAssets(CraftEngineConverter plugin) {
        super(plugin, "vanillaassets", "va");
        this.messageFormatter = plugin.getMessageFormatter();
        this.setPermission(Permission.COMMAND_VANILLAASSETS.asPermission());
        this.addFlag("download");
        this.addFlag("clear");
    }

    @Override
    protected @NotNull CommandResultType perform(@NotNull CommandDispatch<CraftEngineConverter> commandDispatch) {
        CommandSender sender = commandDispatch.getSender();
        VanillaAssets vanilla = VanillaAssets.forDataFolder(this.plugin.getDataFolder().toPath());
        if (vanilla == null) {
            this.messageFormatter.sendMessage(Message.COMMAND__VANILLA_ASSETS__NO_VERSION, sender);
            return CommandResultType.SUCCESS;
        }
        Placeholder version = Placeholder.of("version", vanilla.version());

        boolean clear = commandDispatch.hasFlag("clear");
        boolean download = commandDispatch.hasFlag("download");
        if (!clear && !download) {
            this.sendStatus(sender, vanilla);
            return CommandResultType.SUCCESS;
        }

        if (download) this.messageFormatter.sendMessage(Message.COMMAND__VANILLA_ASSETS__DOWNLOADING, sender, version);
        // Off the server thread: clearing waits for a download in progress, and a download takes a while.
        Thread.ofVirtual().name("craftengineconverter-vanilla-assets").start(() -> {
            try {
                if (clear) {
                    boolean deleted = vanilla.clear();
                    if (Files.exists(vanilla.folder())) {
                        this.messageFormatter.sendMessage(Message.COMMAND__VANILLA_ASSETS__CLEAR_FAILED, sender, version);
                        return;
                    }
                    if (deleted) this.messageFormatter.sendMessage(Message.COMMAND__VANILLA_ASSETS__CLEARED, sender, version);
                    else if (!download) this.sendStatus(sender, vanilla);
                }
                if (!download) return;
                if (vanilla.prepare(true)) this.sendStatus(sender, vanilla);
                else this.messageFormatter.sendMessage(Message.COMMAND__VANILLA_ASSETS__FAILED, sender, version);
            } catch (RuntimeException e) {
                Logger.error("Failed to prepare the vanilla files: " + e.getMessage());
                this.messageFormatter.sendMessage(Message.COMMAND__VANILLA_ASSETS__FAILED, sender, version);
            }
        });
        return CommandResultType.SUCCESS;
    }

    private void sendStatus(CommandSender sender, VanillaAssets vanilla) {
        if (vanilla.isReady()) {
            this.messageFormatter.sendMessage(Message.COMMAND__VANILLA_ASSETS__READY, sender, Placeholder.builder()
                    .register("version", vanilla.version())
                    .register("files", String.valueOf(vanilla.fileCount()))
                    .register("folder", vanilla.folder().toString())
                    .build());
        } else {
            this.messageFormatter.sendMessage(Message.COMMAND__VANILLA_ASSETS__MISSING, sender, Placeholder.of(
                    "version", vanilla.version(),
                    "jar", vanilla.localJar().toString()));
        }
    }
}
