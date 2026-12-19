package dev.tickstage.mobs.config;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;

public record MobCatalog(Map<String, MobTemplate> mobs, Map<String, SpawnPoint> spawns,
                         Map<String, NaturalRule> natural) {
    public MobCatalog(Map<String, MobTemplate> mobs, Map<String, SpawnPoint> spawns) {
        this(mobs, spawns, Map.of());
    }

    public MobCatalog {
        mobs = Collections.unmodifiableMap(new LinkedHashMap<>(mobs));
        spawns = Collections.unmodifiableMap(new LinkedHashMap<>(spawns));
        natural = Collections.unmodifiableMap(new LinkedHashMap<>(natural));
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
        for (MobTemplate mob : mobs.values()) {
            int index = 0;
            for (Drop drop : mob.drops()) {
                if (!drop.material().isItem() || drop.amount() > drop.material().getMaxStackSize()) {
                    throw new InvalidConfigurationException("mobs." + mob.id() + ".drops[" + index
                            + "]: invalid item or stack size: " + drop.amount() + " x " + drop.material());
                }
                index++;
            }
        }
    }
}
