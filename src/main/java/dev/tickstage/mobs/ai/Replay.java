package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.Brain.*;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;

/** Replay recorded observations without Bukkit. See docs/replay.md for the line format. */
public final class Replay {
    private Replay() {}

    public static void main(String[] args) throws IOException {
        if (args.length != 1) throw new IllegalArgumentException("Usage: Replay <scene.txt>");
        run(Files.readAllLines(Path.of(args[0])), System.out);
    }

    static void run(List<String> lines, PrintStream out) {
        Policy policy = null;
        Brain brain = null;
        Weights weights = Weights.DEFAULT;
        int steps = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).split("#", 2)[0].strip();
            if (line.isEmpty()) continue;
            String[] cols = line.split("\\s+");
            try {
                if (brain == null) {
                    require(cols.length == 9 && cols[0].equals("policy"),
                            "Expected policy sight leash grace reach keepDistance castRange decay switchRatio");
                    policy = new Policy(number(cols[1]), number(cols[2]), Integer.parseInt(cols[3]),
                            number(cols[4]), number(cols[5]), number(cols[6]), false, false,
                            number(cols[7]), number(cols[8]));
                    brain = new Brain(policy.threatDecay());
                    continue;
                }
                switch (cols[0]) {
                    case "weights" -> {
                        require(cols.length == 6, "Expected weights melee cast approach retreat wait");
                        weights = new Weights(number(cols[1]), number(cols[2]), number(cols[3]),
                                number(cols[4]), number(cols[5]));
                    }
                    case "damage" -> {
                        require(cols.length == 4, "Expected damage tick uuid amount");
                        brain.damage(Long.parseLong(cols[1]), UUID.fromString(cols[2]), number(cols[3]));
                    }
                    case "step" -> {
                        require(cols.length >= 8, "Expected step tick homeDistance meleeReady castReady state action target [uuid:distance:visible ...]");
                        var seen = new ArrayList<Seen>();
                        var ids = new HashSet<UUID>();
                        for (int j = 8; j < cols.length; j++) {
                            String[] actor = cols[j].split(":", -1);
                            require(actor.length == 3, "Expected uuid:distance:visible");
                            UUID id = UUID.fromString(actor[0]);
                            require(ids.add(id), "Duplicate observation " + id);
                            seen.add(new Seen(id, number(actor[1]), flag(actor[2])));
                        }
                        var current = new Policy(policy.aggroRadius(), policy.leashRadius(), policy.loseSightTicks(),
                                policy.meleeReach(), policy.keepDistance(), policy.castRange(), flag(cols[3]),
                                flag(cols[4]), policy.threatDecay(), policy.switchRatio());
                        var decision = brain.step(Long.parseLong(cols[1]), number(cols[2]), seen, current, weights);
                        String target = decision.target() == null ? "-" : decision.target().toString();
                        out.println("tick=" + cols[1] + " state=" + brain.state() + " action=" + decision.action()
                                + " target=" + target + " threat=" + new TreeMap<>(brain.threat()) + " trace=" + decision.trace());
                        check("state", cols[5], brain.state().name());
                        check("action", cols[6], decision.action().name());
                        check("target", cols[7], target);
                        steps++;
                    }
                    default -> throw new IllegalArgumentException("Unknown record " + cols[0]);
                }
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("line " + (i + 1) + ": " + error.getMessage(), error);
            }
        }
        require(steps > 0, "A scene must include at least one step");
    }

    private static void check(String name, String expected, String actual) {
        require(expected.equals("*") || expected.equals(actual),
                name + " expected " + expected + ", got " + actual);
    }

    private static boolean flag(String value) {
        return switch (value) {
            case "1" -> true;
            case "0" -> false;
            default -> throw new IllegalArgumentException("Expected 0 or 1, got " + value);
        };
    }

    private static double number(String text) { return Double.parseDouble(text); }

    private static void require(boolean valid, String message) {
        if (!valid) throw new IllegalArgumentException(message);
    }
}
