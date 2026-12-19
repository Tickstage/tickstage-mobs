package dev.tickstage.mobs.config;

import java.util.List;

/** Keep entries from the same catalog generation as the owning mob. */
public record PersonalRewards(String table, double minShare, double radius, List<Reward> entries,
                              double money, String customItem, int customAmount) {
    public PersonalRewards(String table, double minShare, double radius, List<Reward> entries) {
        this(table, minShare, radius, entries, 0, "", 1);
    }

    public PersonalRewards {
        entries = List.copyOf(entries);
    }
}
