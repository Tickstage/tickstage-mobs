package dev.tickstage.mobs.config;

import java.util.List;

/** Keep entries from the same catalog generation as the owning mob. */
public record PersonalRewards(String table, double minShare, double radius, List<Reward> entries) {
    public PersonalRewards {
        entries = List.copyOf(entries);
    }
}
