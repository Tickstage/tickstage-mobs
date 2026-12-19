package dev.tickstage.mobs.integration;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PlatformBridgeTest {
    static class Point extends Location {
        Point() { super(null, 1, 2, 3); }
        @Override public boolean isWorldLoaded() { return true; }
    }

    private Player player() {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getLocation")) return new Point();
                    throw new AssertionError("Unexpected " + method);
                });
    }

    public record Response(boolean transactionSuccess) {}
    public static class Bank {
        int calls;
        boolean enabled = true;
        boolean fail;
        Runnable during = () -> {};
        Response response = new Response(true);
        public boolean isEnabled() { return enabled; }
        public Response depositPlayer(OfflinePlayer player, double amount) {
            calls++;
            during.run();
            if (fail) throw new IllegalStateException("lost response");
            return response;
        }
        public Response depositPlayer(String player, double amount) {
            throw new AssertionError("Name-based deposits must not be retried");
        }
    }

    public static class ExampleStack extends ItemStack {
        @Override public ItemStack clone() { return new ExampleStack(); }
    }
    public static class Item {
        static final Item INSTANCE = new Item();
        final ItemStack stack = new ExampleStack();
        public static Item getInstance(String id) { return "demo:item".equals(id) ? INSTANCE : null; }
        public ItemStack getItemStack() { return stack; }
    }

    public enum Flag { MOB_SPAWNING, MOB_DAMAGE }
    public record Local(Player player) {}
    public static class Guard {
        public Local wrapPlayer(Player player) { return new Local(player); }
    }
    public static class Adapter {
        public static Point adapt(Location location) { return (Point) location; }
    }
    public static class Rules {
        public static Rules getInstance() { return new Rules(); }
        public Rules getPlatform() { return this; }
        public Rules getRegionContainer() { return this; }
        public Rules createQuery() { return this; }
        public boolean testState(Point at, Local player, Flag... flags) {
            if (flags.length != 1) throw new IllegalArgumentException("one flag only");
            if (player == null) return flags[0] == Flag.MOB_SPAWNING;
            return flags[0] != Flag.MOB_DAMAGE;
        }
    }

    private static class Host implements PlatformBridge.Host {
        final Map<String, Object> plugins = new HashMap<>();
        Bank bank;
        public Object enabled(String name) { return plugins.get(name); }
        public Object service(Class<?> type) { return type == Bank.class ? bank : null; }
        public Class<?> type(Object plugin, String name) throws ClassNotFoundException {
            return switch (name) {
                case "net.milkbowl.vault.economy.Economy" -> Bank.class;
                case "dev.lone.itemsadder.api.CustomStack" -> Item.class;
                case "com.sk89q.worldguard.WorldGuard" -> Rules.class;
                case "com.sk89q.worldedit.bukkit.BukkitAdapter" -> Adapter.class;
                case "com.sk89q.worldguard.protection.flags.Flags" -> Flag.class;
                default -> throw new ClassNotFoundException(name);
            };
        }
    }

    private final Host host = new Host();
    private final PlatformBridge bridge = new PlatformBridge(host);

    @Test void disabledDependenciesDenyAllExplicitRequests() {
        assertFalse(bridge.economyReady());
        assertFalse(bridge.regionsReady());
        assertFalse(bridge.spawnAllowed(new Point()));
        assertNull(bridge.item("demo:item"));
        assertFalse(bridge.combatAllowed(null));
        assertFalse(bridge.deposit(null, 2));
    }

    @Test void depositUsesCurrentRegisteredServiceAndValidatesAmount() {
        host.plugins.put("Vault", new Object());
        assertFalse(bridge.economyReady());
        Bank first = host.bank = new Bank();
        assertTrue(bridge.economyReady());
        var user = player();
        for (double amount : new double[]{0, -1, Double.NaN, Double.POSITIVE_INFINITY})
            assertFalse(bridge.deposit(user, amount));
        assertEquals(0, first.calls);
        assertTrue(bridge.deposit(user, 10));
        assertEquals(1, first.calls);
        Bank second = host.bank = new Bank();
        second.enabled = false;
        assertFalse(bridge.deposit(user, 5));
        assertEquals(0, second.calls);
        second.enabled = true;
        assertTrue(bridge.deposit(user, 5));
        assertEquals(1, first.calls);
        assertEquals(1, second.calls);
    }

    @Test void failedUnknownAndReentrantDepositsAreNeverRepeated() {
        host.plugins.put("Vault", new Object());
        var user = player();
        Bank bank = host.bank = new Bank();
        bank.response = new Response(false);
        assertFalse(bridge.deposit(user, 1));
        bank.response = null;
        assertFalse(bridge.deposit(user, 2));
        bank.fail = true;
        assertFalse(bridge.deposit(user, 3));
        assertEquals(3, bank.calls);
        assertTrue(bridge.diagnostic().contains("UNKNOWN"));
        bank.fail = false;
        bank.response = new Response(true);
        bank.during = () -> assertFalse(bridge.deposit(user, 4));
        assertTrue(bridge.deposit(user, 4));
        assertEquals(4, bank.calls);
    }

    @Test void customStackClonedForEachGrant() {
        host.plugins.put("ItemsAdder", new Object());
        var first = bridge.item("demo:item");
        assertNotNull(first, bridge.diagnostic());
        assertNotSame(Item.INSTANCE.stack, first);
        assertNotSame(first, bridge.item("demo:item"));
        assertNull(bridge.item("unknown"));
        host.plugins.clear();
        assertNull(bridge.item("demo:item"));
    }

    @Test void guardUsesDistinctFlagsAndRechecksProviderStatus() {
        host.plugins.put("WorldGuard", new Guard());
        assertFalse(bridge.regionsReady());
        host.plugins.put("WorldEdit", new Object());
        assertTrue(bridge.regionsReady(), bridge.diagnostic());
        assertTrue(bridge.spawnAllowed(new Point()), bridge.diagnostic());
        assertFalse(bridge.combatAllowed(player()));
        assertEquals("MOB_DAMAGE_DENIED", bridge.diagnostic());
        host.plugins.remove("WorldGuard");
        assertFalse(bridge.spawnAllowed(new Point()));
    }

    @Test void incompatibleRegionBindingAndInvalidLocationDeny() {
        host.plugins.put("WorldGuard", new Object());
        host.plugins.put("WorldEdit", new Object());
        assertFalse(bridge.regionsReady());
        assertFalse(bridge.spawnAllowed(new Point()));
        host.plugins.put("WorldGuard", new Guard());
        assertFalse(bridge.spawnAllowed(null));
        assertFalse(bridge.spawnAllowed(new Location(null, 0, 0, 0)));
        var at = new Point();
        at.setY(Double.NaN);
        assertFalse(bridge.spawnAllowed(at));
    }
}
