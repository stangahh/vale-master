package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

/** Plays whole trips through the real loadout and planner, across levels, stock, basket and clutter. */
public class SimulationTest {
    private static final int[] LEVELS = {20, 34, 35, 50, 54, 55, 65, 70, 80, 85, 90, 92, 99};
    private static final int[] LOGS = {0, 1, 4, 5, 9, 20, 30, 56, 1000};
    private static final int[] PREMADE = {0, 3, 4, 12, 31, 200};
    private static final int[] CLUTTER = {0, 3, 10};
    private static final WorldPoint BANK = new WorldPoint(1417, 3353, 0);

    /** The player's holdings, moved about as the guide says to. */
    private static final class Run {
        final Map<Integer, Integer> inventory = new HashMap<>();
        int basket;
        int clutter;
        int built;

        int used() {
            return clutter
                    + inventory.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    @Test
    public void everyTripBuildsAllItsSuppliesAllow() {
        simulate(false);
    }

    @Test
    public void fletchingAheadNeverCostsATotem() {
        simulate(true);
    }

    private void simulate(boolean fletchAhead) {
        int runs = 0;
        for (int level : LEVELS) {
            for (int logs : LOGS) {
                for (int premade : PREMADE) {
                    for (int clutter : CLUTTER) {
                        for (boolean basket : new boolean[] {false, true}) {
                            for (ValeMasterConfig.FletchFor fletchFor : ValeMasterConfig.FletchFor.values()) {
                                runs += trip(level, logs, premade, clutter, basket, fletchAhead, fletchFor) ? 1 : 0;
                            }
                        }
                    }
                }
            }
        }
        assertTrue("runs: " + runs, runs > 1000);
    }

    private boolean trip(
            int level,
            int logs,
            int premade,
            int clutter,
            boolean basket,
            boolean fletchAhead,
            ValeMasterConfig.FletchFor fletchFor) {
        Tier best = null;
        for (Tier tier : Tier.values()) {
            if (level >= tier.level) {
                best = tier;
            }
        }
        Map<Integer, Integer> bank = new HashMap<>();
        bank.put(best.logId, logs);
        Tier.Decoration made = best.toFletch(level, fletchFor);
        bank.put(made.id, premade);
        Gear.Supplies supplies = Gear.supplies(bank, level, ValeMasterConfig.Method.AUTO, null, fletchFor);
        String scene = "level=" + level + " logs=" + logs + " premade=" + premade + " clutter=" + clutter + " basket="
                + basket + " " + fletchFor;
        assertEquals(
                scene, logs >= 1 && logs + Math.min(4, premade) * made.logs >= 1 + 4 * made.logs, supplies != null);
        if (supplies == null) {
            return false;
        }

        // The knife and any basket take a slot each, along with the clutter.
        Run run = new Run();
        run.clutter = clutter + (basket ? 2 : 1);
        Gear.Trip trip = Gear.trip(supplies, run.clutter, basket, 0, bank, Map.of(), level);
        run.inventory.putAll(trip.decorations);
        int free = 28 - run.used();
        int taken = Math.min(trip.logs, logs);
        run.basket = basket ? Math.min(Basket.CAPACITY, taken) : 0;
        int carried = Math.min(taken - run.basket, free);
        if (carried > 0) {
            run.inventory.put(supplies.tier.logId, carried);
        }
        assertTrue(scene, run.used() <= 28);
        assertTrue(scene + " decorations", trip.decorationCount() <= premade);

        int stock = trip.decorationCount() + carried + run.basket;
        // A build log a totem, and logs for whatever decorations the premade ones do not cover.
        int actual = carried + run.basket;
        int expected = 0;
        while (expected < Site.values().length
                && expected + 1 + made.logs * Math.max(0, 4 * (expected + 1) - trip.decorationCount()) <= actual) {
            expected++;
        }
        if (!basket) {
            expected = Math.min(expected, Math.min(Gear.HALF_LOOP, (28 - run.clutter) / (1 + 4 * made.logs)));
        }
        play(run, supplies, level, fletchAhead, scene);
        assertTrue(scene + " built " + run.built + " of " + expected, run.built >= expected);
        return true;
    }

    private void play(Run run, Gear.Supplies supplies, int level, boolean fletchAhead, String scene) {
        int log = supplies.tier.logId;
        int decoration = supplies.decoration.id;
        Map<Site, TotemState> totems = new EnumMap<>(Site.class);
        for (Site site : Site.values()) {
            totems.put(site, TotemState.EMPTY);
        }
        Site last = null;
        WorldPoint here = BANK;
        for (int move = 0; move < 200; move++) {
            Planner.Step step = Planner.next(totems, last, null, here, supplies, run.inventory, level, 0, run.basket);
            if (step.action == Planner.Action.BANK || step.action == Planner.Action.WAIT) {
                return;
            }
            // The guide shows its fletching on the way, before the player arrives. A FLETCH step is followed
            // either way, spare included, as that is all there is to do while waiting at a totem.
            int making = step.toFletch + (fletchAhead || step.action == Planner.Action.FLETCH ? step.spare : 0);
            if (step.action == Planner.Action.EMPTY_BASKET) {
                int moved = Math.min(run.basket, 28 - run.used());
                assertTrue(scene + " cannot empty " + step, moved > 0);
                run.basket -= moved;
                run.inventory.merge(log, moved, Integer::sum);
                continue;
            }
            if (fletchAhead && step.spare > 0 || step.action == Planner.Action.FLETCH) {
                assertTrue(
                        scene + " cannot fletch " + step,
                        making > 0 && Gear.count(run.inventory, log) >= making * supplies.decoration.logs);
                run.inventory.merge(log, -making * supplies.decoration.logs, Integer::sum);
                run.inventory.merge(decoration, making, Integer::sum);
                if (step.action == Planner.Action.FLETCH) {
                    continue;
                }
            }
            here = step.site.location;
            last = step.site;
            TotemState totem = totems.get(step.site);
            switch (step.action) {
                case BUILD:
                    assertTrue(scene + " no log to build", Gear.count(run.inventory, log) > 0);
                    run.inventory.merge(log, -1, Integer::sum);
                    totems.put(step.site, state(supplies.tier.ordinal() + 1, 0, 0));
                    break;
                case CARVE:
                    totems.put(step.site, state(totem.base, 3, totem.decorations));
                    break;
                case DECORATE:
                    hang(run, supplies, level, 4 - totem.decorations, scene);
                    totems.put(step.site, state(totem.base, 3, 4));
                    run.built++;
                    break;
                default:
                    throw new AssertionError(scene + " unexpected " + step);
            }
        }
        throw new AssertionError(scene + " never finished");
    }

    private static void hang(Run run, Gear.Supplies supplies, int level, int wanted, String scene) {
        assertTrue(scene + " short of decorations", Gear.decorations(run.inventory, supplies.tier, level) >= wanted);
        for (Tier.Decoration decoration : supplies.tier.decorations) {
            int used = Math.min(wanted, Gear.count(run.inventory, decoration.id));
            run.inventory.merge(decoration.id, -used, Integer::sum);
            wanted -= used;
        }
    }

    private static TotemState state(int base, int carved, int decorations) {
        int[] sections = new int[3];
        for (int i = 0; i < carved; i++) {
            sections[i] = 11 + i;
        }
        return new TotemState(base, sections, decorations, new int[] {2, 3, 5}, 0, 7);
    }

    @Test
    public void stockingTheBasketTakesFewVisits() {
        for (int free = 1; free <= 26; free++) {
            int inventory = 0;
            int basket = 0;
            int fills = 0;
            Planner.Action action = Planner.loading(inventory, basket, free, 1000);
            while (action != null) {
                if (action == Planner.Action.WITHDRAW_LOGS) {
                    inventory = free;
                } else {
                    int moved = Math.min(inventory, Basket.CAPACITY - basket);
                    inventory -= moved;
                    basket += moved;
                    fills++;
                }
                action = Planner.loading(inventory, basket, free - inventory, 1000);
            }
            assertEquals(Basket.CAPACITY, basket);
            assertEquals(free, inventory);
            assertEquals((Basket.CAPACITY + free - 1) / free, fills);
        }
    }

    @Test
    public void readyMadeShieldsTakeNoMoreRoomThanBows() {
        for (int item : new int[] {ItemID.MAPLE_LONGBOW, ItemID.MAPLE_SHIELD}) {
            Map<Integer, Integer> bank = Map.of(ItemID.MAPLE_LOGS, 500, item, 500);
            Gear.Supplies supplies = Gear.supplies(
                    bank, 99, ValeMasterConfig.Method.PREMADE, null, ValeMasterConfig.FletchFor.FEWEST_LOGS);

            Gear.Trip withBasket = Gear.trip(supplies, 3, true, 0, bank, Map.of(), 99);
            assertEquals(6, withBasket.logs);
            assertEquals(24, withBasket.decorationCount());

            Gear.Trip without = Gear.trip(supplies, 2, false, 0, bank, Map.of(), 99);
            assertEquals(4, without.logs);
            assertEquals(16, without.decorationCount());
        }
    }

    @Test
    public void premadeDecorationsGetSlotsBeforeLogs() {
        Map<Integer, Integer> bank =
                Map.of(ItemID.REDWOOD_LOGS, 500, ItemID.REDWOOD_HIKING_STAFF, 6, ItemID.REDWOOD_SHIELD, 9);
        Gear.Supplies supplies =
                Gear.supplies(bank, 99, ValeMasterConfig.Method.AUTO, null, ValeMasterConfig.FletchFor.FEWEST_LOGS);

        Gear.Trip trip = Gear.trip(supplies, 2, true, 0, bank, Map.of(), 99);

        assertEquals(15, trip.decorationCount());
        assertEquals(Basket.CAPACITY + 26 - 15, trip.logs);
    }
}
