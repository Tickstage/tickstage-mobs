package dev.tickstage.mobs.config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;

public record MobCatalog(Map<String, MobTemplate> mobs, Map<String, SpawnPoint> spawns,
                         Map<String, NaturalRule> natural, Map<String, List<Reward>> lootTables,
                         DecisionLimits budget) {
    public MobCatalog(Map<String, MobTemplate> mobs, Map<String, SpawnPoint> spawns,
                      Map<String, NaturalRule> natural, Map<String, List<Reward>> lootTables) {
        this(mobs, spawns, natural, lootTables, DecisionLimits.DEFAULT);
    }

    public MobCatalog(Map<String, MobTemplate> mobs, Map<String, SpawnPoint> spawns, Map<String, NaturalRule> natural) {
        this(mobs, spawns, natural, Map.of());
    }

    public MobCatalog(Map<String, MobTemplate> mobs, Map<String, SpawnPoint> spawns) {
        this(mobs, spawns, Map.of());
    }

    public MobCatalog {
        if (budget == null) budget = DecisionLimits.DEFAULT;
        mobs = Collections.unmodifiableMap(new LinkedHashMap<>(mobs));
        spawns = Collections.unmodifiableMap(new LinkedHashMap<>(spawns));
        natural = Collections.unmodifiableMap(new LinkedHashMap<>(natural));
        var tables = new LinkedHashMap<String, List<Reward>>();
        lootTables.forEach((id, entries) -> tables.put(id, List.copyOf(entries)));
        lootTables = Collections.unmodifiableMap(tables);
    }

    public static MobCatalog parse(String source) throws InvalidConfigurationException {
        return CatalogReader.parse(source);
    }

    public static MobCatalog load(File file) throws IOException, InvalidConfigurationException {
        try {
            return CatalogReader.parse(Files.readString(file.toPath()));
        } catch (InvalidConfigurationException ex) {
            throw new InvalidConfigurationException(file.getName() + ": " + ex.getMessage(), ex);
        }
    }

    /** Additional Paper registry checks. Call on the main thread before publishing a new catalog. */
    public void validateItems() throws InvalidConfigurationException {
        validateItems(material -> material.isItem() ? material.getMaxStackSize() : 0);
    }

    void validateItems(ToIntFunction<Material> maxStack) throws InvalidConfigurationException {
        for (MobTemplate mob : mobs.values()) {
            int index = 0;
            for (Drop drop : mob.drops()) {
                validateStack(maxStack, "mobs." + mob.id() + ".drops[" + index++ + "]", drop.material(), drop.amount());
            }
        }
        for (var table : lootTables.entrySet()) {
            int index = 0;
            for (Reward entry : table.getValue()) {
                validateStack(maxStack, "lootTables." + table.getKey() + "[" + index++ + "]", entry.material(), entry.amount());
            }
        }
    }

    private static void validateStack(ToIntFunction<Material> maxStack, String path, Material material, int amount)
            throws InvalidConfigurationException {
        if (amount > maxStack.applyAsInt(material)) {
            throw new InvalidConfigurationException(path + ": invalid item or stack size: " + amount + " x " + material);
        }
    }
}
