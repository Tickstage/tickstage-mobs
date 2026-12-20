package dev.tickstage.mobs;

import dev.tickstage.mobs.config.MobCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CommandsTest {
    @Test void standaloneTemplateNeedsNoSkillService() throws Exception {
        var catalog = MobCatalog.parse("mobs: {guard: {entity: HUSK}}");
        assertEquals("validate OK templates=1 spawns=0 natural=0 unavailable=[]",
                Commands.catalogReport(false, catalog, List.of()));
        assertTrue(Commands.catalogReport(true, catalog, List.of()).startsWith("reload OK "));
    }

    @Test void missingDependenciesFailValidationButDoNotClaimReloadWasRejected() throws Exception {
        var catalog = MobCatalog.parse("mobs: {guard: {entity: HUSK}, boss: {entity: HUSK, phases: [{id: p1, skills: [{id: slam}]}]}}");
        var missing = List.of("boss/p1/slam (missing service)");
        String details = " templates=2 spawns=0 natural=0 unavailable=[boss/p1/slam (missing service)]";
        assertEquals("validate FAILED" + details, Commands.catalogReport(false, catalog, missing));
        assertEquals("reload APPLIED WITH WARNINGS" + details, Commands.catalogReport(true, catalog, missing));
    }
}
