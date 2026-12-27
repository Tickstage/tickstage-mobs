package dev.tickstage.mobs;

enum Faction {
    PLAYER_ALLY, BOSS_ENEMY, NEUTRAL;

    static Faction of(String id) {
        return switch (id) {
            case "player_ally" -> PLAYER_ALLY;
            case "boss_enemy" -> BOSS_ENEMY;
            default -> NEUTRAL;
        };
    }

    boolean hostile(Faction other) {
        return this != NEUTRAL && other != NEUTRAL && this != other;
    }
}
