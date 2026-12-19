package dev.tickstage.mobs.config;

/** World and player conditions sampled at the spawn point, before attempting a wave. */
public record SpawnConditions(String time, String weather, int minLight, int maxLight, int minPlayers, String biome) {
    public static final SpawnConditions DEFAULT = new SpawnConditions("any", "any", 0, 15, 1, "");

    public boolean matches(long worldTime, boolean storm, boolean thunder, int light, int players, String biomeId) {
        if (light < minLight || light > maxLight || players < minPlayers) return false;
        if (!biome.isEmpty() && !biome.equals(biomeId)) return false;
        String period = Math.floorMod(worldTime, 24000) < 12000 ? "day" : "night";
        if (!time.equals("any") && !time.equals(period)) return false;
        String current = thunder ? "thunder" : storm ? "rain" : "clear";
        return weather.equals("any") || weather.equals(current);
    }
}
