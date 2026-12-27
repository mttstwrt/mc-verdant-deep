package dev.syrval.verdantdeep.compat;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import dev.architectury.platform.Platform;
import dev.syrval.verdantdeep.VerdantDeep;
import dev.syrval.verdantdeep.ravine.Dials;
import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/**
 * {@code /abyss dial}: the dial that can be turned while the world runs, {@code beehives} (see {@link LiveDials}). With a value it
 * is set at once in every level with holes, for the chunks made from then on. {@code save} writes it to the config file,
 * {@code reload} reads it from there again and {@code reset} goes back to 1 without touching the file. Runs on the server thread.
 */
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
                        .then(Commands.literal("reset").executes(context -> turn(context.getSource(), 1, "; the file is unchanged")))
                        .then(Commands.literal("beehives")
                                .executes(context -> show(context.getSource()))
                                .then(Commands.argument("value", FloatArgumentType.floatArg(0, Dials.MOST))
                                        .executes(context -> turn(context.getSource(), FloatArgumentType.getFloat(context, "value"), "; not saved yet"))))));
    }

    private static List<LiveDials> all(CommandSourceStack source) {
        return StreamSupport.stream(source.getServer().getAllLevels().spliterator(), false).flatMap(level -> LiveDials.of(level).stream()).toList();
    }

    // Every level is turned together, so the first speaks for all.
    private static Optional<Float> current(CommandSourceStack source) {
        Optional<Float> dial = all(source).stream().findFirst().map(live -> live.dials().beehives());
        if (dial.isEmpty()) {
            source.sendFailure(Component.literal("No level here has holes"));
        }
        return dial;
    }

    private static int show(CommandSourceStack source) {
        Optional<Float> dial = current(source);
        dial.ifPresent(value -> source.sendSuccess(
                () -> Component.literal("beehives = " + value + " (0 is none, 1 is as the mod ships). The other dials are read from " + FILE + " when a world loads"), false));
        return dial.isPresent() ? 1 : 0;
    }

    private static int turn(CommandSourceStack source, float value, String note) {
        if (current(source).isEmpty()) {
            return 0;
        }
        for (LiveDials live : all(source)) {
            var turned = live.turnBeehives(value);
            if (turned.isError()) {
                String why = turned.error().orElseThrow().message();
                VerdantDeep.LOGGER.error("Dial beehives {} gives settings that do not hold: {}", value, why);
                source.sendFailure(Component.literal("beehives cannot be " + value + ": " + why));
                return 0;
            }
        }
        VerdantDeep.LOGGER.info("Dial beehives turned to {}", value);
        source.sendSuccess(() -> Component.literal("beehives = " + value + " for chunks made from now on" + note), true);
        return 1;
    }

    private static int save(CommandSourceStack source) {
        Optional<Float> dial = current(source);
        if (dial.isEmpty()) {
            return 0;
        }
        if (!DialsFile.saveBeehives(Platform.getConfigFolder(), dial.get())) {
            source.sendFailure(Component.literal("Could not write " + FILE + "; see the log"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Saved beehives = " + dial.get() + " to " + FILE), true);
        return 1;
    }

    private static int reload(CommandSourceStack source) {
        Optional<Float> dial = DialsFile.readBeehives(Platform.getConfigFolder());
        if (dial.isEmpty()) {
            source.sendFailure(Component.literal("Could not read " + FILE + "; see the log. Nothing is changed"));
            return 0;
        }
        return turn(source, dial.get(), ", as in " + FILE);
    }
}
