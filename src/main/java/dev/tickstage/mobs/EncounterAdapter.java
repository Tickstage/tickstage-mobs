package dev.tickstage.mobs;

import dev.tickstage.skill.paper.api.EncounterAccess;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;

final class EncounterAdapter implements EncounterAccess {
    private final MobsPlugin plugin;

    private EncounterAdapter(MobsPlugin plugin) { this.plugin = plugin; }

    static void bind(MobsPlugin plugin) {
        plugin.getServer().getServicesManager().register(EncounterAccess.class,
                new EncounterAdapter(plugin), plugin, ServicePriority.Normal);
    }

    public String phase(Player p, String boss) {
        var actor = plugin.encounter(p,boss);
        return actor == null ? "" : actor.spec.phases().get(actor.phaseIndex()).id();
    }

    public boolean canSummon(Player p, String boss, String template) {
        return plugin.guardian(p,boss,template,false);
    }

    public void summon(Player p, String boss, String template) {
        plugin.guardian(p,boss,template,true);
    }

    public Boolean permitsDamage(LivingEntity source, LivingEntity target) {
        return plugin.permitsDamage(source,target);
    }
}
