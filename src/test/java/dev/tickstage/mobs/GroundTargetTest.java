package dev.tickstage.mobs;

import java.util.List;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GroundTargetTest {
    @Test void selectsSurfaceUnderFeetRatherThanTallestPartOfStair() {
        var shapes = List.of(new BoundingBox(0,0,0,1,.5,1), new BoundingBox(.5,.5,0,1,1,1));
        assertEquals(.5, GroundTarget.top(shapes, .25, .5));
        assertEquals(1, GroundTarget.top(shapes, .75, .5));
        assertFalse(Double.isFinite(GroundTarget.top(shapes, 1, 0)));
        assertFalse(Double.isFinite(GroundTarget.top(List.of(), .25, .5)));
    }
}
