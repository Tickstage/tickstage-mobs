package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
import java.util.List;
import org.bukkit.entity.EntityType;

public record MobTemplate(String id, String name, EntityType entity, double health, double speed,
                          double damage, double reach, int attackTicks, double sight, double leash,
                          int loseSightTicks, double threatDecay, double switchRatio,
                          List<Phase> phases, List<Drop> drops, String faction,
                          double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                          BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards,
                          ModelSpec model, List<EventRule> rules, BossSpec boss, CadenceSpec cadence,
                          Integrations integrations, Awareness awareness, CombatSpec combat) {
    public MobTemplate {
        phases = List.copyOf(phases);
        drops = List.copyOf(drops);
        rules = List.copyOf(rules);
        if (cadence == null) cadence = CadenceSpec.defaults(leash);
        if (integrations == null) integrations = Integrations.DEFAULT;
        if (awareness == null) awareness = Awareness.DEFAULT;
        if (combat == null) combat = CombatSpec.DEFAULT;
    }
}
