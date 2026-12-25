package dev.tickstage.mobs;

import dev.tickstage.mobs.config.Phase;
import java.util.List;
import java.util.stream.DoubleStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LinkHudBridgeTest {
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
