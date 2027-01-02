package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.Map;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

public class GearTest {
    private static final ValeMasterConfig.Method AUTO = ValeMasterConfig.Method.AUTO;
    private static final ValeMasterConfig.Method FLETCH = ValeMasterConfig.Method.FLETCH;
    private static final ValeMasterConfig.Method PREMADE = ValeMasterConfig.Method.PREMADE;
    private static final ValeMasterConfig.FletchFor LONGBOWS = ValeMasterConfig.FletchFor.FEWEST_LOGS;
    private static final ValeMasterConfig.FletchFor SHIELDS = ValeMasterConfig.FletchFor.FASTEST_XP;

    private static Gear.Supplies supplies(
            Map<Integer, Integer> items, ValeMasterConfig.Method method, ValeMasterConfig.FletchFor fletchFor) {
        return Gear.supplies(items, 99, method, null, fletchFor);
    }

    @Test
    public void readyShieldsAreNotCountedAsStillToFletch() {
        Map<Integer, Integer> bank = Map.of(ItemID.MAPLE_LOGS, 500, ItemID.MAPLE_SHIELD, 500);

        Gear.Trip trip = Gear.trip(supplies(bank, AUTO, SHIELDS), 2, false, 0, bank, Map.of(), 99);

        assertEquals(4, trip.logs);
        assertEquals(16, trip.decorationCount());
    }

    @Test
    public void onlyFletchingCountsWhatIsCarriedAndLeavesTheBankedDecorations() {
        Map<Integer, Integer> bank = Map.of(ItemID.MAPLE_LOGS, 500, ItemID.MAPLE_SHIELD, 100);
        Map<Integer, Integer> carried = Map.of(ItemID.UNSTRUNG_MAPLE_LONGBOW, 16);

        Map<Integer, Integer> available = Gear.available(bank, carried, 3, Tier.MAPLE, FLETCH);
        Gear.Trip trip = Gear.trip(supplies(bank, FLETCH, LONGBOWS), 2, false, 0, available, Map.of(), 99);

        assertEquals(503, Gear.count(available, ItemID.MAPLE_LOGS));
        assertEquals(0, Gear.count(available, ItemID.MAPLE_SHIELD));
        assertEquals(16, trip.decorationCount());
        assertEquals(4, trip.logs);
    }

    @Test
    public void decorationsInTheBagCountWhateverTheBankHasMostOf() {
        Map<Integer, Integer> bank = Map.of(ItemID.YEW_LOGS, 74, ItemID.YEW_SHIELD, 354);
        Map<Integer, Integer> carried = Map.of(ItemID.UNSTRUNG_YEW_LONGBOW, 17);
        Map<Integer, Integer> available = Gear.available(bank, carried, 24, Tier.YEW, AUTO);

        Gear.Trip trip = Gear.trip(supplies(bank, AUTO, LONGBOWS), 5, true, 8, available, carried, 99);

        assertEquals(17, Gear.count(trip.decorations, ItemID.UNSTRUNG_YEW_LONGBOW));
        assertEquals(5, Gear.count(trip.decorations, ItemID.YEW_SHIELD));
    }

    @Test
    public void otherMethodsDrawOnBankedDecorations() {
        Map<Integer, Integer> bank = Map.of(ItemID.MAPLE_SHIELD, 100);

        Map<Integer, Integer> available = Gear.available(bank, Map.of(), 0, Tier.MAPLE, AUTO);

        assertEquals(bank, available);
    }

    @Test
    public void aWoodThatCoversHalfALoopBeatsABetterOneThatDoesNot() {
        Map<Integer, Integer> items = Map.of(ItemID.MAGIC_LOGS, 9, ItemID.YEW_LOGS, 500);

        assertEquals(Tier.YEW, supplies(items, AUTO, SHIELDS).tier);
        assertEquals(Tier.YEW, supplies(items, FLETCH, SHIELDS).tier);
        // With nothing better to do, the few are still used.
        assertEquals(Tier.MAGIC, supplies(Map.of(ItemID.MAGIC_LOGS, 9), AUTO, SHIELDS).tier);
    }

    @Test
    public void readyMadeWoodsAreChosenTheSameWay() {
        Map<Integer, Integer> items =
                Map.of(ItemID.MAGIC_LOGS, 9, ItemID.MAGIC_SHIELD, 4, ItemID.YEW_LOGS, 50, ItemID.YEW_SHIELD, 40);

        assertEquals(Tier.YEW, supplies(items, PREMADE, LONGBOWS).tier);
    }

    @Test
    public void theShortfallNamesTheLevelOrTheSettingInTheWay() {
        Map<Integer, Integer> logs = Map.of(ItemID.MAPLE_LOGS, 6);

        assertEquals("You need level 80 Fletching for magic", Gear.shortfall(logs, 70, AUTO, Tier.MAGIC, LONGBOWS));
        assertEquals("You need level 20 Fletching", Gear.shortfall(logs, 10, AUTO, null, LONGBOWS));
        assertEquals(
                "Not enough logs for shields. Set Fletch for to Fewest logs",
                Gear.shortfall(logs, 99, AUTO, null, SHIELDS));
        assertEquals("Not enough logs", Gear.shortfall(Map.of(), 99, AUTO, null, SHIELDS));
    }

    @Test
    public void aFullInventoryIsNoticed() {
        Gear.Supplies longbows = supplies(Map.of(ItemID.MAPLE_LOGS, 500), AUTO, LONGBOWS);

        assertTrue(Gear.cramped(longbows, 27, 0));
        assertFalse(Gear.cramped(longbows, 23, 0));
        // Decorations already made need no logs, only their slots.
        assertFalse(Gear.cramped(longbows, 23, 4));
        // a basket carries more, but a totem's logs still have to be in the bag together
        assertTrue(Gear.cramped(longbows, 26, 0));
        assertFalse(Gear.cramped(longbows, 23, 0));
    }

    @Test
    public void theBasketKnowsWhenItHoldsAnotherWood() {
        Basket basket = new Basket();
        basket.update(1, Map.of(), null, true);
        basket.message("The basket contains: 12 x Oak logs.");
        basket.update(2, Map.of(), null, true);

        assertTrue(basket.holdsOther(ItemID.MAPLE_LOGS));
        assertFalse(basket.holdsOther(ItemID.OAK_LOGS));
    }

    @Test
    public void wornItemsAreLaidOutLikeTheEquipmentTab() {
        List<String> names =
                List.of("Graceful hood", "Graceful cape", "Graceful top", "Graceful legs", "Graceful boots");
        names.forEach(name -> assertTrue(name, BankLayout.wornPosition(0, name) >= 0));
        assertTrue(BankLayout.wornPosition(0, "Carpenter's gloves") >= 0);
        assertTrue(BankLayout.wornPosition(ItemID.PENDANT_OF_ATES, "Pendant of ates") >= 0);
        assertEquals(-1, BankLayout.wornPosition(ItemID.KNIFE, "Knife"));
        // Wielding it gains nothing, so it is carried like any knife.
        assertEquals(-1, BankLayout.wornPosition(ItemID.FLETCHING_KNIFE, "Fletching knife"));
    }
}
