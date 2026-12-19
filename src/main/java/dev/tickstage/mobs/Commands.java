package dev.tickstage.mobs;

import dev.tickstage.mobs.config.MobCatalog;
import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

final class Commands implements TabExecutor {
    private static final List<String> READ = List.of("list", "inspect", "trace", "performance", "validate");
    private static final List<String> WRITE = List.of("spawn", "summon", "remove", "reset", "reload", "record", "stoprecord", "export", "tune", "clearnear", "control");
    private final MobsPlugin plugin;

    Commands(MobsPlugin plugin) { this.plugin = plugin; }

    static String catalogReport(boolean applied, MobCatalog catalog, List<String> unavailable) {
        String status = applied ? "reload OK" : "validate OK";
        if (!unavailable.isEmpty()) status = applied ? "reload APPLIED WITH WARNINGS" : "validate FAILED";
        return status + " templates=" + catalog.mobs().size() + " spawns=" + catalog.spawns().size()
                + " natural=" + catalog.natural().size() + " unavailable=" + unavailable;
    }

    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String op = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        if (WRITE.contains(op) && !sender.hasPermission("tickstage.mobs.manage")) {
            sender.sendMessage("Missing tickstage.mobs.manage");
            return true;
        }
        try {
            switch (op) {
                case "list" -> {
                    sender.sendMessage("templates=" + plugin.templates() + " " + plugin.performance());
                    plugin.live().forEach(actor -> sender.sendMessage(actor.describe()));
                }
                case "validate", "reload" -> sender.sendMessage(plugin.load(op.equals("reload")));
                case "export" -> sender.sendMessage(plugin.exportCatalog());
                case "record", "stoprecord" -> {
                    if (args.length != 2) throw new IllegalArgumentException("/tmobs " + op + " <uuid>");
                    sender.sendMessage(plugin.recording(UUID.fromString(args[1]), op.equals("record")));
                }
                case "control" -> {
                    if (args.length < 3 || args.length != ("clear".equals(args[2]) ? 3 : 4))
                        throw new IllegalArgumentException("/tmobs control <uuid> <stun|silence|root|unstoppable> <1-1200> or clear");
                    sender.sendMessage("controlled=" + plugin.control(UUID.fromString(args[1]), args[2],
                            args.length == 4 ? Integer.parseInt(args[3]) : 0));
                }
                case "tune" -> sender.sendMessage(plugin.tune(args));
                case "performance" -> {
                    if (args.length == 2 && args[1].equals("reset")) {
                        if (!sender.hasPermission("tickstage.mobs.manage")) throw new IllegalArgumentException("Missing tickstage.mobs.manage");
                        plugin.resetStats();
                    } else if (args.length != 1) throw new IllegalArgumentException("/tmobs performance [reset]");
                    sender.sendMessage(plugin.performance());
                }
                case "summon" -> {
                    if (args.length != 3) throw new IllegalArgumentException("/tmobs summon <owner> <template>");
                    UUID owner = UUID.fromString(args[1]);
                    var entity = Bukkit.getEntity(owner);
                    if (entity == null) throw new IllegalArgumentException("Unknown owner");
                    sender.sendMessage("summoned=" + plugin.summon(owner, args[2], entity.getLocation()));
                }
                case "spawn" -> {
                    Location at;
                    if ((args.length == 2 || args.length == 3) && sender instanceof Player p) at = p.getLocation();
                    else if (args.length == 6 || args.length == 7) at = new Location(Bukkit.getWorld(args[2]),
                            Double.parseDouble(args[3]), Double.parseDouble(args[4]), Double.parseDouble(args[5]));
                    else throw new IllegalArgumentException("/tmobs spawn <template> [world x y z] [count]");
                    int count = args.length == 3 || args.length == 7 ? Integer.parseInt(args[args.length - 1]) : 1;
                    if (count < 1 || count > 16) throw new IllegalArgumentException("Count must be 1-16");
                    for (int i = 0; i < count; i++) {
                        var spot = at.clone().add(i % 4 * 1.5, 0, i / 4 * 1.5);
                        sender.sendMessage("spawned=" + plugin.spawn(args[1], spot));
                    }
                }
                case "clearnear" -> {
                    if (!(sender instanceof Player player) || args.length != 3)
                        throw new IllegalArgumentException("/tmobs clearnear <template> <radius 1-32>");
                    int radius = Integer.parseInt(args[2]);
                    if (radius < 1 || radius > 32) throw new IllegalArgumentException("Radius must be 1-32");
                    var at = player.getLocation();
                    int count = 0;
                    for (var actor : plugin.live())
                        if (actor.spec.id().equals(args[1]) && actor.mob.getWorld() == at.getWorld()
                                && actor.mob.getLocation().distanceSquared(at) <= radius * radius
                                && plugin.remove(actor.id())) count++;
                    sender.sendMessage("removed=" + count);
                }
                case "inspect", "trace", "remove", "reset" -> {
                    UUID id;
                    if (args.length == 1 && sender instanceof Player player && READ.contains(op)) {
                        var target = player.getTargetEntity(32);
                        if (target == null) throw new IllegalArgumentException("Look at a managed mob within 32 blocks");
                        id = target.getUniqueId();
                    } else if (args.length == 2) id = UUID.fromString(args[1]);
                    else throw new IllegalArgumentException("/tmobs " + op + " <uuid>");
                    Actor actor = plugin.live().stream().filter(a -> a.id().equals(id)).findFirst()
                            .orElseThrow(() -> new IllegalArgumentException("Unknown instance"));
                    sender.sendMessage(switch (op) {
                        case "remove" -> "removed=" + plugin.remove(id);
                        case "reset" -> "reset=" + plugin.reset(id);
                        case "trace" -> actor.trace(plugin.currentTick());
                        default -> actor.describe();
                    });
                }
                default -> sender.sendMessage("/tmobs " + READ + " " + WRITE);
            }
        } catch (Exception e) {
            sender.sendMessage(op + " failed: " + e.getMessage());
        }
        return true;
    }

    @Override public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        List<String> choices = new ArrayList<>();
        if (args.length == 1) {
            choices.addAll(READ);
            if (sender.hasPermission("tickstage.mobs.manage")) choices.addAll(WRITE);
        } else if (args.length == 2) {
            if (args[0].equals("spawn") || args[0].equals("clearnear")) choices.addAll(plugin.templates());
            else plugin.live().forEach(actor -> choices.add(actor.id().toString()));
        }
        if (args.length == 3 && args[0].equals("control") && sender.hasPermission("tickstage.mobs.manage"))
            choices.addAll(List.of("stun", "silence", "root", "unstoppable", "clear"));
        if (args.length == 3 && args[0].equals("tune") && sender.hasPermission("tickstage.mobs.manage"))
            choices.addAll(List.of("melee", "cast", "approach", "retreat", "wait", "clear"));
        return choices.stream().filter(s -> s.startsWith(args[args.length - 1])).toList();
    }
}
