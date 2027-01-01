package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class ClicksTest {
    @Test
    public void withdrawOneDoesNotColourTen() {
        assertTrue(MenuHighlight.matches("Withdraw-1", List.of("=Withdraw-1")));
        assertFalse(MenuHighlight.matches("Withdraw-10", List.of("=Withdraw-1")));
        assertTrue(MenuHighlight.matches("Log basket", List.of("Log")));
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
