package dev.tickstage.mobs.config;

import java.util.List;

public record PersonalRewards(String table, double minShare, double radius, List<Reward> entries,
                              double money, String customItem, int customAmount) {
    public PersonalRewards(String table, double minShare, double radius, List<Reward> entries) {
        this(table, minShare, radius, entries, 0, "", 1);
    }

    public PersonalRewards {
        entries = List.copyOf(entries);
    }
}
