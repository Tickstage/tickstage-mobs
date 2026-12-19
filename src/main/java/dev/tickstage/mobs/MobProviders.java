package dev.tickstage.mobs;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Optional services registered with Bukkit. Called synchronously on the server thread. */
public interface MobProviders {
    String id();

    interface Attributes extends MobProviders {
        MobsApi.Traits adjust(String template, Location at, MobsApi.Traits base);
    }

    interface Regions extends MobProviders {
        boolean spawnAllowed(Location at);
        boolean combatAllowed(Player target);
    }

    interface Items extends MobProviders {
        /** Provider id is the namespace. Item creation must be side-effect free, including during validation. */
        ItemStack create(String namespacedId);
    }
}
