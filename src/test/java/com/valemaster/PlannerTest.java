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
        tracked.update(1, Map.of(ItemID.MAGIC_LOGS, 20), Map.of(ItemID.MAGIC_LOGS, 100), true);
        tracked.used(1, Basket.Use.OTHER);
        tracked.update(2, Map.of(), Map.of(ItemID.MAGIC_LOGS, 100), true);
        assertEquals(20, tracked.total());

        tracked.used(2, Basket.Use.OTHER);
        tracked.update(3, Map.of(), Map.of(ItemID.MAGIC_LOGS, 120), true);
        assertEquals(0, tracked.total());
    }

    @Test
    public void ordinaryBankingLeavesTheBasketAlone() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(), Map.of(ItemID.MAGIC_LOGS, 100), true);
        tracked.used(1, Basket.Use.OTHER);
        tracked.update(2, Map.of(ItemID.MAGIC_LOGS, 20), Map.of(ItemID.MAGIC_LOGS, 80), true);

        assertEquals(0, tracked.total());
    }

    @Test
    public void clickingEmptyAgainDoesNotLoseWhatTheFirstClickTook() {
        Basket tracked = new Basket();
        int logs = ItemID.REDWOOD_LOGS;
        tracked.load("known," + logs + ":28");
        tracked.update(1, Map.of(), null, true);
        tracked.used(1, Basket.Use.EMPTY);
        tracked.message("You empty as many logs as you can carry.");
        tracked.message("You can't empty your basket with no space in your inventory.");
        tracked.update(2, Map.of(logs, 7), null, false);

        assertEquals(21, tracked.count(logs));
    }

    private static final int RED = ItemID.REDWOOD_LOGS;

    private static Basket holding(int count, int inBag, int inBank) {
        Basket basket = new Basket();
        basket.load("known," + RED + ":" + count);
        basket.update(1, Map.of(RED, inBag), Map.of(RED, inBank), true);
        return basket;
    }

    /** Fill clicked in the tick of a withdrawal, which the bank only reports once reopened. */
    @Test
    public void aLateBankReportIsNotPartOfAFill() {
        Basket basket = holding(2, 0, 100);
        basket.used(1, Basket.Use.FILL);
        basket.update(2, Map.of(RED, 25), Map.of(RED, 100), true);
        basket.update(3, Map.of(), Map.of(RED, 75), true);

        assertEquals(27, basket.count(RED));
        assertTrue(basket.known());
    }

    /** An Empty that could not move anything must not stay pending and take the next withdrawal for its own. */
    @Test
    public void aFailedEmptyDoesNotClaimALaterWithdrawal() {
        Basket basket = holding(28, 0, 100);
        basket.used(1, Basket.Use.EMPTY);
        basket.message("You can't empty your basket with no space in your inventory.");
        basket.update(2, Map.of(), Map.of(RED, 100), false);
        // The bank reports the withdrawal later than the inventory does.
        basket.update(10, Map.of(RED, 23), Map.of(RED, 100), true);

        assertEquals(28, basket.count(RED));
    }

    @Test
    public void aWithdrawalReportedByBothAtOnceIsNotAFill() {
        Basket basket = holding(2, 0, 100);
        basket.used(1, Basket.Use.FILL);
        basket.update(2, Map.of(RED, 25), Map.of(RED, 75), true);
        basket.update(3, Map.of(), Map.of(RED, 75), true);

        assertEquals(27, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void fillingAFullBasketLeavesItKnownAndFull() {
        Basket basket = holding(28, 5, 0);
        basket.used(1, Basket.Use.FILL);
        basket.message("The basket is full.");
        basket.update(2, Map.of(RED, 5), null, true);

        assertEquals(28, basket.count(RED));
        assertTrue(basket.known());
    }

    @Test
    public void anExpiredClickClaimsNothing() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.update(40, Map.of(), null, true);
        basket.update(41, Map.of(RED, 10), null, true);

        assertEquals(28, basket.count(RED));
    }

    @Test
    public void emptyingPartWayKeepsTheRest() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.update(2, Map.of(RED, 18), null, false);

        assertEquals(10, basket.count(RED));
        assertTrue(basket.known());
    }

    /** Fletching is often clicked before the emptied logs have arrived. */
    @Test
    public void usingTheKnifeStraightAfterEmptyKeepsTheCount() {
        Basket basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.cancel();
        basket.update(2, Map.of(RED, 18), null, false);

        assertEquals(10, basket.count(RED));
    }

    @Test
    public void aMiscountIsLoggedWhenTheBasketShowsItsContents() {
        List<String> lines = new ArrayList<>();
        Basket emptied = holding(28, 0, 0);
        emptied.trace = lines::add;
        emptied.used(1, Basket.Use.EMPTY);
        emptied.update(2, Map.of(RED, 10), null, true);
        assertTrue(lines.contains("basket mismatch counted=28 actual=10"));

        lines.clear();
        Basket told = holding(28, 0, 0);
        told.trace = lines::add;
        told.message("You empty your basket.");
        told.update(2, Map.of(RED, 2), null, true);
        assertTrue(lines.contains("basket mismatch counted=28 actual=2"));
    }

    /** Both clicks can land before the first one's logs have moved. */
    @Test
    public void fillAndEmptyClickedTogetherBothCount() {
        Basket basket = holding(11, 17, 0);
        basket.used(1, Basket.Use.FILL);
        basket.used(1, Basket.Use.EMPTY);
        basket.update(2, Map.of(), null, true);
        basket.update(3, Map.of(RED, 17), null, false);
        assertEquals(11, basket.count(RED));
        assertTrue(basket.known());

        basket = holding(28, 0, 0);
        basket.used(1, Basket.Use.EMPTY);
        basket.used(1, Basket.Use.FILL);
        basket.update(2, Map.of(RED, 17), null, false);
        assertEquals(11, basket.count(RED));
        basket.update(3, Map.of(), null, true);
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
        tracked.update(1, Map.of(), bank, true);
        tracked.used(1, Basket.Use.FILL);
        tracked.update(2, Map.of(ItemID.REDWOOD_LOGS, 1), bank, true);
        assertEquals(24, tracked.total());

        tracked.update(3, Map.of(), bank, true);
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
        tracked.update(896, full, null, true);
        tracked.used(896, Basket.Use.OTHER);
        tracked.update(897, full, null, true);
        tracked.update(908, Map.of(), null, true);
        assertEquals(26, tracked.total());

        tracked.update(909, Map.of(ItemID.REDWOOD_LOGS, 5), null, true);
        tracked.update(910, Map.of(), null, true);
        assertEquals(26, tracked.total());
    }

    @Test
    public void loggingUsedByHandAfterABasketClickIsNotCounted() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(ItemID.REDWOOD_LOGS, 5), null, true);
        tracked.used(1, Basket.Use.OTHER);
        tracked.cancel();
        tracked.update(2, Map.of(ItemID.REDWOOD_LOGS, 4), null, true);

        assertEquals(0, tracked.total());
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
        tracked.update(1, Map.of(ItemID.REDWOOD_LOGS, 25), null, false);
        tracked.used(1, Basket.Use.FILL);
        tracked.update(2, Map.of(ItemID.REDWOOD_LOGS, 22), null, true);

        assertTrue(tracked.known());
        assertEquals(28, tracked.total());
    }

    @Test
    public void anEmptyIntoAFullInventoryLeavesTheCountUnsure() {
        Basket tracked = new Basket();
        tracked.update(1, Map.of(), null, true);
        tracked.used(1, Basket.Use.EMPTY);
        tracked.update(2, Map.of(ItemID.REDWOOD_LOGS, 19), null, false);
        assertTrue(!tracked.known());

        tracked.used(2, Basket.Use.EMPTY);
        tracked.update(3, Map.of(ItemID.REDWOOD_LOGS, 27), null, true);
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
        tracked.update(1, Map.of(), null, true);
        tracked.message("The basket contains: 12 x Oak logs.");
        tracked.update(2, Map.of(), null, true);
        tracked.update(9, Map.of(ItemID.OAK_LOGS, 12), null, true);

        assertTrue(tracked.known());
        assertEquals(0, tracked.total());
    }

    @Test
    public void aFillThatDoesNothingIsNotTakenToMeanFull() {
        Basket tracked = new Basket();
        Map<Integer, Integer> inventory = Map.of(ItemID.REDWOOD_LOGS, 25);
        tracked.update(1, inventory, null, false);
        tracked.used(1, Basket.Use.FILL);
        for (int tick = 2; tick < 60; tick++) {
            tracked.update(tick, inventory, null, false);
        }

        assertEquals(0, tracked.total());
    }

    @Test
    public void fillingMoreThanThereWasRoomForCorrectsTheCount() {
        Basket tracked = new Basket();
        tracked.message("The basket contains: 28 x Redwood logs.");
        tracked.cancel();
        tracked.update(1, Map.of(ItemID.REDWOOD_LOGS, 25), null, false);
        tracked.used(1, Basket.Use.FILL);
        tracked.update(2, Map.of(), null, true);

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
