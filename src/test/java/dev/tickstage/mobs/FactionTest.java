package dev.tickstage.mobs;

import dev.tickstage.mobs.config.EventRule.Selection;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FactionTest {
    @Test void matrix() {
        for (var from:Faction.values()) for (var to:Faction.values())
            assertEquals(from==Faction.PLAYER_ALLY && to==Faction.BOSS_ENEMY ||
                    from==Faction.BOSS_ENEMY && to==Faction.PLAYER_ALLY, from.hostile(to));
    }

    @Test void selection() {
        var first=new UUID(0,1);
        var second=new UUID(0,2);
        for (String name:List.of("nearest_enemy","highest_threat","lowest_hp_ally","boss_focus")) {
            var ranking=new TargetRanking(new Selection(name,1,0,12,List.of()));
            ranking.offer(first,1,0.8,9,false);
            ranking.offer(second,4,0.3,4,true);
            assertEquals(name.equals("nearest_enemy") || name.equals("highest_threat") ? first : second,ranking.selected());
        }
    }
}
