package dev.tickstage.mobs.integration;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Main-thread optional integrations. Call only for explicitly enabled features. */
public final class PlatformBridge {
    interface Host {
        Object enabled(String name);
        Object service(Class<?> type);

        default Class<?> type(Object plugin, String name) throws ClassNotFoundException {
            return Class.forName(name, false, plugin.getClass().getClassLoader());
        }
    }

    private final Host host;
    private Regions regions;
    private String diagnostic = "IDLE";
    private boolean depositing;

    public PlatformBridge() {
        this(new Host() {
            @Override public Object enabled(String name) {
                var plugin = Bukkit.getPluginManager().getPlugin(name);
                return plugin != null && plugin.isEnabled() ? plugin : null;
            }

            @Override public Object service(Class<?> type) {
                var registration = Bukkit.getServicesManager().getRegistration(type);
                return registration != null && registration.getPlugin().isEnabled() ? registration.getProvider() : null;
            }
        });
    }

    PlatformBridge(Host host) { this.host = Objects.requireNonNull(host); }

    public String diagnostic() { return diagnostic; }

    public boolean economyReady() {
        try {
            if (economy() == null) return false;
            diagnostic = "ECONOMY_READY";
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            return failed("ECONOMY", ex);
        }
    }

    private record Economy(Object provider, Method deposit, Method success) {}

    // Resolve the active service for every transaction. Never retain a retired provider.
    private Economy economy() throws ReflectiveOperationException {
        Object vault = host.enabled("Vault");
        if (vault == null) {
            diagnostic = "VAULT_UNAVAILABLE";
            return null;
        }
        Class<?> api = host.type(vault, "net.milkbowl.vault.economy.Economy");
        Object provider = host.service(api);
        if (provider == null || !Boolean.TRUE.equals(api.getMethod("isEnabled").invoke(provider))) {
            diagnostic = "ECONOMY_UNAVAILABLE";
            return null;
        }
        Method deposit = api.getMethod("depositPlayer", OfflinePlayer.class, double.class);
        return new Economy(provider, deposit, deposit.getReturnType().getMethod("transactionSuccess"));
    }

    /** False includes unknown transaction outcomes. Never retry a failed or ambiguous deposit. */
    public boolean deposit(Player player, double amount) {
        if (player == null || !Double.isFinite(amount) || amount <= 0 || depositing) {
            diagnostic = depositing ? "DEPOSIT_BUSY" : "INVALID_DEPOSIT";
            return false;
        }
        depositing = true;
        try {
            Economy economy = economy();
            if (economy == null) return false;
            Object result = economy.deposit.invoke(economy.provider, player, amount);
            if (result == null) {
                diagnostic = "DEPOSIT_UNKNOWN";
                return false;
            }
            boolean success = Boolean.TRUE.equals(economy.success.invoke(result));
            diagnostic = success ? "DEPOSIT_OK" : "DEPOSIT_REJECTED";
            return success;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            return failed("DEPOSIT_UNKNOWN", ex);
        } finally {
            depositing = false;
        }
    }

    public ItemStack item(String id) {
        if (id == null || id.isBlank()) {
            diagnostic = "INVALID_ITEM";
            return null;
        }
        try {
            Object plugin = host.enabled("ItemsAdder");
            if (plugin == null) {
                diagnostic = "ITEMSADDER_UNAVAILABLE";
                return null;
            }
            Class<?> api = host.type(plugin, "dev.lone.itemsadder.api.CustomStack");
            Object custom = api.getMethod("getInstance", String.class).invoke(null, id);
            if (custom == null || !(api.getMethod("getItemStack").invoke(custom) instanceof ItemStack stack)) {
                diagnostic = "UNKNOWN_ITEM:" + id;
                return null;
            }
            ItemStack clone = stack.clone();
            if (clone == null || clone == stack) {
                diagnostic = "ITEM_CLONE_FAILED";
                return null;
            }
            diagnostic = "ITEM_OK";
            return clone;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            failed("ITEM", ex);
            return null;
        }
    }

    public boolean regionsReady() {
        try {
            Regions binding = regions();
            if (binding == null) return false;
            binding.query();
            diagnostic = "REGIONS_READY";
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            return failed("REGIONS", ex);
        }
    }

    public boolean spawnAllowed(Location at) { return allowed(at, null); }

    public boolean combatAllowed(Player player) {
        if (player == null) {
            diagnostic = "INVALID_PLAYER";
            return false;
        }
        try {
            return allowed(player.getLocation(), player);
        } catch (LinkageError | RuntimeException ex) {
            return failed("MOB_DAMAGE", ex);
        }
    }

    private boolean allowed(Location at, Player player) {
        String flag = player == null ? "MOB_SPAWNING" : "MOB_DAMAGE";
        try {
            if (at == null || !at.isWorldLoaded()) {
                diagnostic = "INVALID_LOCATION";
                return false;
            }
            at.checkFinite();
            Regions b = regions();
            if (b == null) return false;
            Object adapted = Objects.requireNonNull(b.adapt.invoke(null, at));
            Object who = player == null ? null : Objects.requireNonNull(b.wrap.invoke(b.guard, player));
            Object flags = player == null ? b.spawn : b.damage;
            boolean result = Boolean.TRUE.equals(b.test.invoke(b.query(), adapted, who, flags));
            diagnostic = flag + (result ? "_ALLOWED" : "_DENIED");
            return result;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            return failed(flag, ex);
        }
    }

    private Regions regions() throws ReflectiveOperationException {
        Object guard = host.enabled("WorldGuard");
        Object edit = host.enabled("WorldEdit");
        if (guard == null || edit == null) {
            regions = null;
            diagnostic = guard == null ? "WORLDGUARD_UNAVAILABLE" : "WORLDEDIT_UNAVAILABLE";
            return null;
        }
        if (regions == null || regions.guard != guard || regions.edit != edit)
            regions = Regions.resolve(host, guard, edit);
        return regions;
    }

    private record Regions(Object guard, Object edit, Method instance, Method platform, Method container,
                           Method create, Method adapt, Method wrap, Method test, Object spawn, Object damage) {
        static Regions resolve(Host host, Object guard, Object edit) throws ReflectiveOperationException {
            Class<?> api = host.type(guard, "com.sk89q.worldguard.WorldGuard");
            Method instance = api.getMethod("getInstance");
            Method platform = api.getMethod("getPlatform");
            Method container = platform.getReturnType().getMethod("getRegionContainer");
            Method create = container.getReturnType().getMethod("createQuery");
            Method adapt = host.type(edit, "com.sk89q.worldedit.bukkit.BukkitAdapter").getMethod("adapt", Location.class);
            Method wrap = guard.getClass().getMethod("wrapPlayer", Player.class);
            Class<?> flags = host.type(guard, "com.sk89q.worldguard.protection.flags.Flags");
            Object spawn = flag(flags, "MOB_SPAWNING");
            Object damage = flag(flags, "MOB_DAMAGE");
            Method test = create.getReturnType().getMethod("testState", adapt.getReturnType(),
                    wrap.getReturnType(), spawn.getClass());
            return new Regions(guard, edit, instance, platform, container, create, adapt, wrap, test, spawn, damage);
        }

        private static Object flag(Class<?> flags, String name) throws ReflectiveOperationException {
            var field = flags.getField(name);
            Object array = Array.newInstance(field.getType(), 1);
            Array.set(array, 0, Objects.requireNonNull(field.get(null)));
            return array;
        }

        Object query() throws ReflectiveOperationException {
            Object current = platform.invoke(instance.invoke(null));
            return Objects.requireNonNull(create.invoke(container.invoke(current)));
        }
    }

    private boolean failed(String operation, Throwable failure) {
        Throwable cause = failure instanceof InvocationTargetException wrapped ? wrapped.getCause() : failure;
        if (cause instanceof VirtualMachineError fatal) throw fatal;
        diagnostic = operation + "_FAILED:" + cause.getClass().getSimpleName();
        return false;
    }
}
