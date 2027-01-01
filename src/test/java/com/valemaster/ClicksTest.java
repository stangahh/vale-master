package com.valemaster;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Color;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.runelite.api.MenuEntry;
import net.runelite.api.gameval.ItemID;
import org.junit.Test;

public class ClicksTest {
    @Test
    public void withdrawOneDoesNotColourTen() {
        assertTrue(MenuHighlight.matches("Withdraw-1", List.of("=Withdraw-1")));
        assertFalse(MenuHighlight.matches("Withdraw-10", List.of("=Withdraw-1")));
        assertTrue(MenuHighlight.matches("Log basket", List.of("Log")));
    }

    private static MenuEntry withdraw(String option) {
        MenuEntry entry = mock(MenuEntry.class);
        when(entry.getOption()).thenReturn(option);
        when(entry.getTarget()).thenReturn("Redwood logs");
        return entry;
    }

    @Test
    public void onlyOneWithdrawOptionIsMarked() {
        Map<String, List<String>> wanted = Map.of("Redwood logs", List.of("=Withdraw-14", "?=Withdraw-X"));
        MenuEntry typed = withdraw("Withdraw-14");
        MenuEntry any = withdraw("Withdraw-X");
        MenuHighlight.apply(new MenuEntry[] {typed, any}, wanted, Color.GREEN);
        verify(typed).setOption("<col=00ff00>Withdraw-14</col>");
        verify(any, never()).setOption(anyString());

        MenuHighlight.apply(new MenuEntry[] {any}, wanted, Color.GREEN);
        verify(any).setOption("<col=00ff00>Withdraw-X</col>");
    }

    @Test
    public void aListsKeyIsNotPartOfTheName() {
        assertTrue(MenuHighlight.matches("6. Nemus Retreat", List.of("Nemus Retreat")));
        assertFalse(MenuHighlight.matches("Withdraw-10", List.of("=Withdraw-1")));
    }

    @Test
    public void iconsShowWhatThePlayerBrought() {
        int[] bag = {-1, ItemID.KNIFE};
        assertEquals(ItemID.KNIFE, Planner.knife(bag, true));
        assertEquals(ItemID.FLETCHING_KNIFE, Planner.knife(new int[0], true));
        assertEquals(ItemID.FLETCHING_KNIFE, Planner.knife(new int[] {ItemID.FLETCHING_KNIFE}, false));
    }

    @Test
    public void aTotemTakesAllOfTheFirstKindBeforeTheNext() {
        Tier tier = Tier.values()[0];
        int a = tier.decorations.get(tier.decorations.size() - 1).id;
        int b = tier.decorations.get(0).id;
        assertArrayEquals(new int[] {a, a, b, b}, Planner.decorationOrder(new int[] {ItemID.KNIFE, a, b, a, b}, tier));
    }

    @Test
    public void thePanelNamesTheStepAfter() {
        Map<Site, TotemState> totems = new EnumMap<>(Site.class);
        for (Site site : Site.values()) {
            totems.put(site, TotemState.EMPTY);
        }
        Site first = Site.values()[0];
        assertEquals("Then carve it", PanelOverlay.then(new Planner.Step(Planner.Action.BUILD, first, 0), totems));
        assertEquals("Then totem 2", PanelOverlay.then(new Planner.Step(Planner.Action.DECORATE, first, 0), totems));
        assertNull(PanelOverlay.then(new Planner.Step(Planner.Action.WAIT, first, 0), totems));
    }
}
