package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

public class PlannerTest {
    private static final WorldPoint BANK = new WorldPoint(1417, 3352, 0);
    private static final Map<Integer, Integer> CARRIED =
            Map.of(ItemID.MAGIC_LOGS, 4, ItemID.UNSTRUNG_MAGIC_LONGBOW, 16);

    private final Map<Site, TotemState> totems = new EnumMap<>(Site.class);
    private int basket;
    private Site heading;

    public PlannerTest() {
        for (Site site : Site.values()) {
            totems.put(site, totem(0, new int[3], 0, 0));
        }
    }

    private static TotemState totem(int base, int[] sections, int decorations, int offerings) {
        return new TotemState(base, sections, decorations, new int[] {2, 3, 5}, offerings, 7);
    }

    private static TotemState finished(int offerings) {
        return totem(5, new int[] {11, 12, 14}, 4, offerings);
    }

    private Planner.Step next(Site last, WorldPoint player, Map<Integer, Integer> inventory, int collectAt) {
        Gear.Supplies supplies = Gear.supplies(
                inventory, 99, ValeMasterConfig.Method.AUTO, null, ValeMasterConfig.FletchFor.FEWEST_LOGS);
        return Planner.next(totems, last, heading, player, supplies, inventory, 99, collectAt, basket);
    }

    @Test
    public void startsAtTheFirstSiteOfTheLoop() {
        Planner.Step step = next(null, BANK, CARRIED, 0);

        assertEquals(Planner.Action.BUILD, step.action);
        assertEquals(Site.SEVEN, step.site);
    }

    @Test
    public void walksOnToTheNextSiteOnceFinished() {
        totems.put(Site.SEVEN, finished(0));

        assertEquals(Site.SIX, next(Site.SEVEN, BANK, CARRIED, 0).site);
    }

    @Test
    public void stopsAtAFallenTotemOnTheWayFromTheBank() {
        assertEquals(Site.SEVEN, next(Site.SEVEN, BANK, CARRIED, 0).site);
        assertEquals(Site.SEVEN, next(Site.SEVEN, new WorldPoint(1435, 3346, 0), CARRIED, 0).site);
    }

    @Test
    public void keepsToTheStopWhenWalkingAroundSomething() {
        WorldPoint aside = new WorldPoint(1447, 3322, 0);
        assertEquals(Site.SIX, next(Site.SEVEN, aside, CARRIED, 0).site);

        heading = Site.SEVEN;
        assertEquals(Site.SEVEN, next(Site.SEVEN, aside, CARRIED, 0).site);
    }

    @Test
    public void passesATotemThereIsTooLittleForOnTheWayToOneThereIsEnoughFor() {
        Gear.Supplies premade =
                new Gear.Supplies(Tier.REDWOOD, ValeMasterConfig.Method.PREMADE, Tier.REDWOOD.decorations.get(0));
        Map<Integer, Integer> staves = Map.of(ItemID.REDWOOD_HIKING_STAFF, 16);
        totems.put(Site.EIGHT, totem(Tier.REDWOOD.ordinal() + 1, new int[] {1, 0, 0}, 0, 0));
        heading = Site.EIGHT;
        WorldPoint from = new WorldPoint(1364, 3310, 0);
        WorldPoint to = Site.EIGHT.location;
        for (int i = 0; i <= 10; i++) {
            WorldPoint player = new WorldPoint(
                    from.getX() + (to.getX() - from.getX()) * i / 10,
                    from.getY() + (to.getY() - from.getY()) * i / 10,
                    0);
            assertEquals(Site.EIGHT, Planner.next(totems, null, heading, player, premade, staves, 99, 0, 0).site);
        }
        assertEquals(
                Site.EIGHT, Planner.next(totems, null, heading, Site.TWO.location, premade, staves, 99, 0, 0).site);
    }

    @Test
    public void passingAFinishedTotemDoesNotChangeWhereToGo() {
        totems.put(Site.SEVEN, finished(0));
        totems.put(Site.EIGHT, finished(0));
        heading = Site.FIVE;

        assertEquals(Site.FIVE, next(Site.SEVEN, new WorldPoint(1405, 3338, 0), CARRIED, 0).site);
        assertEquals(Site.FIVE, next(Site.SEVEN, new WorldPoint(1403, 3337, 0), CARRIED, 0).site);
    }

    /** Two totems pulling either way used to take turns as the player walked. */
    @Test
    public void neverTurnsBackToATotemItJustLeftOut() {
        for (Site last : Site.values()) {
            for (Site first : Site.values()) {
                for (int x = 1365; x <= 1480; x += 5) {
                    for (int y = 3270; y <= 3390; y += 5) {
                        WorldPoint player = new WorldPoint(x, y, 0);
                        heading = first;
                        heading = next(last, player, CARRIED, 0).site;
                        Site second = next(last, player, CARRIED, 0).site;
                        assertEquals(last + " " + first + " " + player, heading, second);
                    }
                }
            }
        }
    }

    @Test
    public void doesNotTurnBackForAFallenTotem() {
        assertEquals(Site.FIVE, next(Site.SIX, new WorldPoint(1460, 3322, 0), CARRIED, 0).site);
    }

    @Test
    public void carvesThenDecorates() {
        totems.put(Site.SEVEN, totem(5, new int[] {11, 0, 0}, 0, 0));
        assertEquals(Planner.Action.CARVE, next(null, Site.SEVEN.location, CARRIED, 0).action);
        assertEquals(List.of(3, 5), totems.get(Site.SEVEN).spiritsToCarve());

        totems.put(Site.SEVEN, totem(5, new int[] {11, 12, 14}, 0, 0));
        assertEquals(Planner.Action.DECORATE, next(null, Site.SEVEN.location, CARRIED, 0).action);
    }

    @Test
    public void banksWithoutSupplies() {
        assertEquals(Planner.Action.BANK, next(null, BANK, Map.of(), 0).action);
        assertEquals(Planner.Action.BANK, next(null, BANK, Map.of(ItemID.MAGIC_LOGS, 1), 0).action);
    }

    @Test
    public void fletchesWhatTheTotemStillNeeds() {
        totems.put(Site.SEVEN, totem(5, new int[] {11, 12, 14}, 1, 0));

        Planner.Step step = next(null, Site.SEVEN.location, Map.of(ItemID.MAGIC_LOGS, 8), 0);

        assertEquals(Planner.Action.FLETCH, step.action);
        assertEquals(3, step.toFletch);
    }

    @Test
    public void collectsOfferingsOnlyAboveTheThreshold() {
        totems.put(Site.SEVEN, finished(600));

        assertEquals(Planner.Action.COLLECT, next(null, Site.SEVEN.location, CARRIED, 500).action);
        assertEquals(Planner.Action.BUILD, next(null, Site.SEVEN.location, CARRIED, 1000).action);
    }

    @Test
    public void waitsWhenEveryTotemIsStanding() {
        for (Site site : Site.values()) {
            totems.put(site, finished(0));
        }

        totems.put(Site.FOUR, new TotemState(5, new int[] {11, 12, 14}, 4, new int[3], 0, 1));

        Planner.Step step = next(null, BANK, CARRIED, 500);

        assertEquals(Planner.Action.WAIT, step.action);
        assertEquals(Site.FOUR, step.site);
        assertEquals(Planner.Action.BANK, next(null, BANK, Map.of(), 500).action);
    }

    @Test
    public void staysAtTheTotemItIsStandingAtWhenAnotherIsDueWithIt() {
        for (Site site : Site.values()) {
            totems.put(site, new TotemState(5, new int[] {11, 12, 14}, 4, new int[3], 0, 1));
        }

        for (Site site : Site.values()) {
            Planner.Step step = next(Site.ONE, site.location, CARRIED, 500);

            assertEquals(Planner.Action.WAIT, step.action);
            assertEquals(site, step.site);
        }
    }

    @Test
    public void picksTheBestTierTheLevelAllows() {
        Map<Integer, Integer> bank = Map.of(ItemID.YEW_LOGS, 100, ItemID.MAGIC_LOGS, 100);

        assertEquals(
                Tier.MAGIC,
                Gear.supplies(bank, 80, ValeMasterConfig.Method.AUTO, null, ValeMasterConfig.FletchFor.FEWEST_LOGS)
                        .tier);
        assertEquals(
                Tier.YEW,
                Gear.supplies(bank, 79, ValeMasterConfig.Method.AUTO, null, ValeMasterConfig.FletchFor.FEWEST_LOGS)
                        .tier);
        assertNull(Gear.supplies(bank, 19, ValeMasterConfig.Method.AUTO, null, ValeMasterConfig.FletchFor.FEWEST_LOGS));
    }

    @Test
    public void premadeDecorationsMakeUpForFewLogs() {
        Map<Integer, Integer> bank = Map.of(ItemID.MAGIC_LOGS, 2, ItemID.MAGIC_SHORTBOW, 40);

        assertEquals(
                ValeMasterConfig.Method.FLETCH,
                Gear.supplies(bank, 99, ValeMasterConfig.Method.AUTO, null, ValeMasterConfig.FletchFor.FEWEST_LOGS)
                        .method);
        assertNull(
                Gear.supplies(bank, 99, ValeMasterConfig.Method.FLETCH, null, ValeMasterConfig.FletchFor.FEWEST_LOGS));
    }

    @Test
    public void prefersGracefulBelowHighAgility() {
        Map<String, Integer> names = Map.of("Graceful top", 1, "Carpenter's shirt", 2);

        assertTrue(Gear.equipment(Map.of(), names, 50, ValeMasterConfig.Outfit.AUTO)
                .contains(1));
        assertTrue(Gear.equipment(Map.of(), names, 80, ValeMasterConfig.Outfit.AUTO)
                .contains(2));
    }

    @Test
    public void emptiesTheBasketToFletch() {
        basket = 8;
        Map<Integer, Integer> logs = Map.of(ItemID.MAGIC_LOGS, 5);
        Gear.Supplies supplies =
                Gear.supplies(logs, 99, ValeMasterConfig.Method.FLETCH, null, ValeMasterConfig.FletchFor.FEWEST_LOGS);

        assertEquals(
                Planner.Action.BUILD, Planner.next(totems, null, null, BANK, supplies, logs, 99, 0, basket).action);
        assertEquals(
                Planner.Action.EMPTY_BASKET,
                Planner.next(totems, null, null, BANK, supplies, Map.of(), 99, 0, basket).action);
    }

    @Test
    public void logsInABasketLeftBehindAreNotCounted() {
        Basket left = new Basket();
        int logs = Tier.REDWOOD.logId;
        left.load("known," + logs + ":28");
        Gear.Supplies redwood = Gear.supplies(
                Map.of(logs, 28), 99, ValeMasterConfig.Method.FLETCH, null, ValeMasterConfig.FletchFor.FEWEST_LOGS);

        int without = left.reachable(logs, Set.of(ItemID.SKILLCAPE_MAX));
        assertEquals(0, without);
        assertEquals(
                Planner.Action.BANK, Planner.next(totems, null, null, BANK, redwood, Map.of(), 99, 0, without).action);

        int with = left.reachable(logs, Set.of(ItemID.FORESTRY_BASKET_CLOSED));
        assertEquals(28, with);
        assertEquals(
                Planner.Action.EMPTY_BASKET,
                Planner.next(totems, null, null, BANK, redwood, Map.of(), 99, 0, with).action);
    }

    @Test
    public void basketGainsWhatTheInventoryAndBankLose() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(ItemID.MAGIC_LOGS, 20), Map.of(ItemID.MAGIC_LOGS, 100), 1);
        tracked.used(1, Basket.Use.OTHER);
        tracked.update(2, Map.of(), Map.of(ItemID.MAGIC_LOGS, 100), 1);
        assertEquals(20, tracked.total());

        tracked.used(2, Basket.Use.OTHER);
        tracked.update(3, Map.of(), Map.of(ItemID.MAGIC_LOGS, 120), 1);
        assertEquals(0, tracked.total());
    }

    @Test
    public void ordinaryBankingLeavesTheBasketAlone() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(), Map.of(ItemID.MAGIC_LOGS, 100), 1);
        tracked.used(1, Basket.Use.OTHER);
        tracked.update(2, Map.of(ItemID.MAGIC_LOGS, 20), Map.of(ItemID.MAGIC_LOGS, 80), 1);

        assertEquals(0, tracked.total());
    }

    @Test
    public void clickingEmptyAgainDoesNotLoseWhatTheFirstClickTook() {
        Basket tracked = new Basket();
        int logs = ItemID.REDWOOD_LOGS;
        tracked.load("known," + logs + ":28");
        tracked.update(1, Map.of(), null, 1);
        tracked.used(1, Basket.Use.EMPTY);
        tracked.message("You empty as many logs as you can carry.");
        tracked.message("You can't empty your basket with no space in your inventory.");
        tracked.update(2, Map.of(logs, 7), null, 0);

        assertEquals(21, tracked.count(logs));
    }

    private static final int RED = ItemID.REDWOOD_LOGS;

    private static Basket holding(int count, int inBag, int inBank) {
        Basket basket = new Basket();
        basket.load("known," + RED + ":" + count);
        basket.update(1, Map.of(RED, inBag), Map.of(RED, inBank), 1);
        return basket;
    }

    /** Fill clicked in the tick of a withdrawal, which the bank only reports once reopened. */
    @Test
    public void aLateBankReportIsNotPartOfAFill() {
        Basket basket = holding(2, 0, 100);
        basket.used(1, Basket.Use.FILL);
        basket.update(2, Map.of(RED, 25), Map.of(RED, 100), 1);
        basket.update(3, Map.of(), Map.of(RED, 75), 1);

        assertEquals(27, basket.count(RED));
        assertTrue(basket.known());
    }

    /** An Empty that could not move anything must not stay pending and take the next withdrawal for its own. */
    @Test
    public void aFailedEmptyDoesNotClaimALaterWithdrawal() {
        Basket basket = holding(28, 0, 100);
        basket.used(1, Basket.Use.EMPTY);
        basket.message("You can't empty your basket with no space in your inventory.");
        basket.update(2, Map.of(), Map.of(RED, 100), 0);
        // The bank reports the withdrawal later than the inventory does.
        basket.update(10, Map.of(RED, 23), Map.of(RED, 100), 1);

        assertEquals(28, basket.count(RED));
    }

    @Test
    public void aWithdrawalReportedByBothAtOnceIsNotAFill() {
        Basket basket = holding(2, 0, 100);
        basket.used(1, Basket.Use.FILL);
        basket.update(2, Map.of(RED, 25), Map.of(RED, 75), 1);
        basket.update(3, Map.of(), Map.of(RED, 75), 1);

        assertEquals(27, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void fillingAFullBasketLeavesItKnownAndFull() {
        Basket basket = holding(28, 5, 0);
        basket.used(1, Basket.Use.FILL);
        basket.message("The basket is full.");
        basket.update(2, Map.of(RED, 5), null, 1);

        assertEquals(28, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void anExpiredClickClaimsNothing() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.update(40, Map.of(), null, 1);
        basket.update(41, Map.of(RED, 10), null, 1);

        assertEquals(28, basket.count(RED));
    }

    @Test
    public void emptyingPartWayKeepsTheRest() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.update(2, Map.of(RED, 18), null, 0);

        assertEquals(10, basket.count(RED));
        assertTrue(basket.known());
    }

    /** Building frees a slot, so a free slot alone does not mean that everything came out. */
    @Test
    public void emptyingIntoAFullBagLeavesTheRestEvenIfASlotIsFreedAtOnce() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 18), null, 1);

        assertEquals(10, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void aDroppedLogIsNotTakenForTheBaskets() {
        Basket filled = holding(5, 10, 0);
        filled.dropped(1, RED);
        filled.used(1, Basket.Use.FILL);
        filled.update(2, Map.of(), null, 1);
        assertEquals(14, filled.count(RED));

        Basket emptied = holding(28, 0, 0);
        emptied.used(1, Basket.Use.EMPTY);
        emptied.dropped(1, RED);
        emptied.message("You empty as many logs as you can carry.");
        emptied.update(2, Map.of(RED, 17), null, 1);
        assertEquals(10, emptied.count(RED));
    }

    @Test
    public void fillingAgainStraightAfterEmptyingKeepsTheCount() {
        Basket basket = holding(10, 3, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.FILL);
        basket.message("You empty your basket.");
        basket.update(2, Map.of(), null, 1);

        assertEquals(13, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void aFillWithNoLogsDoesNotClaimALaterDeposit() {
        Basket basket = holding(0, 0, 100);
        basket.used(1, Basket.Use.FILL);
        basket.message("You have no logs that can be stored in the basket.");
        basket.update(2, Map.of(), null, 1);
        basket.update(3, Map.of(RED, 14), null, 1);
        basket.update(4, Map.of(), null, 1);

        assertEquals(0, basket.total());
    }

    @Test
    public void doubleClickingEmptyKeepsTheFillBeforeIt() {
        Basket basket = holding(14, 7, 0);
        basket.used(1, Basket.Use.FILL);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.EMPTY);
        basket.update(2, Map.of(), null, 1);
        basket.message("You empty as many logs as you can carry.");
        basket.update(3, Map.of(RED, 7), null, 0);

        assertEquals(14, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void aFillBeforeTheBagIsSeenLeavesTheCountUnknown() {
        Basket basket = new Basket();
        basket.load("known");
        basket.used(1, Basket.Use.FILL);
        basket.update(1, Map.of(), null, 1);

        assertTrue(!basket.known());
    }

    @Test
    public void aFillClickedWhileTheGameSaysItIsEmptyStillCounts() {
        Basket basket = holding(0, 6, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.FILL);
        basket.message("Your basket is empty.");
        basket.update(2, Map.of(), null, 1);

        assertEquals(6, basket.count(RED));
    }

    @Test
    public void theLastLogsGoOutWithEnoughDecorationsToFinish() {
        Gear.Supplies redwood = new Gear.Supplies(
                Tier.REDWOOD,
                ValeMasterConfig.Method.FLETCH,
                Tier.REDWOOD.toFletch(99, ValeMasterConfig.FletchFor.FASTEST_XP));
        Map<Integer, Integer> available = Map.of(RED, 2, ItemID.REDWOOD_HIKING_STAFF, 70);

        assertTrue(Gear.trip(redwood, 22, true, 8, available, Map.of(), 99).decorationCount() >= 4);
    }

    /** Seen in game: 22 more logs in the bag after withdrawing into 25 free slots. */
    @Test
    public void aFillLandingWithAWithdrawalIsCounted() {
        Basket basket = holding(25, 0, 0);
        basket.withdrawn(1, RED, 500);
        basket.used(2, Basket.Use.FILL);
        basket.message("You don't have enough inventory space to withdraw that many.");
        basket.update(2, Map.of(RED, 22), null, 3);

        assertEquals(28, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void aFillThatHidesAWholeWithdrawalIsCounted() {
        Basket basket = holding(0, 0, 0);
        basket.withdrawn(1, RED, 500);
        basket.used(2, Basket.Use.FILL);
        basket.message("You don't have enough inventory space to withdraw that many.");
        basket.update(2, Map.of(), null, 25);

        assertEquals(25, basket.count(RED));
    }

    @Test
    public void aFillHidesTheBanksLastLogsToo() {
        Basket basket = holding(20, 0, 0);
        basket.withdrawn(1, RED, 10);
        basket.used(2, Basket.Use.FILL);
        basket.update(2, Map.of(RED, 2), null, 23);
        assertEquals(28, basket.count(RED));

        Basket all = holding(0, 0, 0);
        all.withdrawn(1, RED, 10);
        all.used(2, Basket.Use.FILL);
        for (int tick = 2; tick <= 4; tick++) {
            all.update(tick, Map.of(), null, 25);
        }
        assertEquals(10, all.count(RED));
    }

    @Test
    public void anEmptyIsCountedWhenTheBankReportsAnEarlierWithdrawal() {
        Basket basket = new Basket();
        basket.message("The basket contains: 28 x Redwood logs");
        basket.update(1, Map.of(RED, 2), Map.of(RED, 100), 8);
        basket.used(2, Basket.Use.EMPTY);
        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 10), Map.of(RED, 90), 0);

        assertEquals(20, basket.count(RED));
    }

    @Test
    public void aFillStraightAfterEmptyingIntoTheBankIsCounted() {
        Basket basket = holding(2, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.withdrawn(2, RED, 4);
        basket.used(2, Basket.Use.FILL);
        basket.message("You empty your basket into the bank.");
        for (int tick = 2; tick <= 5; tick++) {
            basket.update(tick, Map.of(), null, 26);
        }

        assertEquals(6, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void withdrawingAndFillingTwiceInARowCountsBoth() {
        Basket basket = holding(0, 0, 0);
        basket.withdrawn(1, ItemID.OAK_LOGS, 1);
        basket.used(1, Basket.Use.FILL);
        basket.update(1, Map.of(), null, 26);
        basket.withdrawn(3, RED, 400);
        basket.used(3, Basket.Use.FILL);
        basket.message("You don't have enough inventory space to withdraw that many.");
        basket.update(3, Map.of(), null, 26);

        assertEquals(1, basket.count(ItemID.OAK_LOGS));
        assertEquals(26, basket.count(RED));
    }

    @Test
    public void aSecondFillWithNothingLeftKeepsTheFirst() {
        Basket basket = holding(0, 0, 0);
        basket.withdrawn(1, RED, 7);
        basket.used(1, Basket.Use.FILL);
        basket.update(1, Map.of(), null, 26);
        basket.used(2, Basket.Use.FILL);
        basket.message("You have no logs that can be stored in the basket.");
        basket.update(2, Map.of(), null, 26);

        assertEquals(7, basket.count(RED));
    }

    @Test
    public void aWithdrawalWithNoRoomDoesNotClaimAnEarlierOnesLogs() {
        Basket basket = holding(9, 0, 0);
        basket.withdrawn(1, RED, 500);
        basket.withdrawn(2, ItemID.MAGIC_LOGS, 73);
        basket.used(2, Basket.Use.FILL);
        basket.message("You don't have enough inventory space to withdraw that many.");
        basket.update(2, Map.of(RED, 3), null, 0);
        basket.update(3, Map.of(), null, 3);

        assertEquals(12, basket.count(RED));
        assertEquals(12, basket.total());
    }

    @Test
    public void aLogDroppedAsATotemIsBuiltCountsAsWellAsTheBuildLog() {
        Basket basket = holding(28, 8, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.dropped(2, RED);
        basket.message("You empty as many logs as you can carry.");
        basket.message("You erect a redwood totem.");
        basket.update(2, Map.of(RED, 18), null, 2);

        assertEquals(16, basket.count(RED));
    }

    @Test
    public void withdrawingFillingAndEmptyingAtOnceIsNotKnown() {
        Basket basket = holding(11, 0, 0);
        basket.withdrawn(1, ItemID.OAK_LOGS, 1);
        basket.used(1, Basket.Use.FILL);
        basket.used(1, Basket.Use.EMPTY);
        basket.message("You empty as many logs as you can carry.");
        basket.update(1, Map.of(RED, 3), null, 0);

        assertFalse(basket.known());
    }

    @Test
    public void anUnknownWithdrawalThatWentStraightInIsNotKnown() {
        Basket basket = holding(0, 0, 0);
        basket.withdrawn(1, RED, 0);
        basket.used(1, Basket.Use.FILL);
        for (int tick = 1; tick <= 4; tick++) {
            basket.update(tick, Map.of(), null, 18);
        }

        assertFalse(basket.known());
    }

    @Test
    public void aRefusedWithdrawalChangesNothing() {
        Basket basket = holding(25, 25, 0);
        basket.withdrawn(1, RED, 0);
        basket.message("You don't have enough inventory space.");
        basket.used(2, Basket.Use.FILL);
        basket.update(2, Map.of(RED, 22), null, 3);

        assertEquals(28, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void aDoubleClickedWithdrawalIsStillCounted() {
        Basket basket = holding(1, 0, 0);
        basket.withdrawn(1, RED, 500);
        basket.withdrawn(1, RED, 500);
        basket.used(2, Basket.Use.FILL);
        basket.message("You don't have enough inventory space to withdraw that many.");
        basket.message("You don't have enough inventory space.");
        basket.update(2, Map.of(), null, 18);

        assertEquals(19, basket.count(RED));
    }

    @Test
    public void withdrawingSomethingElseKeepsTheLogsThatWentStraightIn() {
        Basket basket = holding(0, 0, 0);
        basket.withdrawn(1, RED, 11);
        basket.used(1, Basket.Use.FILL);
        basket.update(1, Map.of(), null, 27);
        basket.banking(3);
        basket.message("You don't have enough inventory space to withdraw that many.");
        basket.update(3, Map.of(), null, 0);

        assertEquals(11, basket.count(RED));
    }

    @Test
    public void aDropFromAWhileAgoIsNotPartOfAFill() {
        Basket basket = holding(0, 8, 0);
        basket.dropped(1, RED);
        basket.update(1, Map.of(RED, 8), null, 1);
        basket.used(3, Basket.Use.FILL);
        basket.update(4, Map.of(), null, 9);

        assertEquals(8, basket.count(RED));
    }

    @Test
    public void aRefusedWithdrawalMeansTheBagWasFullBeforeTheFill() {
        Basket basket = holding(0, 0, 0);
        basket.withdrawn(1, RED, 5);
        basket.withdrawn(2, RED, 5000);
        basket.used(2, Basket.Use.FILL);
        basket.message("You don't have enough inventory space.");
        basket.update(2, Map.of(), null, 5);

        assertEquals(5, basket.count(RED));
    }

    @Test
    public void aRefusedEmptyDoesNotCancelTheFillAfterIt() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(2, Basket.Use.FILL);
        basket.message("You empty as many logs as you can carry.");
        basket.message("You can't empty your basket with no space in your inventory.");
        basket.update(2, Map.of(RED, 26), null, 0);
        basket.update(3, Map.of(), null, 26);

        assertEquals(28, basket.count(RED));
    }

    @Test
    public void aFillAndAnEmptyThatSwapWoodsAreBothCounted() {
        Basket basket = new Basket();
        basket.message("The basket contains: 23 x Maple logs");
        basket.update(1, Map.of(ItemID.MAGIC_LOGS, 24), null, 0);
        basket.used(2, Basket.Use.FILL);
        basket.used(3, Basket.Use.EMPTY);
        basket.message("You empty as many logs as you can carry.");
        basket.update(3, Map.of(ItemID.MAGIC_LOGS, 19, ItemID.MAPLE_LOGS, 5), null, 0);

        assertEquals(18, basket.count(ItemID.MAPLE_LOGS));
        assertEquals(5, basket.count(ItemID.MAGIC_LOGS));
    }

    @Test
    public void aFullBasketEmptiedAtOnceIsNoLongerFull() {
        Basket basket = holding(28, 8, 0);
        basket.used(1, Basket.Use.FILL);
        basket.used(1, Basket.Use.EMPTY);
        basket.message("The basket is full.");
        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 24), null, 0);

        assertEquals(12, basket.count(RED));
    }

    @Test
    public void withdrawnLogsAreNotALaterEmptys() {
        Basket basket = holding(20, 0, 0);
        basket.withdrawn(1, RED, 500);
        basket.used(2, Basket.Use.EMPTY);
        basket.message("You don't have enough inventory space to withdraw that many.");
        basket.update(2, Map.of(RED, 2), null, 0);
        basket.message("You can't empty your basket with no space in your inventory.");
        basket.update(3, Map.of(RED, 2), null, 0);

        assertEquals(20, basket.count(RED));
    }

    @Test
    public void anEmptyTheGameReportsIsCountedWithoutItsOwnClick() {
        Basket basket = holding(5, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.EMPTY);
        basket.message("You empty as many logs as you can carry.");
        basket.message("You erect a redwood totem.");
        basket.update(1, Map.of(RED, 2), null, 1);
        assertEquals(2, basket.count(RED));

        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 3), null, 0);
        assertEquals(1, basket.count(RED));
    }

    @Test
    public void aDroppedLogIsCountedOnceBetweenTwoEmpties() {
        Basket basket = holding(10, 2, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.dropped(2, RED);
        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 2), null, 1);
        assertEquals(9, basket.count(RED));

        basket.used(2, Basket.Use.EMPTY);
        basket.message("You empty as many logs as you can carry.");
        basket.update(3, Map.of(RED, 3), null, 1);
        assertEquals(8, basket.count(RED));
    }

    @Test
    public void anEarlierFillsRefusalDoesNotCancelTheLaterOne() {
        Basket basket = holding(6, 0, 0);
        basket.used(1, Basket.Use.FILL);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(2, Basket.Use.FILL);
        basket.message("You have no logs that can be stored in the basket.");
        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 2), null, 0);
        assertEquals(4, basket.count(RED));

        basket.update(3, Map.of(), null, 2);
        assertEquals(6, basket.count(RED));
    }

    /** Seen in game: a log picked up never reached the bag, and came out with the next Empty. */
    @Test
    public void anOpenBasketTakesInAPickedUpLog() {
        Basket basket = holding(3, 1, 0);
        basket.open = true;
        basket.pickedUp(RED);
        basket.update(2, Map.of(RED, 1), null, 5);
        assertEquals(4, basket.count(RED));

        basket.pickedUp(RED);
        basket.update(3, Map.of(RED, 2), null, 4);
        assertEquals(4, basket.count(RED));
    }

    @Test
    public void aLogPickedUpIntoTheBagIsNotTheBaskets() {
        Basket basket = holding(15, 15, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.pickedUp(RED);
        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 20), null, 0);
        assertEquals(11, basket.count(RED));

        basket = holding(0, 14, 0);
        basket.used(1, Basket.Use.FILL);
        basket.pickedUp(RED);
        basket.update(2, Map.of(RED, 1), null, 15);
        assertEquals(14, basket.count(RED));
    }

    @Test
    public void aLogPickedUpJustAfterEmptyingIsInside() {
        Basket basket = holding(11, 0, 0);
        basket.open = true;
        basket.used(1, Basket.Use.EMPTY);
        basket.message("You empty your basket.");
        basket.pickedUp(RED);
        basket.update(2, Map.of(RED, 11), null, 1);

        assertEquals(1, basket.count(RED));
    }

    @Test
    public void aFillStillCountsWhenBuildingIsClickedAfterAnEmpty() {
        Basket basket = holding(14, 5, 0);
        basket.used(1, Basket.Use.FILL);
        basket.used(2, Basket.Use.EMPTY);
        basket.used(2, Basket.Use.EMPTY);
        basket.cancel(2);
        basket.update(2, Map.of(), null, 5);
        assertEquals(19, basket.count(RED));

        basket.message("You empty as many logs as you can carry.");
        basket.update(3, Map.of(RED, 5), null, 0);
        assertEquals(14, basket.count(RED));
    }

    @Test
    public void moreOfAWoodThanWasCountedMakesTheCountUnknown() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.FILL);
        basket.used(2, Basket.Use.EMPTY);
        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 14, ItemID.MAPLE_LOGS, 11), null, 0);

        assertFalse(basket.known());
    }

    /** Seen in game on 2 January 2027, with both clicked as fast as possible. */
    @Test
    public void aFillHiddenByAnEmptyBasketMessageIsCounted() {
        Basket basket = holding(0, 8, 0);
        basket.used(1, Basket.Use.FILL);
        basket.used(1, Basket.Use.FILL);
        basket.used(1, Basket.Use.EMPTY);
        basket.message("Your basket is empty.");
        basket.message("Your basket is empty.");
        basket.message("You have no logs that can be stored in the basket.");
        basket.update(1, Map.of(), null, 20);
        assertEquals(8, basket.count(RED));

        basket.used(2, Basket.Use.EMPTY);
        basket.message("You empty your basket.");
        basket.message("Your basket is empty.");
        basket.update(2, Map.of(RED, 8), null, 12);
        assertEquals(0, basket.count(RED));
    }

    @Test
    public void aLogPickedUpAsAnInterruptedFillLandsGoesInToo() {
        Basket basket = holding(0, 14, 0);
        basket.used(1, Basket.Use.FILL);
        basket.cancel(1);
        basket.pickedUp(RED);
        basket.update(2, Map.of(), null, 20);

        assertTrue(basket.count(RED) >= 14);
    }

    @Test
    public void depositedLogsAreNotTheFills() {
        Basket basket = new Basket();
        basket.load("known,");
        basket.update(1, Map.of(RED, 4, ItemID.YEW_LOGS, 5), Map.of(), 1);
        basket.deposited(2, ItemID.YEW_LOGS, true);
        basket.used(2, Basket.Use.FILL);
        basket.update(3, Map.of(), null, 10);

        assertEquals(4, basket.count(RED));
        assertEquals(0, basket.count(ItemID.YEW_LOGS));
    }

    @Test
    public void aDropHiddenByAPickUpIsNotMistakenForTheFill() {
        Basket basket = holding(0, 1, 0);
        basket.pickedUp(RED);
        basket.dropped(2, RED);
        basket.update(2, Map.of(RED, 1), null, 5);
        basket.used(3, Basket.Use.FILL);
        basket.update(3, Map.of(), null, 6);

        assertEquals(1, basket.count(RED));
    }

    @Test
    public void twoWoodsWithdrawnAndFilledAtOnceLeaveTheCountUnknown() {
        Basket basket = holding(0, 0, 100);
        basket.withdrawn(2, ItemID.YEW_LOGS, 4);
        basket.withdrawn(2, RED, 2);
        basket.used(2, Basket.Use.FILL);

        assertFalse(basket.known());
    }

    @Test
    public void refusalsOfTwoFillsBeforeAnEmptyDoNotCancelTheFillAfterIt() {
        Basket basket = new Basket();
        basket.load("known," + RED + ":22");
        basket.update(1, Map.of(), null, 26);
        basket.used(2, Basket.Use.FILL);
        basket.used(2, Basket.Use.FILL);
        basket.used(2, Basket.Use.EMPTY);
        basket.update(2, Map.of(), null, 26);
        basket.used(3, Basket.Use.FILL);
        basket.message("You have no logs that can be stored in the basket.");
        basket.message("You have no logs that can be stored in the basket.");
        basket.message("You empty your basket.");
        basket.update(3, Map.of(RED, 22), null, 4);
        basket.update(4, Map.of(), null, 26);

        assertTrue(basket.known());
        assertEquals(22, basket.count(RED));
    }

    @Test
    public void aDropBeforeTheBagIsSeenIsNotTakenFromTheFill() {
        Basket basket = new Basket();
        basket.load("known," + RED + ":10");
        basket.dropped(1, RED);
        basket.update(1, Map.of(RED, 5), null, 20);
        basket.used(2, Basket.Use.FILL);
        basket.update(2, Map.of(), null, 25);

        assertEquals(15, basket.count(RED));
    }

    /** Nothing in the bag's change says which of them it was, so a number would be a guess. */
    @Test
    public void overlappingMovesLeaveTheCountUnknown() {
        Basket basket = holding(8, 0, 100);
        basket.withdrawn(2, RED, 4);
        basket.used(2, Basket.Use.EMPTY);
        basket.update(3, Map.of(RED, 12), null, 10);
        assertFalse("withdrawn and emptied", basket.known());

        basket = holding(3, 5, 0);
        basket.dropped(2, RED);
        basket.used(2, Basket.Use.EMPTY);
        basket.update(3, Map.of(RED, 7), null, 0);
        assertFalse("dropped and emptied", basket.known());
    }

    @Test
    public void anEmptyAnsweredInFullSettlesTheCountDespiteAnOverlap() {
        Basket basket = holding(8, 0, 100);
        basket.withdrawn(2, RED, 4);
        basket.used(2, Basket.Use.EMPTY);
        basket.message("You empty your basket.");
        basket.update(3, Map.of(RED, 12), null, 10);

        assertTrue(basket.known());
        assertEquals(0, basket.count(RED));
    }

    @Test
    public void aWithdrawalThenAFillStaysKnown() {
        Basket basket = holding(0, 0, 100);
        basket.withdrawn(2, RED, 20);
        basket.update(3, Map.of(RED, 20), null, 4);
        basket.used(3, Basket.Use.FILL);
        basket.update(4, Map.of(), null, 24);

        assertTrue(basket.known());
        assertEquals(20, basket.count(RED));
    }

    @Test
    public void depositingABagWithoutLogsDoesNotHideTheFillAfterIt() {
        Basket basket = holding(0, 0, 100);
        basket.deposited(2, RED, true);
        basket.withdrawn(3, RED, 4);
        basket.used(4, Basket.Use.FILL);
        basket.update(4, Map.of(RED, 4), null, 20);
        basket.update(5, Map.of(), null, 24);

        assertTrue(!basket.known() || basket.count(RED) == 4);
    }

    @Test
    public void choppingWithAnOpenBasketLeavesTheCountUnknown() {
        Basket basket = holding(3, 0, 0);
        basket.open = true;
        basket.chopped();
        basket.update(2, Map.of(), null, 5);

        assertFalse(basket.known());
    }

    @Test
    public void aFillLaterOnKeepsTheOneThatWentStraightIn() {
        Basket basket = holding(0, 0, 0);
        basket.withdrawn(1, RED, 7);
        basket.used(1, Basket.Use.FILL);
        basket.update(1, Map.of(), null, 26);
        basket.update(3, Map.of(), null, 26);
        basket.used(4, Basket.Use.FILL);
        basket.message("You have no logs that can be stored in the basket.");
        basket.update(4, Map.of(), null, 26);

        assertEquals(7, basket.count(RED));
    }

    @Test
    public void clickingTheTotemAfterAnEmptyAndAFillKeepsTheEmpty() {
        Basket basket = holding(10, 9, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(2, Basket.Use.FILL);
        basket.cancel(2);
        basket.message("You empty as many logs as you can carry.");
        basket.update(2, Map.of(RED, 16), null, 0);
        basket.update(3, Map.of(), null, 17);

        assertEquals(19, basket.count(RED));
    }

    @Test
    public void withdrawnLogsAreNotAnEarlierEmptys() {
        Basket basket = holding(4, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.update(2, Map.of(), null, 24);
        basket.withdrawn(10, RED, 500);
        basket.update(10, Map.of(RED, 24), null, 0);

        assertEquals(4, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void aFillAfterTheWithdrawalArrivedCountsOnce() {
        Basket basket = holding(0, 0, 0);
        basket.withdrawn(1, RED, 500);
        basket.message("You don't have enough inventory space to withdraw that many.");
        basket.update(1, Map.of(RED, 25), null, 0);
        basket.used(2, Basket.Use.FILL);
        basket.update(2, Map.of(), null, 25);

        assertEquals(25, basket.count(RED));
    }

    @Test
    public void aFillAfterADoubleClickedEmptyStillCounts() {
        Basket basket = holding(1, 6, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.FILL);
        basket.message("You empty your basket.");
        basket.message("Your basket is empty.");
        basket.update(2, Map.of(), null, 1);

        assertEquals(7, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void aFullBagIsUsedUpBeforeTheBasketIsEmptied() {
        Gear.Supplies shields = new Gear.Supplies(
                Tier.REDWOOD,
                ValeMasterConfig.Method.FLETCH,
                Tier.REDWOOD.decorations.stream()
                        .filter(d -> d.logs == 2)
                        .findFirst()
                        .orElseThrow());
        TotemState carved = new TotemState(5, new int[] {11, 12, 14}, 1, new int[] {2, 3, 5}, 0, 0);

        assertEquals(Planner.Action.BUILD, useUp(TotemState.EMPTY, shields, 2, 3).action);
        assertEquals(Planner.Action.DECORATE, useUp(carved, shields, 2, 3).action);
        assertEquals(Planner.Action.FLETCH, useUp(carved, shields, 0, 3).action);
        assertEquals(1, useUp(carved, shields, 0, 3).toFletch);
        assertNull(useUp(carved, shields, 0, 1));
        assertNull(useUp(TotemState.EMPTY, shields, 2, 0));
    }

    private static Planner.Step useUp(TotemState totem, Gear.Supplies supplies, int decorations, int logs) {
        return Planner.useUp(Site.SEVEN, totem, supplies, decorations, logs);
    }

    @Test
    public void theSecondOfADoubleClickedEmptyMovesNothing() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.EMPTY);
        basket.message("You empty as many logs as you can carry.");
        basket.message("You can't empty your basket with no space in your inventory.");
        basket.update(2, Map.of(RED, 18), null, 0);
        assertEquals(10, basket.count(RED));

        // Withdrawn from the bank straight after.
        basket.update(3, Map.of(RED, 19), null, 0);
        assertEquals(10, basket.count(RED));
        assertTrue(basket.known());
    }

    /** A totem is often clicked before the filled logs have gone. */
    @Test
    public void clickingATotemStraightAfterFillKeepsTheCount() {
        Basket basket = holding(0, 20, 0);
        basket.used(1, Basket.Use.FILL);
        basket.cancel(1);
        basket.update(2, Map.of(), null, 1);

        assertEquals(20, basket.count(RED));
    }

    @Test
    public void logsUsedAfterAFillAreNotTakenForIt() {
        Basket basket = holding(0, 20, 0);
        basket.used(1, Basket.Use.FILL);
        basket.cancel(1);
        basket.update(2, Map.of(RED, 18), null, 1);

        assertEquals(0, basket.count(RED));
    }

    @Test
    public void aTotemBuiltInTheSameTickDoesNotUpsetTheCount() {
        Basket filled = holding(0, 20, 0);
        filled.used(1, Basket.Use.FILL);
        filled.message("You erect a redwood totem.");
        filled.update(2, Map.of(), null, 1);
        assertEquals(19, filled.count(RED));

        Basket emptied = holding(28, 18, 0);
        emptied.used(1, Basket.Use.EMPTY);
        emptied.message("You erect a redwood totem.");
        emptied.message("You empty as many logs as you can carry.");
        emptied.update(2, Map.of(RED, 18), null, 0);
        assertEquals(27, emptied.count(RED));
    }

    /** Fletching is often clicked before the emptied logs have arrived. */
    @Test
    public void usingTheKnifeStraightAfterEmptyKeepsTheCount() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.cancel(0);
        basket.update(2, Map.of(RED, 18), null, 0);

        assertEquals(10, basket.count(RED));
    }

    @Test
    public void aMiscountIsLoggedWhenTheBasketShowsItsContents() {
        List<String> lines = new ArrayList<>();
        Basket emptied = holding(28, 0, 0);
        emptied.trace = lines::add;
        emptied.used(1, Basket.Use.EMPTY);
        emptied.update(2, Map.of(RED, 10), null, 1);
        assertTrue(lines.contains("basket mismatch counted=28 actual=10"));

        lines.clear();
        Basket told = holding(28, 0, 0);
        told.trace = lines::add;
        told.message("You empty your basket.");
        told.update(2, Map.of(RED, 2), null, 1);
        assertTrue(lines.contains("basket mismatch counted=28 actual=2"));
    }

    /** Both clicks can land before the first one's logs have moved. */
    @Test
    public void fillAndEmptyClickedTogetherBothCount() {
        Basket basket = holding(11, 17, 0);
        basket.used(1, Basket.Use.FILL);
        basket.used(1, Basket.Use.EMPTY);
        basket.update(2, Map.of(), null, 1);
        basket.update(3, Map.of(RED, 17), null, 0);
        assertEquals(11, basket.count(RED));
        assertTrue(basket.known());

        basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.FILL);
        basket.update(2, Map.of(RED, 17), null, 0);
        assertEquals(11, basket.count(RED));
        basket.update(3, Map.of(), null, 1);
        assertEquals(28, basket.count(RED));
    }

    @Test
    public void basketMessagesAreExactAndSurviveASave() {
        Basket tracked = new Basket();
        tracked.message("The basket contains: 5 x Redwood logs, 2 x Magic logs.");
        Basket loaded = new Basket();
        loaded.load(tracked.save());

        assertTrue(loaded.known());
        assertEquals(5, loaded.count(ItemID.REDWOOD_LOGS));
        assertEquals(7, loaded.total());

        loaded.message("Your basket is empty.");
        assertEquals(0, loaded.total());
    }

    @Test
    public void laysOutInventoryBesideWornItems() {
        int[] layout = BankLayout.of(
                List.of(new int[] {BankLayout.wornPosition(1, "Graceful top"), 1}), List.of(2, 3, 4, 5, 6));

        assertEquals(1, layout[17]);
        assertEquals(2, layout[4]);
        assertEquals(6, layout[12]);
        assertEquals(-1, layout[0]);
    }

    @Test
    public void stocksUpByAlternatingWithdrawAndFill() {
        assertEquals(Planner.Action.WITHDRAW_LOGS, Planner.loading(0, 0, 25, 500));
        assertEquals(Planner.Action.FILL_BASKET, Planner.loading(25, 0, 0, 475));
        assertEquals(Planner.Action.WITHDRAW_LOGS, Planner.loading(0, 25, 25, 475));
        assertEquals(Planner.Action.FILL_BASKET, Planner.loading(25, 25, 0, 450));
        assertEquals(Planner.Action.WITHDRAW_LOGS, Planner.loading(22, 28, 3, 450));
        assertNull(Planner.loading(25, 28, 0, 447));
    }

    @Test
    public void aWithdrawalLandingAfterAFillClickIsNotTakenForTheBasket() {
        Basket tracked = new Basket();
        tracked.load("known," + ItemID.REDWOOD_LOGS + ":24");
        // The bank closed before it could report the log leaving it.
        Map<Integer, Integer> bank = Map.of(ItemID.REDWOOD_LOGS, 500);
        tracked.update(1, Map.of(), bank, 1);
        tracked.used(1, Basket.Use.FILL);
        tracked.update(2, Map.of(ItemID.REDWOOD_LOGS, 1), bank, 1);
        assertEquals(24, tracked.total());

        tracked.update(3, Map.of(), bank, 1);
        assertEquals(25, tracked.total());
    }

    @Test
    public void onTheWayItSaysToRunThenFletch() {
        Planner.Step step = new Planner.Step(Planner.Action.BUILD, Site.SEVEN, 4);

        assertEquals(Planner.Cue.RUN, Planner.cue(step, BANK, false, false));
        assertEquals(Planner.Cue.FLETCH_NOW, Planner.cue(step, BANK, true, false));
        assertEquals(Planner.Cue.KEEP_RUNNING, Planner.cue(step, BANK, true, true));
        assertEquals(Planner.Cue.NONE, Planner.cue(step, Site.SEVEN.location, true, false));
    }

    @Test
    public void aSlowFillStillCounts() {
        Basket tracked = new Basket();
        Map<Integer, Integer> full = Map.of(ItemID.REDWOOD_LOGS, 26);
        tracked.update(896, full, null, 1);
        tracked.used(896, Basket.Use.OTHER);
        tracked.update(897, full, null, 1);
        tracked.update(908, Map.of(), null, 1);
        assertEquals(26, tracked.total());

        tracked.update(909, Map.of(ItemID.REDWOOD_LOGS, 5), null, 1);
        tracked.update(910, Map.of(), null, 1);
        assertEquals(26, tracked.total());
    }

    @Test
    public void loggingUsedByHandAfterABasketClickIsNotCounted() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(ItemID.REDWOOD_LOGS, 5), null, 1);
        tracked.used(1, Basket.Use.OTHER);
        tracked.cancel(0);
        tracked.update(2, Map.of(ItemID.REDWOOD_LOGS, 4), null, 1);

        assertEquals(0, tracked.total());
    }

    /** Walking round a cliff makes flowers on the other side look near, then far, then near again. */
    @Test
    public void flowersDroppedForBeingTooFarAreNotChosenAgain() {
        WorldPoint totem = new WorldPoint(1398, 3329, 0);
        List<WorldPoint> flowers = List.of(new WorldPoint(1422, 3317, 0), new WorldPoint(1422, 3314, 0));
        WorldPoint near = new WorldPoint(1418, 3342, 0);
        TrailRoute route = new TrailRoute();
        int detour = 24 + 3 + 24 - 20;
        route.update(flowers, near, totem, detour + 6);
        assertEquals(2, route.remaining().size());

        route.update(flowers, new WorldPoint(1405, 3352, 0), totem, 1);
        assertTrue(route.remaining().isEmpty());
        route.update(flowers, near, totem, detour + 6);
        assertTrue(route.remaining().isEmpty());

        route.update(flowers, near, new WorldPoint(1398, 3328, 0), detour + 7);
        assertEquals(2, route.remaining().size());
    }

    @Test
    public void routesThroughBothFlowersOfANearbyTrail() {
        WorldPoint start = new WorldPoint(100, 100, 0);
        WorldPoint totem = new WorldPoint(140, 100, 0);
        WorldPoint near = new WorldPoint(110, 104, 0);
        WorldPoint far = new WorldPoint(118, 104, 0);
        TrailRoute route = new TrailRoute();

        route.update(List.of(far, near), start, totem, 15);
        assertEquals(List.of(near, far), route.remaining());

        route.update(List.of(far), near, totem, 15);
        assertEquals(List.of(far), route.remaining());

        route.update(List.of(), far, totem, 15);
        assertTrue(route.remaining().isEmpty());
    }

    @Test
    public void ignoresATrailTooFarOutOfTheWay() {
        TrailRoute route = new TrailRoute();

        route.update(
                List.of(new WorldPoint(110, 140, 0), new WorldPoint(114, 140, 0)),
                new WorldPoint(100, 100, 0),
                new WorldPoint(140, 100, 0),
                15);

        assertTrue(route.remaining().isEmpty());
    }

    @Test
    public void aFillThatLeavesLogsBehindMeansTheBasketIsFull() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(ItemID.REDWOOD_LOGS, 25), null, 0);
        tracked.used(1, Basket.Use.FILL);
        tracked.update(2, Map.of(ItemID.REDWOOD_LOGS, 22), null, 1);

        assertTrue(tracked.known());
        assertEquals(28, tracked.total());
    }

    @Test
    public void anEmptyIntoAFullInventoryLeavesTheCountUnsure() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(), null, 1);
        tracked.used(1, Basket.Use.EMPTY);
        tracked.update(2, Map.of(ItemID.REDWOOD_LOGS, 19), null, 0);
        assertTrue(!tracked.known());

        tracked.used(2, Basket.Use.EMPTY);
        tracked.update(3, Map.of(ItemID.REDWOOD_LOGS, 27), null, 1);
        assertTrue(tracked.known());
        assertEquals(0, tracked.total());
    }

    @Test
    public void aTotemOfAnotherWoodIsCarvedThenLeftToFall() {
        // maple, with only magic carried
        totems.put(Site.SEVEN, totem(3, new int[3], 0, 0));
        assertEquals(Planner.Action.CARVE, next(null, Site.SEVEN.location, CARRIED, 0).action);

        totems.put(Site.SEVEN, totem(3, new int[] {11, 12, 14}, 0, 0));
        Planner.Step step = next(Site.SEVEN, Site.SEVEN.location, CARRIED, 0);
        assertEquals(Planner.Action.BUILD, step.action);
        assertEquals(Site.SIX, step.site);
    }

    @Test
    public void aTotemOfAnotherWoodTakesWhatFitsItFromTheBag() {
        totems.put(Site.SEVEN, totem(3, new int[] {11, 12, 14}, 2, 0));
        Map<Integer, Integer> carried = new java.util.HashMap<>(CARRIED);
        carried.put(ItemID.MAPLE_SHIELD, 2);

        Planner.Step step = next(null, Site.SEVEN.location, carried, 0);

        assertEquals(Planner.Action.DECORATE, step.action);
        assertEquals(Site.SEVEN, step.site);
        assertEquals(0, step.making());
    }

    @Test
    public void nobodySetsOutShortOfSuppliesToCarveAnotherWood() {
        totems.put(Site.SEVEN, totem(3, new int[3], 0, 0));
        Gear.Supplies magic =
                Gear.supplies(CARRIED, 99, ValeMasterConfig.Method.AUTO, null, ValeMasterConfig.FletchFor.FEWEST_LOGS);

        assertEquals(Planner.Action.BANK, Planner.next(totems, null, null, BANK, magic, Map.of(), 99, 0, 0).action);
    }

    @Test
    public void theEndOfALoadStillFinishesTheTotem() {
        totems.put(Site.SEVEN, totem(5, new int[] {11, 12, 14}, 2, 0));
        Map<Integer, Integer> rest = Map.of(ItemID.UNSTRUNG_MAGIC_LONGBOW, 3);

        assertNull(Gear.supplies(rest, 99, ValeMasterConfig.Method.AUTO, null, ValeMasterConfig.FletchFor.FEWEST_LOGS));
        assertEquals(
                Planner.Action.DECORATE,
                Planner.next(
                                totems,
                                null,
                                null,
                                Site.SEVEN.location,
                                Gear.leftovers(
                                        rest,
                                        99,
                                        ValeMasterConfig.Method.AUTO,
                                        null,
                                        ValeMasterConfig.FletchFor.FEWEST_LOGS),
                                rest,
                                99,
                                0,
                                0)
                        .action);
    }

    @Test
    public void onlyPremadeNeverFallsBackToFletching() {
        ValeMasterConfig.Method premade = ValeMasterConfig.Method.PREMADE;
        ValeMasterConfig.FletchFor fewest = ValeMasterConfig.FletchFor.FEWEST_LOGS;
        assertNull(Gear.leftovers(Map.of(ItemID.MAPLE_LOGS, 20), 99, premade, null, fewest));

        Gear.Supplies held =
                Gear.leftovers(Map.of(ItemID.MAPLE_LOGS, 20, ItemID.OAK_SHORTBOW, 2), 99, premade, null, fewest);
        assertEquals(Tier.OAK, held.tier);
        assertEquals(premade, held.method);
    }

    @Test
    public void theShortfallNamesWhatIsMissing() {
        ValeMasterConfig.Method premade = ValeMasterConfig.Method.PREMADE;
        Map<Integer, Integer> logs = Map.of(ItemID.MAPLE_LOGS, 3);
        assertEquals(
                "Not enough maple logs",
                Gear.shortfall(
                        logs, 99, ValeMasterConfig.Method.AUTO, Tier.MAPLE, ValeMasterConfig.FletchFor.FEWEST_LOGS));
        assertEquals(
                "You need 4 premade maple items",
                Gear.shortfall(logs, 99, premade, Tier.MAPLE, ValeMasterConfig.FletchFor.FEWEST_LOGS));
        assertEquals(
                "You need 4 premade items of one wood",
                Gear.shortfall(logs, 99, premade, null, ValeMasterConfig.FletchFor.FEWEST_LOGS));
        assertEquals(
                "You need a log to build with",
                Gear.shortfall(
                        Map.of(ItemID.OAK_SHORTBOW, 4), 99, premade, null, ValeMasterConfig.FletchFor.FEWEST_LOGS));
    }

    @Test
    public void emptyingThroughTheCheckDialogIsCounted() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(), null, 1);
        tracked.message("The basket contains: 12 x Oak logs.");
        tracked.update(2, Map.of(), null, 1);
        tracked.update(9, Map.of(ItemID.OAK_LOGS, 12), null, 1);

        assertTrue(tracked.known());
        assertEquals(0, tracked.total());
    }

    @Test
    public void aFillThatDoesNothingIsNotTakenToMeanFull() {
        Basket tracked = new Basket();
        Map<Integer, Integer> inventory = Map.of(ItemID.REDWOOD_LOGS, 25);
        tracked.update(1, inventory, null, 0);
        tracked.used(1, Basket.Use.FILL);
        for (int tick = 2; tick < 60; tick++) {
            tracked.update(tick, inventory, null, 0);
        }

        assertEquals(0, tracked.total());
    }

    @Test
    public void fillingMoreThanThereWasRoomForCorrectsTheCount() {
        Basket tracked = new Basket();
        tracked.message("The basket contains: 28 x Redwood logs.");
        tracked.cancel(0);
        tracked.update(1, Map.of(ItemID.REDWOOD_LOGS, 25), null, 0);
        tracked.used(1, Basket.Use.FILL);
        tracked.update(2, Map.of(), null, 1);

        assertTrue(!tracked.known());
        assertEquals(25, tracked.total());
    }

    @Test
    public void aThinLoadOnlySuggestsBankingWhileItCanStillBuild() {
        for (Site site : Site.values()) {
            totems.put(site, totem(5, new int[] {11, 12, 14}, 4, 0));
        }
        Gear.Supplies redwood = new Gear.Supplies(
                Tier.REDWOOD,
                ValeMasterConfig.Method.FLETCH,
                Tier.REDWOOD.toFletch(99, ValeMasterConfig.FletchFor.FEWEST_LOGS));
        Map<Integer, Integer> few = Map.of(ItemID.REDWOOD_LOGS, 10);

        Planner.Step thin = Planner.next(totems, null, null, Site.SEVEN.location, redwood, few, 99, 0, 0);
        assertTrue(thin.action != Planner.Action.BANK && thin.topUp);
        assertTrue(!Planner.next(totems, null, null, Site.SEVEN.location, redwood, few, 99, 0, 28).topUp);
        assertEquals(
                Planner.Action.BANK,
                Planner.next(totems, null, null, Site.SEVEN.location, redwood, Map.of(), 99, 0, 0).action);
    }

    @Test
    public void aFlowerPassedByIsDroppedForGood() {
        TrailRoute route = new TrailRoute();
        WorldPoint first = new WorldPoint(1400, 3300, 0);
        WorldPoint second = new WorldPoint(1404, 3300, 0);
        WorldPoint target = new WorldPoint(1440, 3300, 0);
        route.update(Set.of(first, second), new WorldPoint(1390, 3300, 0), target, 15);
        assertEquals(2, route.remaining().size());

        route.update(Set.of(second), first, target, 15);
        assertEquals(List.of(second), route.remaining());
        route.update(Set.of(second), first, target, 15);

        route.update(Set.of(second), new WorldPoint(1420, 3300, 0), target, 15);
        assertTrue(route.remaining().isEmpty());
    }

    @Test
    public void theDetourIsMeasuredAlongRealRoutes() {
        TrailCompare compare = new TrailCompare();
        WorldPoint player = new WorldPoint(1390, 3300, 0);
        List<WorldPoint> flowers = List.of(new WorldPoint(1400, 3300, 0));
        WorldPoint target = new WorldPoint(1440, 3300, 0);
        assertTrue(compare.update(flowers, target, player).isEmpty());
        List<Map<String, Object>> queries = compare.update(flowers, target, player);
        assertEquals(3, queries.size());

        int[] lengths = {20, 12, 17};
        for (int i = 0; i < queries.size(); i++) {
            compare.result(
                    Map.of("id", queries.get(i).get("id"), "path", java.util.Collections.nCopies(lengths[i], player)));
        }
        assertEquals(8, compare.extra());
        // By way of the flower: the first leg and then the second.
        assertEquals(29, compare.ahead(player).size());
    }

    @Test
    public void logsComeOutOfTheBasketBeforeBuilding() {
        Gear.Supplies redwood = new Gear.Supplies(
                Tier.REDWOOD,
                ValeMasterConfig.Method.FLETCH,
                Tier.REDWOOD.toFletch(99, ValeMasterConfig.FletchFor.FEWEST_LOGS));
        Map<Integer, Integer> noLogs = Map.of();

        assertEquals(
                Planner.Action.EMPTY_BASKET, Planner.next(totems, null, null, BANK, redwood, noLogs, 99, 0, 28).action);
    }

    @Test
    public void aRejectedPairIsNotChosenAgainForTheSameTotem() {
        TrailRoute route = new TrailRoute();
        Set<WorldPoint> flowers = Set.of(new WorldPoint(1400, 3300, 0), new WorldPoint(1404, 3300, 0));
        WorldPoint player = new WorldPoint(1390, 3300, 0);
        WorldPoint target = new WorldPoint(1440, 3300, 0);
        route.update(flowers, player, target, 8);
        assertEquals(2, route.remaining().size());

        route.reject();
        route.update(flowers, player, target, 8);
        assertTrue(route.remaining().isEmpty());

        route.update(flowers, player, new WorldPoint(1440, 3310, 0), 8);
        assertEquals(2, route.remaining().size());
    }

    @Test
    public void fletchesAheadOnlyAsFarAsCostsNoTotem() {
        Gear.Supplies redwood = new Gear.Supplies(
                Tier.REDWOOD,
                ValeMasterConfig.Method.FLETCH,
                Tier.REDWOOD.toFletch(99, ValeMasterConfig.FletchFor.FEWEST_LOGS));
        int bow = redwood.decoration.id;

        // Fourteen logs' worth covers two totems, so eight decorations: four made and four more.
        Planner.Step step =
                Planner.next(totems, null, null, BANK, redwood, Map.of(ItemID.REDWOOD_LOGS, 8, bow, 4), 99, 0, 2);
        assertEquals(0, step.toFletch);
        assertEquals(4, step.spare);

        // Only enough for one totem.
        assertEquals(
                0,
                Planner.next(totems, null, null, BANK, redwood, Map.of(ItemID.REDWOOD_LOGS, 3, bow, 4), 99, 0, 0)
                        .spare);
    }

    @Test
    public void aShortcutIsNamedWithoutItsObjectId() {
        TrailCompare compare = new TrailCompare();
        WorldPoint player = new WorldPoint(1390, 3300, 0);
        compare.update(List.of(), new WorldPoint(1440, 3300, 0), player);
        Object id = compare.update(List.of(), new WorldPoint(1440, 3300, 0), player)
                .get(0)
                .get("id");

        compare.result(Map.of(
                "id",
                id,
                "path",
                List.of(player),
                "transports",
                List.of(Map.of(
                        "origin",
                        player,
                        "destination",
                        new WorldPoint(1396, 3300, 0),
                        "objectInfo",
                        "Walk-across Log balance 55916"))));

        assertEquals("Walk-across Log balance", compare.jumpFrom(player));
    }

    @Test
    public void wearsOneColourOfGracefulRarestWhenEquallyComplete() {
        Map<Integer, Integer> items = new java.util.HashMap<>();
        items.put(ItemID.ZEAH_GRACEFUL_HOOD_KOUREND, 1);
        items.put(ItemID.ZEAH_GRACEFUL_TOP_KOUREND, 1);
        items.put(ItemID.GRACEFUL_HOOD_HALLOWED, 1);
        items.put(ItemID.GRACEFUL_TOP_HALLOWED, 1);
        assertEquals(Integer.valueOf(ItemID.GRACEFUL_HOOD_HALLOWED), Graceful.piece(items, 0));

        // A third white piece makes white the fuller set, black gaps or not.
        items.put(ItemID.ZEAH_GRACEFUL_LEGS_KOUREND, 1);
        assertEquals(Integer.valueOf(ItemID.ZEAH_GRACEFUL_HOOD_KOUREND), Graceful.piece(items, 0));
        assertNull(Graceful.piece(items, 3));
    }

    @Test
    public void anAgilityCapeBeatsAGracefulOneWhateverTheOutfit() {
        Map<String, Integer> names = Map.of("Graceful cape", 1, "Agility cape", 2);

        for (ValeMasterConfig.Outfit outfit : ValeMasterConfig.Outfit.values()) {
            Set<Integer> chosen = Gear.equipment(Map.of(), names, 99, outfit);
            assertTrue(chosen.contains(2) && !chosen.contains(1));
        }
    }

    @Test
    public void aMaxCapeCountsAsAnAgilityCape() {
        Map<String, Integer> names = Map.of("Graceful cape", 1, "Agility cape", 2, "Max cape", 3);

        for (ValeMasterConfig.Outfit outfit : ValeMasterConfig.Outfit.values()) {
            Set<Integer> chosen = Gear.equipment(Map.of(), names, 99, outfit);
            assertTrue(chosen.contains(3) && !chosen.contains(1) && !chosen.contains(2));
        }
    }

    @Test
    public void stringsOnlyTheBowsTheTotemWouldTake() {
        TotemState empty = TotemState.EMPTY;
        int u = ItemID.UNSTRUNG_MAGIC_LONGBOW;
        int done = ItemID.MAGIC_LONGBOW;
        Planner.Step build = new Planner.Step(Planner.Action.BUILD, Site.SEVEN, 0, 5);

        // the totem takes every decoration of the first kind, here the unstrung bows
        int[] mixed = {ItemID.KNIFE, u, done, -1, u, done, u, u};
        assertEquals(4, Planner.string(build, empty, Tier.MAGIC, BANK, mixed, 100).stringing);
        assertEquals(1, Planner.string(build, empty, Tier.MAGIC, BANK, mixed, 1).stringing);
        int[] strungFirst = {done, done, done, done, u, u};
        assertEquals(0, Planner.string(build, empty, Tier.MAGIC, BANK, strungFirst, 100).stringing);
        Planner.Step needsFletching = new Planner.Step(Planner.Action.BUILD, Site.SEVEN, 2);
        assertEquals(0, Planner.string(needsFletching, empty, Tier.MAGIC, BANK, mixed, 100).stringing);
    }

    @Test
    public void saysToStringBeforeDecorating() {
        int u = ItemID.UNSTRUNG_MAGIC_LONGBOW;
        int[] bows = {u, u, u, u, u, u};
        Planner.Step decorate = new Planner.Step(Planner.Action.DECORATE, Site.SEVEN, 0);
        TotemState empty = TotemState.EMPTY;

        Planner.Step there = Planner.string(decorate, empty, Tier.MAGIC, Site.SEVEN.location, bows, 100);
        assertEquals(Planner.Action.STRING, there.action);
        assertEquals(4, there.stringing);
        // With nothing on the spool there is nothing to say.
        assertEquals(
                Planner.Action.DECORATE,
                Planner.string(decorate, empty, Tier.MAGIC, Site.SEVEN.location, bows, 0).action);
    }

    @Test
    public void knowsWhenTheRouteTeleportsWithTheWhistle() {
        TrailCompare compare = new TrailCompare();
        compare.update(List.of(), BANK, BANK);
        Object id = compare.update(List.of(), BANK, BANK).get(0).get("id");
        WorldPoint landing = BANK.dx(100);
        compare.result(Map.of(
                "id", id,
                "path", List.of(BANK, landing),
                "transports",
                        List.of(Map.of(
                                "origin", BANK,
                                "destination", landing,
                                "displayInfo", "Quetzal whistle: Auburnvale"))));

        assertTrue(compare.uses("whistle", BANK));
        assertFalse(compare.uses("pendant of ates", BANK));
    }

    @Test
    public void aTeleportOnlyOnTheRouteNotDrawnIsIgnored() {
        TrailCompare compare = new TrailCompare();
        List<WorldPoint> flowers = List.of(BANK.dx(10));
        WorldPoint target = BANK.dx(100);
        compare.update(flowers, target, BANK);
        List<Map<String, Object>> queries = compare.update(flowers, target, BANK);
        WorldPoint jetty = BANK.dy(3);
        compare.result(Map.of(
                "id", queries.get(0).get("id"),
                "path", List.of(BANK, jetty, target),
                "transports",
                        List.of(Map.of(
                                "origin", jetty,
                                "destination", target,
                                "displayInfo", "Quetzal whistle: Auburnvale"))));
        compare.result(Map.of("id", queries.get(1).get("id"), "path", List.of(BANK, BANK.dx(10))));
        compare.result(Map.of("id", queries.get(2).get("id"), "path", List.of(BANK.dx(10), target)));

        assertFalse(compare.uses("whistle", BANK));
    }

    @Test
    public void aTeleportAlreadyTakenIsNoLongerWanted() {
        TrailCompare compare = new TrailCompare();
        WorldPoint landing = BANK.dx(80);
        WorldPoint target = BANK.dx(100);
        compare.update(List.of(), target, BANK);
        List<Map<String, Object>> queries = compare.update(List.of(), target, BANK);
        compare.result(Map.of(
                "id", queries.get(0).get("id"),
                "path", List.of(BANK, landing, target),
                "transports",
                        List.of(Map.of(
                                "origin", BANK,
                                "destination", landing,
                                "displayInfo", "Quetzal whistle: Auburnvale"))));

        assertTrue(compare.uses("whistle", BANK));
        assertFalse(compare.uses("whistle", landing));
    }
}
