package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.PhaseMachine;
import dev.tickstage.mobs.config.MobCatalog;
import java.lang.reflect.Proxy;
import java.util.*;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EncounterHealthTest {
    private final Encounter encounter = new Encounter(new Encounter.Key(UUID.randomUUID(), "pool", ""));
    private final Map<UUID, Actor> actors = new LinkedHashMap<>();

    @Test void sameWorldSharesOnlyWithinExplicitPoolAndRoom() {
        UUID world = UUID.randomUUID();
        var east = new Encounter.Key(world, "twins", "east");
        var rooms = Map.of(east, new Encounter(east), encounter.key, encounter);
        assertSame(rooms.get(east), rooms.get(new Encounter.Key(world, "twins", "east")));
        assertNull(rooms.get(new Encounter.Key(world, "twins", "west")));
        assertNull(rooms.get(new Encounter.Key(world, "twins", "")));
        assertSame(encounter, rooms.get(new Encounter.Key(encounter.key.world(), "pool", "")));
    }

    private Actor member(double max) throws Exception {
        var id = UUID.randomUUID();
        double[] health = {max};
        var mob = (Mob) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Mob.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> id;
                    case "getLocation" -> new Location(null, 0, 0, 0);
                    case "getHealth" -> health[0];
                    case "setHealth" -> {
                        assertTrue(health[0] > 0, "attempted resurrection");
                        health[0] = (float) (double) args[0];
                        yield null;
                    }
                    case "setVelocity" -> null;
                    case "isValid" -> true;
                    case "isDead" -> health[0] <= 0;
                    default -> throw new AssertionError(method);
                });
        var spec = MobCatalog.parse("""
                mobs:
                  bird:
                    entity: BLAZE
                    movement: {mode: fly}
                    boss: {pool: pool}
                    phases: [{id: calm}, {id: surge, threshold: 0.55}]
                """).mobs().get("bird");
        var actor = new Actor(mob, spec, null, null, new MobsApi.Traits(1, false, max, 1),
                null, null, encounter, new dev.tickstage.mobs.ai.Summons(), actors, 0, null);
        actors.put(id, actor);
        encounter.join(actor);
        return actor;
    }

    @Test void dependencyRecoveryPreservesHealthParticipantsAndGuardClaim() throws Exception {
        var bird = member(280);
        bird.mob.setHealth(140);
        encounter.reconcile(1, actors);
        encounter.contribution.add(UUID.randomUUID(), 140);
        var credit = encounter.contribution.shares();
        assertTrue(encounter.fight.claimSummons("surge"));
        bird.skillProblem("missing skill");
        assertTrue(bird.blocked());
        bird.skillProblem("missing skill");
        bird.skillProblem(null);
        assertFalse(bird.blocked());
        assertSame(bird, actors.get(bird.id()));
        assertEquals(140, bird.mob.getHealth());
        assertEquals(credit, encounter.contribution.shares());
        assertFalse(encounter.fight.claimSummons("surge"));
    }

    @Test void lifestealSurvivesLaterPulsesAndHealingDoesNotRegressPhaseOrChangeCredit() throws Exception {
        var bird = member(280);
        var phases = new PhaseMachine(bird.spec.phases());
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        encounter.contribution.add(first, 100);
        encounter.contribution.add(second, 40);
        var prior = encounter.contribution.shares();
        bird.mob.setHealth(140);
        encounter.reconcile(1, actors);
        assertTrue(phases.update(bird.mob.getHealth(), 280));
        bird.mob.setHealth(152);
        for (int tick = 2; tick < 100; tick++) encounter.reconcile(tick, actors);
        assertEquals(152, bird.mob.getHealth());
        bird.mob.setHealth(164);
        encounter.reconcile(100, actors);
        assertEquals(164, bird.mob.getHealth());
        assertFalse(phases.update(bird.mob.getHealth(), 280));
        assertEquals("surge", phases.current().id());
        assertEquals(prior, encounter.contribution.shares());
    }

    @Test void cancelledOrCappedHealingUsesOnlyObservedNetChange() throws Exception {
        var a = member(100);
        var b = member(200);
        a.mob.setHealth(80);
        encounter.reconcile(1, actors);
        encounter.reconcile(2, actors);
        assertEquals(160, b.mob.getHealth());
        a.mob.setHealth(60);
        a.mob.setHealth(85);
        encounter.reconcile(3, actors);
        assertEquals(170, b.mob.getHealth());
        a.mob.setHealth(100);
        b.mob.setHealth(200);
        encounter.reconcile(4, actors);
        assertEquals(1, encounter.fight.fraction());
        a.mob.setHealth(90);
        encounter.reconcile(5, actors);
        assertEquals(180, b.mob.getHealth());
        assertTrue(encounter.contribution.shares().isEmpty());
    }

    @Test void simultaneousChangesClampAfterAggregationInEitherOrder() throws Exception {
        for (boolean reverse : new boolean[]{false, true}) {
            var a = member(reverse ? 200 : 100);
            var b = member(reverse ? 100 : 200);
            var c = member(100);
            a.mob.setHealth(a.traits.maxHealth() * .5);
            encounter.reconcile(1, actors);
            a.mob.setHealth(reverse ? 160 : 10);
            b.mob.setHealth(reverse ? 10 : 160);
            c.mob.setHealth(30);
            encounter.reconcile(2, actors);
            assertEquals(.2, encounter.fight.fraction(), 1e-12);
            for (var actor : actors.values()) assertEquals(actor.traits.maxHealth() * .2, actor.mob.getHealth(), .0001);
            for (var id : actors.keySet()) encounter.leave(id);
            actors.clear();
            encounter.fight.reset();
        }
    }

    @Test void depletionCannotBeHealedOrReviveADeadMember() throws Exception {
        var a = member(100);
        var b = member(200);
        a.mob.setHealth(40);
        b.mob.setHealth(30);
        encounter.reconcile(1, actors);
        assertEquals(0, encounter.fight.fraction());
        assertTrue(b.mob.isDead());
        a.mob.setHealth(100);
        encounter.reconcile(2, actors);
        assertEquals(0, encounter.fight.fraction());
        assertTrue(b.mob.isDead());
    }

    @Test void joiningAndLeavingNeverReplayPreviousHealthDeltas() throws Exception {
        var a = member(100);
        a.mob.setHealth(60);
        encounter.reconcile(1, actors);
        var b = member(200);
        assertEquals(120, b.mob.getHealth());
        b.mob.setHealth(132);
        encounter.reconcile(2, actors);
        assertEquals(66, a.mob.getHealth());
        encounter.leave(b.id());
        b.mob.setHealth(200);
        encounter.reconcile(3, actors);
        assertEquals(66, a.mob.getHealth());
        encounter.join(b);
        encounter.reconcile(4, actors);
        assertEquals(132, b.mob.getHealth());
    }

    @Test void samePulseDamageAndHealUseOnlyTheFinalHealthForPhaseSelection() throws Exception {
        var bird = member(280);
        var phases = new PhaseMachine(bird.spec.phases());
        bird.mob.setHealth(140);
        bird.mob.setHealth(164);
        encounter.reconcile(1, actors);
        assertFalse(phases.update(bird.mob.getHealth(), 280));
        assertEquals("calm", phases.current().id());
        bird.mob.setHealth(154);
        encounter.reconcile(2, actors);
        assertTrue(phases.update(bird.mob.getHealth(), 280));
        bird.mob.setHealth(280);
        encounter.reconcile(3, actors);
        assertFalse(phases.update(bird.mob.getHealth(), 280));
        assertEquals("surge", phases.current().id());
        phases.reset();
        assertEquals("calm", phases.current().id());
    }

    @Test void healingNeverStartsOrRestartsCombatOrCarriesAReserveIntoTheNextFight() {
        var pool = encounter.fight;
        pool.settle(0, -1);
        assertFalse(pool.active());
        pool.settle(1, .6);
        pool.settle(2, -.1);
        assertEquals(.5, pool.fraction(), 1e-12);
        assertTrue(pool.enraged(3, 2));
        pool.settle(4, 1);
        pool.settle(5, -.5);
        assertEquals(0, pool.fraction());
        pool.reset();
        assertFalse(pool.active());
        assertEquals(1, pool.fraction());
        pool.settle(6, .25);
        assertEquals(.75, pool.fraction());
    }

    @Test void repeatedFloatWriteBackDoesNotGraduallyChangeThePool() throws Exception {
        var a = member(137);
        var b = member(263);
        a.mob.setHealth(41.87);
        encounter.reconcile(1, actors);
        b.mob.setHealth(b.mob.getHealth() + 9.13);
        encounter.reconcile(2, actors);
        double actual = encounter.fight.fraction();
        for (int i = 3; i <= 10003; i++) encounter.reconcile(i, actors);
        assertEquals(actual, encounter.fight.fraction());
        assertEquals(actual * 137, a.mob.getHealth(), .00001);
        assertEquals(actual * 263, b.mob.getHealth(), .00001);
    }
}
