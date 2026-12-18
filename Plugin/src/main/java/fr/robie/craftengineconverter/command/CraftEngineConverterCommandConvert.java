package fr.robie.craftengineconverter.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import fr.robie.craftengineconverter.CraftEngineConverter;
import fr.robie.craftengineconverter.api.builder.TimerBuilder;
import fr.robie.craftengineconverter.api.enums.ConverterOption;
import fr.robie.craftengineconverter.api.enums.CraftEngineBlockState;
import fr.robie.craftengineconverter.api.format.Message;
import fr.robie.craftengineconverter.common.CraftEngineConverterPlugin;
import fr.robie.craftengineconverter.common.permission.Permission;
import fr.robie.craftengineconverter.converter.Converter;
import fr.robie.messageflow.formatter.MessageFormatter;
import fr.robie.messageflow.formatter.Placeholder;
import fr.robie.paperdispatch.argument.EnumArgument;
import fr.robie.paperdispatch.command.CommandDispatch;
import fr.robie.paperdispatch.command.CommandResultType;
import fr.robie.paperdispatch.command.SubCommand;
import fr.robie.paperdispatch.flag.Flags;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.concurrent.CompletableFuture;

public class CraftEngineConverterCommandConvert extends SubCommand<CraftEngineConverter> {
    private final MessageFormatter<CraftEngineConverterPlugin, ?> messageFormatter;

    public CraftEngineConverterCommandConvert(CraftEngineConverter plugin) {
        super(plugin, "convert");
        this.messageFormatter = plugin.getMessageFormatter();
        this.setPermission(Permission.COMMAND_CONVERT.asPermission());

        this.addOptionalArgument(Commands.argument("plugin", StringArgumentType.word()).suggests(((context, builder) -> {
            this.plugin.getConverterNames().stream().filter(name -> name.toLowerCase(Locale.ROOT).startsWith(builder.getRemaining())).forEach(builder::suggest);
            return builder.buildFuture();
        })));
        this.addOptionalArgument(Commands.argument("type", new EnumArgument<>(ConverterOption.class)));

        this.addFlag("dryrun");
        this.addFlag("force");
        this.addFlag(Flags.intFlag("threads").defaultTo(1));
    }

    @Override
    protected @NotNull CommandResultType perform(@NotNull CommandDispatch<CraftEngineConverter> commandDispatch) {
        CommandSender sender = commandDispatch.getSender();
        ConverterOption converterOption = commandDispatch.getArgument("type", ConverterOption.class, ConverterOption.ALL);
        int threads = commandDispatch.getFlagValue("threads", Integer.class);
        if (threads < 1) {
            threads = 1;
        } else if (threads > Runtime.getRuntime().availableProcessors()) {
            int availableProcessors = Runtime.getRuntime().availableProcessors();
            threads = availableProcessors;
            this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__THREADS__ERROR_TOO_MANY, sender, Placeholder.of("max", String.valueOf(availableProcessors)));
        }
        Optional<String> optionalPlugin = commandDispatch.getOptionalArgument("plugin", String.class);
        Optional<Player> player = Optional.ofNullable(commandDispatch.getPlayer());
        boolean dryRun = commandDispatch.hasFlag("dryrun");
        int finalThreads = threads;

        // The converters own their busy state. The block-state limits are reset for every plugin at once, so any
        // conversion still running - whichever plugin it is for - must end before a new one starts.
        List<Converter> running = this.plugin.getConverters().stream().filter(Converter::isConverting).toList();
        if (running.isEmpty()) {
            this.start(sender, player, optionalPlugin, converterOption, dryRun, finalThreads);
            return CommandResultType.SUCCESS;
        }
        if (!commandDispatch.hasFlag("force")) {
            this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__ALREADY_RUNNING, sender);
            return CommandResultType.SUCCESS;
        }
        this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__FORCE_STOPPING, sender);
        CompletableFuture.allOf(running.stream().map(Converter::requestStop).toArray(CompletableFuture[]::new))
                .thenRun(() -> this.start(sender, player, optionalPlugin, converterOption, dryRun, finalThreads));
        return CommandResultType.SUCCESS;
    }

    private void start(CommandSender sender, Optional<Player> player, Optional<String> optionalPlugin,
                       ConverterOption converterOption, boolean dryRun, int threads) {
        this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__THREADS__INFO, sender, Placeholder.of("threads", String.valueOf(threads)));
        CraftEngineBlockState.resetAllLimits();
        long startTime = System.currentTimeMillis();
        if (optionalPlugin.isPresent()) {
            String targetPlugin = optionalPlugin.get();
            Optional<Converter> optionalConverter = this.plugin.getConverter(targetPlugin);
            if (optionalConverter.isEmpty()) {
                this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__NOT_SUPPORTED, sender, Placeholder.of("plugin", targetPlugin));
                return;
            }
            this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__START__SINGLE, sender, Placeholder.of("plugin", targetPlugin));
            optionalConverter.get().convert(converterOption, player, dryRun, threads).thenRun(() ->
                    this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__COMPLETE__SINGLE, sender, Placeholder.of("plugin", targetPlugin, "time", TimerBuilder.formatTimeAuto(System.currentTimeMillis() - startTime))));
            return;
        }
        this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__START__ALL, sender);
        Collection<Converter> converters = this.plugin.getConverters();
        CompletableFuture.allOf(converters.stream()
                        .map(converter -> converter.convert(converterOption, player, dryRun, threads))
                        .toArray(CompletableFuture[]::new))
                .thenRun(() -> this.messageFormatter.sendMessage(Message.COMMAND__CONVERTER__COMPLETE__ALL, sender, Placeholder.of("time", TimerBuilder.formatTimeAuto(System.currentTimeMillis() - startTime))));
    }
}
