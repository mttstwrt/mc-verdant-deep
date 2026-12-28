package dev.syrval.verdantdeep.compat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import dev.architectury.platform.Platform;
import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.Dials;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.stream.StreamSupport;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** Operator controls for the live dials. Save, reload and reset apply to them together. */
public final class DialCommand {
    private static final String FILE = "config/" + DialsFile.NAME;

    private DialCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Operators only, as the rest of /abyss.
        dispatcher.register(Commands.literal("abyss").requires(source -> source.hasPermission(2))
                .then(Commands.literal("dial")
                        .executes(context -> show(context.getSource()))
                        .then(Commands.literal("save").executes(context -> save(context.getSource())))
                        .then(Commands.literal("reload").executes(context -> reload(context.getSource())))
                        .then(Commands.literal("reset").executes(context -> turn(context.getSource(), d -> Dials.NEUTRAL, "; the file is unchanged")))
                        .then(Commands.literal("shelter")
                                .executes(context -> show(context.getSource()))
                                .then(Commands.argument("value", FloatArgumentType.floatArg(0, Dials.MOST))
                                        .executes(context -> turn(context.getSource(),
                                                d -> d.withLive(d.beehives(), d.spiderNests(), FloatArgumentType.getFloat(context, "value")), "; not saved yet"))))
                        .then(Commands.literal("beehives")
                                .executes(context -> show(context.getSource()))
                                .then(Commands.argument("value", FloatArgumentType.floatArg(0, Dials.MOST))
                                        .executes(context -> turn(context.getSource(),
                                                d -> d.withLive(FloatArgumentType.getFloat(context, "value"), d.spiderNests()), "; not saved yet"))))
                        .then(Commands.literal("spider_nests")
                                .executes(context -> show(context.getSource()))
                                .then(Commands.argument("value", FloatArgumentType.floatArg(0, Dials.MOST))
                                        .executes(context -> turn(context.getSource(),
                                                d -> d.withLive(d.beehives(), FloatArgumentType.getFloat(context, "value")), "; not saved yet"))))));
    }

    private static List<LiveDials> all(CommandSourceStack source) {
        return StreamSupport.stream(source.getServer().getAllLevels().spliterator(), false).flatMap(level -> LiveDials.of(level).stream()).toList();
    }

    // Every level is turned together, so the first speaks for all.
    private static Optional<Dials> current(CommandSourceStack source) {
        Optional<Dials> dial = all(source).stream().findFirst().map(LiveDials::dials);
        if (dial.isEmpty()) {
            source.sendFailure(Component.literal("No level here has holes"));
        }
        return dial;
    }

    private static String describe(Dials dials) {
        return "beehives = " + dials.beehives() + ", spider_nests = " + dials.spiderNests() + ", shelter = " + dials.shelter();
    }

    private static int show(CommandSourceStack source) {
        Optional<Dials> dial = current(source);
        dial.ifPresent(value -> source.sendSuccess(
                () -> Component.literal(describe(value) + " (0 is none, 1 is as the mod ships). The other dials are read from " + FILE + " when a world loads"), false));
        return dial.isPresent() ? 1 : 0;
    }

    private static int turn(CommandSourceStack source, UnaryOperator<Dials> change, String note) {
        Optional<Dials> desired = current(source).map(change);
        if (desired.isEmpty()) {
            return 0;
        }
        Dials value = desired.get();
        for (LiveDials live : all(source)) {
            var turned = live.turn(value);
            if (turned.isError()) {
                String why = turned.error().orElseThrow().message();
                VerdantDeep.LOGGER.error("Invalid dials {}: {}", describe(value), why);
                source.sendFailure(Component.literal("Invalid dials " + describe(value) + ": " + why));
                return 0;
            }
        }
        for (var level : source.getServer().getAllLevels()) {
            HazeSurvey survey = ((HazeSurvey.Holder) level).verdantDeep$survey();
            if (survey != null) {
                survey.retune();
            }
        }
        VerdantDeep.LOGGER.info("Live dials: {}", describe(value));
        source.sendSuccess(() -> Component.literal(describe(value) + " (shelter changes now, nests and hives in new chunks)" + note), true);
        return 1;
    }

    private static int save(CommandSourceStack source) {
        Optional<Dials> dial = current(source);
        if (dial.isEmpty()) {
            return 0;
        }
        if (!DialsFile.saveLive(Platform.getConfigFolder(), dial.get())) {
            source.sendFailure(Component.literal("Could not write " + FILE + "; see the log"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Saved " + describe(dial.get()) + " to " + FILE), true);
        return 1;
    }

    private static int reload(CommandSourceStack source) {
        Optional<Dials> dial = DialsFile.readLive(Platform.getConfigFolder());
        if (dial.isEmpty()) {
            source.sendFailure(Component.literal("Could not read " + FILE + "; see the log. Nothing is changed"));
            return 0;
        }
        return turn(source, d -> dial.get(), ", as in " + FILE);
    }
}
