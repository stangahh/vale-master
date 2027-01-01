package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

/** Nothing on screen should blink, snap back or drop out while an answer is on its way. */
public class SteadyTest {
    private static final WorldPoint TOTEM = new WorldPoint(130, 100, 0);

    private static WorldPoint at(int x) {
        return new WorldPoint(x, 100, 0);
    }

    private static List<WorldPoint> walk(int from, int to) {
        List<WorldPoint> path = new ArrayList<>();
        for (int x = from; x <= to; x++) {
            path.add(at(x));
        }
        return path;
    }

    private static void answer(TrailCompare compare, Map<String, Object> query, List<WorldPoint> path) {
        compare.result(Map.of("id", query.get("id"), "path", path));
    }

    private static TrailCompare routed() {
        TrailCompare compare = new TrailCompare();
        compare.update(List.of(), TOTEM, at(100));
        answer(compare, compare.update(List.of(), TOTEM, at(100)).get(0), walk(100, 130));
        return compare;
    }

    @Test
    public void aCueSwapHasToBeSeenTwice() {
        Planner.Cue run = Planner.Cue.RUN;
        Planner.Cue fletch = Planner.Cue.FLETCH_NOW;
        assertEquals(run, Planner.settle(run, run, fletch));
        assertEquals(fletch, Planner.settle(run, fletch, fletch));
        assertEquals(run, Planner.settle(Planner.Cue.NONE, Planner.Cue.NONE, run));
        assertEquals(Planner.Cue.NONE, Planner.settle(run, run, Planner.Cue.NONE));
    }

    @Test
    public void aTripToTheBankWaitsATick() {
        assertTrue(Planner.hold(Planner.Action.DECORATE, Planner.Action.BANK));
        assertFalse(Planner.hold(Planner.Action.BANK, Planner.Action.BANK));
        assertFalse(Planner.hold(null, Planner.Action.BANK));
        assertFalse(Planner.hold(Planner.Action.BUILD, Planner.Action.CARVE));
    }

    @Test
    public void theLineNeverSnapsBack() {
        TrailCompare compare = routed();
        assertEquals(at(110), compare.ahead(at(110)).get(0));
        assertEquals(at(110), compare.ahead(at(108)).get(0));
    }

    @Test
    public void strayingIsMeasuredFromTheLineStillAhead() {
        TrailCompare compare = routed();
        compare.ahead(at(120));
        compare.update(List.of(), TOTEM, at(105));
        assertFalse(compare.update(List.of(), TOTEM, at(105)).isEmpty());
    }

    @Test
    public void aTeleportStaysUntilTheNewRouteArrives() {
        TrailCompare compare = new TrailCompare();
        compare.update(List.of(), TOTEM, at(100));
        Map<String, Object> query = compare.update(List.of(), TOTEM, at(100)).get(0);
        compare.result(Map.of(
                "id", query.get("id"),
                "path", List.of(at(100), at(125), at(130)),
                "transports",
                        List.of(Map.of(
                                "origin", at(100), "destination", at(125), "displayInfo", "Quetzal whistle: A"))));
        compare.update(List.of(), at(140), at(100));
        assertTrue(compare.uses("whistle", at(100)));
    }

    @Test
    public void shortcutsCarryTheirObject() {
        TrailCompare compare = new TrailCompare();
        compare.update(List.of(), TOTEM, at(100));
        Map<String, Object> query = compare.update(List.of(), TOTEM, at(100)).get(0);
        compare.result(Map.of(
                "id", query.get("id"),
                "path", walk(100, 130),
                "transports",
                        List.of(Map.of(
                                "origin", at(110),
                                "destination", at(112),
                                "objectInfo", "Climb-over Broken wall 56996"))));
        TrailCompare.Shortcut shortcut = compare.shortcuts(at(100)).get(at(110));
        assertEquals(56996, shortcut.objectId);
        assertTrue(shortcut.use.startsWith("Climb-over"));
        assertTrue(compare.shortcuts(at(120)).isEmpty());
    }

    @Test
    public void flowersAreShownOnlyOnceMeasured() {
        TrailRoute route = new TrailRoute();
        route.update(List.of(new WorldPoint(110, 102, 0), new WorldPoint(114, 102, 0)), at(100), TOTEM, 10);
        assertEquals(2, route.remaining().size());
        assertTrue(route.shown().isEmpty());
        route.confirm();
        assertEquals(2, route.shown().size());
    }

    @Test
    public void aDetourTooLongIsNeverDrawn() {
        TrailCompare compare = new TrailCompare();
        compare.limit = 5;
        List<WorldPoint> flowers = List.of(at(110), at(114));
        compare.update(flowers, TOTEM, at(100));
        List<Map<String, Object>> queries = compare.update(flowers, TOTEM, at(100));
        answer(compare, queries.get(0), walk(100, 130));
        answer(compare, queries.get(1), walk(100, 140));
        answer(compare, queries.get(2), walk(110, 114));
        answer(compare, queries.get(3), walk(114, 130));
        assertTrue(compare.measured(flowers));
        assertTrue(compare.ahead(at(100)).isEmpty());
    }

    @Test
    public void theBankTabKeepsItsShapeWhileThingsComeOut() {
        int[] shown = {1, -1, 2, 3};
        assertTrue(BankLayout.holds(shown, new int[] {1, 3}));
        assertFalse(BankLayout.holds(shown, new int[] {1, 4}));
    }
}
