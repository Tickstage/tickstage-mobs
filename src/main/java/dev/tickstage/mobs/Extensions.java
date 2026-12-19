package dev.tickstage.mobs;

import dev.tickstage.mobs.config.MobTemplate;
import dev.tickstage.mobs.integration.PlatformBridge;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class Extensions {
    final PlatformBridge bridge = new PlatformBridge();

    private static <T extends MobProviders> T service(Class<T> type, String id) {
        for (var entry : Bukkit.getServicesManager().getRegistrations(type))
            if (entry.getPlugin().isEnabled() && id.equals(entry.getProvider().id())) return entry.getProvider();
        return null;
    }

    String missing(MobTemplate spec) {
        var hooks = spec.integrations();
        var rewards = spec.rewards();
        try {
            if (!hooks.attributes().isEmpty() && service(MobProviders.Attributes.class, hooks.attributes()) == null)
                return "attributes/" + hooks.attributes();
            String region = hooks.region();
            if (!region.isEmpty() && (region.equals("worldguard") ? !bridge.regionsReady()
                    : service(MobProviders.Regions.class, region) == null)) return "region/" + region;
            if (rewards != null && rewards.money() > 0 && !bridge.economyReady()) return bridge.diagnostic();
            if (rewards != null && !rewards.customItem().isEmpty() && item(rewards.customItem()) == null)
                return "item/" + rewards.customItem();
            return null;
        } catch (RuntimeException | LinkageError failure) {
            return "provider/" + failure.getClass().getSimpleName();
        }
    }

    MobsApi.Traits prepare(MobTemplate spec, String template, Location at, MobsApi.Traits base) {
        String region = spec.integrations().region();
        String attributes = spec.integrations().attributes();
        try {
            if (!region.isEmpty() && !(region.equals("worldguard") ? bridge.spawnAllowed(at)
                    : service(MobProviders.Regions.class, region).spawnAllowed(at.clone())))
                throw new IllegalArgumentException("Spawn denied by " + region);
            if (attributes.isEmpty()) return base;
            var traits = service(MobProviders.Attributes.class, attributes).adjust(template, at.clone(), base);
            if (traits == null || traits.level() != base.level() || traits.elite() != base.elite()
                    || !(traits.maxHealth() >= 0.1 && traits.maxHealth() <= 1024)
                    || !(traits.meleeDamage() >= 0 && traits.meleeDamage() <= 2048))
                throw new IllegalArgumentException("Invalid attributes from " + attributes);
            return traits;
        } catch (IllegalArgumentException error) {
            throw error;
        } catch (RuntimeException | LinkageError failure) {
            throw new IllegalArgumentException("Provider failed", failure);
        }
    }

    boolean combatAllowed(MobTemplate spec, Player target) {
        String region = spec.integrations().region();
        if (region.isEmpty()) return true;
        try {
            return region.equals("worldguard") ? bridge.combatAllowed(target)
                    : service(MobProviders.Regions.class, region).combatAllowed(target);
        } catch (RuntimeException | LinkageError failure) {
            return false;
        }
    }

    ItemStack item(String id) {
        try {
            var provider = service(MobProviders.Items.class, id.substring(0, id.indexOf(':')));
            var stack = provider == null ? bridge.item(id) : provider.create(id);
            return stack == null || stack.getType().isAir() ? null : stack.clone();
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }
}
