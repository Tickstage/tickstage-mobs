package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
import java.util.List;
import org.bukkit.entity.EntityType;

/** Speed is a navigation multiplier. Threat decay is a fraction per second. */
public record MobTemplate(String id, String name, EntityType entity, double health, double speed,
                          double damage, double reach, int attackTicks, double sight, double leash,
                          int loseSightTicks, double threatDecay, double switchRatio,
                          List<Phase> phases, List<Drop> drops, String faction,
                          double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                          BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards,
                          ModelSpec model, List<EventRule> rules, BossSpec boss, CadenceSpec cadence,
                          Integrations integrations, Awareness awareness, CombatSpec combat) {
    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards,
                       ModelSpec model, List<EventRule> rules, BossSpec boss, CadenceSpec cadence,
                       Integrations integrations, Awareness awareness) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, squad, rewards, model, rules, boss, cadence, integrations,
                awareness, CombatSpec.DEFAULT);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards,
                       ModelSpec model, List<EventRule> rules, BossSpec boss, CadenceSpec cadence,
                       Integrations integrations) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, squad, rewards, model, rules, boss, cadence, integrations, Awareness.DEFAULT);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards,
                       ModelSpec model, List<EventRule> rules, BossSpec boss, CadenceSpec cadence) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, squad, rewards, model, rules, boss, cadence, Integrations.DEFAULT);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards,
                       ModelSpec model, List<EventRule> rules, BossSpec boss) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, squad, rewards, model, rules, boss, CadenceSpec.defaults(leash));
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards,
                       ModelSpec model, List<EventRule> rules) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, squad, rewards, model, rules, null);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards,
                       ModelSpec model) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, squad, rewards, model, List.of());
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth, Squad squad, PersonalRewards rewards) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, squad, rewards, null);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth, Squad squad) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, squad, null);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior, Growth growth) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, growth, null);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement,
                       BehaviorTree behavior) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius,
                movement, behavior, Growth.DEFAULT);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius, Movement movement) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius, movement, null);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops, String faction,
                       double keepDistance, boolean bossBar, int assistRadius) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash, loseSightTicks,
                threatDecay, switchRatio, phases, drops, faction, keepDistance, bossBar, assistRadius, Movement.DEFAULT);
    }

    public MobTemplate(String id, String name, EntityType entity, double health, double speed,
                       double damage, double reach, int attackTicks, double sight, double leash,
                       int loseSightTicks, double threatDecay, double switchRatio,
                       List<Phase> phases, List<Drop> drops) {
        this(id, name, entity, health, speed, damage, reach, attackTicks, sight, leash,
                loseSightTicks, threatDecay, switchRatio, phases, drops, "neutral", 0, false, 0);
    }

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
