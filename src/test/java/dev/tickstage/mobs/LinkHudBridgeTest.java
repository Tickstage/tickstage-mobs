package dev.tickstage.mobs;

import dev.tickstage.mobs.config.Phase;
import java.util.List;
import java.util.stream.DoubleStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LinkHudBridgeTest {
    @Test void plateStatusTracksHealthAbsorptionAndScaleIndependently() {
        var status = LinkHudBridge.Status.of("", 75, 100, 4, 16, 2);
        assertEquals(.75f, status.hp());
        assertEquals(.25f, status.shield());
        assertNotEquals(status, LinkHudBridge.Status.of("", 75, 100, 4, 16, 3));
        assertNotEquals(status, LinkHudBridge.Status.of("", 75, 100, 0, 16, 2));
        var unshielded = LinkHudBridge.Status.of("", 120, 100, 0, 0, 2);
        assertEquals(1f, unshielded.hp());
        assertEquals(0f, unshielded.shield());
    }

    @Test void normalizesPhaseMarkersAfterConversionToWirePrecision() {
        var phases = DoubleStream.of(1, .8, .6, .599999999, .25, 0)
                .mapToObj(value -> new Phase("phase", value, null)).toList();
        assertArrayEquals(new float[]{.25f, .6f, .8f}, LinkHudBridge.markers(phases));
        assertEquals(0, LinkHudBridge.markers(List.of()).length);
    }

    @Test void retainsFirstEightTransitionsInEncounterOrder() {
        var phases = DoubleStream.of(1, .9, .8, .7, .6, .5, .4, .3, .2, .1)
                .mapToObj(value -> new Phase("phase", value, null)).toList();
        assertArrayEquals(new float[]{.2f,.3f,.4f,.5f,.6f,.7f,.8f,.9f}, LinkHudBridge.markers(phases));
    }
}
