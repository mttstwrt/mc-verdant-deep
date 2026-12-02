package dev.syrval.verdantdeep.basilisk;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.architectury.platform.Platform;
import dev.syrval.verdantdeep.basilisk.BasiliskTuning.Dial;
import dev.syrval.verdantdeep.basilisk.entity.Basilisk;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskSenses;
import dev.syrval.verdantdeep.basilisk.entity.ai.BasiliskTactics;
import dev.syrval.verdantdeep.basilisk.entity.ai.NoticeRules.Sense;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /abyss basilisk}: the basilisk's tuning, live. With no more it lists every value; with a name it shows that one, and
 * with a value as well sets it at once for every basilisk. {@code save} writes the values to the config file, {@code reload}
 * reads the file again and {@code reset} goes back to what the mod ships without touching the file. {@code inspect} tells what
 * the nearest basilisk is hunting and how it fights. Runs on the server thread.
 */
public final class BasiliskTuningCommand {
    private static final double INSPECT_RANGE = 128.0D;

    private BasiliskTuningCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Operators only, as the rest of /abyss.
        dispatcher.register(Commands.literal("abyss").requires(source -> source.hasPermission(2))
                .then(Commands.literal("basilisk")
                        .executes(context -> list(context.getSource()))
                        .then(Commands.literal("save").executes(context -> save(context.getSource())))
                        .then(Commands.literal("reload").executes(context -> reload(context.getSource())))
                        .then(Commands.literal("reset").executes(context -> reset(context.getSource())))
                        .then(Commands.literal("inspect").executes(context -> inspect(context.getSource())))
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests((context, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(Dial.values()).map(dial -> dial.key), builder))
                                .executes(context -> show(context))
                                .then(Commands.argument("value", DoubleArgumentType.doubleArg())
                                        .executes(context -> set(context))))));
    }

    private static int list(CommandSourceStack source) {
        BasiliskTuning tuning = BasiliskTuning.get();
        for (Dial dial : Dial.values()) {
            source.sendSuccess(() -> Component.literal(describe(tuning, dial)), false);
        }
        return 1;
    }

    private static int show(CommandContext<CommandSourceStack> context) {
        Optional<Dial> dial = dialOf(context);
        if (dial.isEmpty()) {
            return 0;
        }
        String line = describe(BasiliskTuning.get(), dial.get()) + " - " + dial.get().about;
        context.getSource().sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> context) {
        Optional<Dial> dial = dialOf(context);
        if (dial.isEmpty()) {
            return 0;
        }
        double value = DoubleArgumentType.getDouble(context, "value");
        BasiliskTuning tuning = BasiliskTuning.get().with(dial.get(), value);
        BasiliskTuning.set(tuning);
        String clamped = tuning.get(dial.get()) != value ? " (clamped to " + dial.get().least + " to " + dial.get().most + ")" : "";
        context.getSource().sendSuccess(() -> Component.literal(describe(tuning, dial.get()) + clamped + "; not saved yet"), true);
        return 1;
    }

    private static int save(CommandSourceStack source) {
        if (!BasiliskTuning.save(Platform.getConfigFolder())) {
            source.sendFailure(Component.literal("Could not write config/" + BasiliskTuning.FILE + "; see the log"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Saved to config/" + BasiliskTuning.FILE), true);
        return 1;
    }

    private static int reload(CommandSourceStack source) {
        BasiliskTuning.load(Platform.getConfigFolder());
        source.sendSuccess(() -> Component.literal("Read config/" + BasiliskTuning.FILE + ": " + BasiliskTuning.get().turned()), true);
        return 1;
    }

    private static int reset(CommandSourceStack source) {
        BasiliskTuning.set(BasiliskTuning.SHIPPED);
        source.sendSuccess(() -> Component.literal("Back to the shipped values; the file is unchanged"), true);
        return 1;
    }

    /** The nearest basilisk within INSPECT_RANGE: where it stands, whom it stalks and how it knows, and its attack. */
    private static int inspect(CommandSourceStack source) {
        Vec3 from = source.getPosition();
        Basilisk basilisk = source.getLevel().getEntitiesOfClass(Basilisk.class, AABB.ofSize(from, 2 * INSPECT_RANGE, 2 * INSPECT_RANGE, 2 * INSPECT_RANGE))
                .stream().min(Comparator.comparingDouble(b -> b.distanceToSqr(from))).orElse(null);
        if (basilisk == null) {
            source.sendFailure(Component.literal("No basilisk within " + (int) INSPECT_RANGE + " blocks"));
            return 0;
        }
        BasiliskSenses senses = basilisk.senses();
        List<String> lines = new ArrayList<>();
        lines.add(String.format("Basilisk %d, size %.2f, at %.1f %.1f %.1f, %s, %s", basilisk.getId(), basilisk.getBasiliskScale(),
                basilisk.getX(), basilisk.getY(), basilisk.getZ(), basilisk.isAsleep() ? "asleep" : "awake",
                senses.disc().map(disc -> "on disc " + disc.index() + " of the hole at " + (int) disc.holeX() + " " + (int) disc.holeZ())
                        .orElse("on no disc")));
        LivingEntity target = basilisk.getTarget();
        if (target == null) {
            lines.add("Stalking: nobody");
        } else {
            Vec3 known = senses.lastKnown();
            int quiet = senses.unperceivedTicks();
            lines.add(String.format("Stalking: %s at %.1f blocks, noticed by %s; last %s %.1f s ago%s", target.getName().getString(),
                    basilisk.distanceTo(target), describe(senses.huntBegunBy()), describe(senses.perceivedBy()), quiet / 20.0D,
                    known == null ? "" : String.format(" at %.1f %.1f %.1f", known.x, known.y, known.z)));
        }
        BasiliskTactics tactics = basilisk.tactics();
        lines.add(String.format("Attack: %s, phase %s, burst %s, next burst %s", basilisk.attackGoal().step(), basilisk.getPhase(),
                basilisk.attackGoal().burst(), tactics.burstDue() ? "due" : String.format("in %.1f s", tactics.ticksToBurst() / 20.0D)));
        for (String line : lines) source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static String describe(Sense sense) {
        return switch (sense) {
            case SIGHT -> "sight";
            case SOUND -> "sound";
            case HURT -> "being hit";
            case NONE -> "being set by something else";
        };
    }

    private static Optional<Dial> dialOf(CommandContext<CommandSourceStack> context) {
        String name = StringArgumentType.getString(context, "name");
        Optional<Dial> dial = Dial.byKey(name);
        if (dial.isEmpty()) {
            context.getSource().sendFailure(Component.literal("No basilisk value " + name));
        }
        return dial;
    }

    private static String describe(BasiliskTuning tuning, Dial dial) {
        double value = tuning.get(dial);
        return dial.key + " = " + value + (value != dial.shipped ? " (ships " + dial.shipped + ")" : "");
    }
}
