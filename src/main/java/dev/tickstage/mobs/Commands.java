package dev.tickstage.mobs;

import java.util.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

final class Commands implements TabExecutor {
    private static final List<String> READ = List.of("list", "inspect", "trace", "performance", "validate");
    private static final List<String> WRITE = List.of("spawn", "summon", "remove", "reset", "reload", "record", "stoprecord", "export", "tune");
    private final MobsPlugin plugin;

    Commands(MobsPlugin plugin) { this.plugin = plugin; }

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
                case "validate", "reload" -> sender.sendMessage(op + " OK " + plugin.load(op.equals("reload")));
                case "export" -> sender.sendMessage(plugin.exportCatalog());
                case "record", "stoprecord" -> {
                    if (args.length != 2) throw new IllegalArgumentException("/tmobs " + op + " <uuid>");
                    sender.sendMessage(plugin.recording(UUID.fromString(args[1]), op.equals("record")));
                }
                case "tune" -> sender.sendMessage(plugin.tune(args));
                case "performance" -> sender.sendMessage(plugin.performance());
                case "summon" -> {
                    if (args.length != 3) throw new IllegalArgumentException("/tmobs summon <owner> <template>");
                    UUID owner = UUID.fromString(args[1]);
                    var entity = Bukkit.getEntity(owner);
                    if (entity == null) throw new IllegalArgumentException("Unknown owner");
                    sender.sendMessage("summoned=" + plugin.summon(owner, args[2], entity.getLocation()));
                }
                case "spawn" -> {
                    Location at;
                    if (args.length == 2 && sender instanceof Player p) at = p.getLocation();
                    else if (args.length == 6) at = new Location(Bukkit.getWorld(args[2]),
                            Double.parseDouble(args[3]), Double.parseDouble(args[4]), Double.parseDouble(args[5]));
                    else throw new IllegalArgumentException("/tmobs spawn <template> [world x y z]");
                    sender.sendMessage("spawned=" + plugin.spawn(args[1], at));
                }
                case "inspect", "trace", "remove", "reset" -> {
                    if (args.length != 2) throw new IllegalArgumentException("/tmobs " + op + " <uuid>");
                    UUID id = UUID.fromString(args[1]);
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
            if (args[0].equals("spawn")) choices.addAll(plugin.templates());
            else plugin.live().forEach(actor -> choices.add(actor.id().toString()));
        }
        if (args.length == 3 && args[0].equals("tune") && sender.hasPermission("tickstage.mobs.manage"))
            choices.addAll(List.of("melee", "cast", "approach", "retreat", "wait", "clear"));
        return choices.stream().filter(s -> s.startsWith(args[args.length - 1])).toList();
    }
}
