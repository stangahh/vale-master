package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.awt.Color;
import java.util.List;
import java.util.Map;
import net.runelite.api.Menu;
import net.runelite.api.MenuEntry;
import org.junit.Test;

public class MenuHighlightTest {
    private static MenuEntry entry(String option, String target) {
        MenuEntry entry = mock(MenuEntry.class);
        when(entry.getOption()).thenReturn(option);
        when(entry.getTarget()).thenReturn(target);
        return entry;
    }

    @Test
    public void coloursOnlyWantedOptionsIncludingSubmenus() {
        MenuEntry destination = entry("Nemus Retreat", "");
        Menu submenu = mock(Menu.class);
        when(submenu.getMenuEntries()).thenReturn(new MenuEntry[] {destination});
        MenuEntry teleports = entry("Teleports", "<col=ff9040>Pendant of Ates</col>");
        when(teleports.getSubMenu()).thenReturn(submenu);
        MenuEntry fill = entry("Fill", "<col=ff9040>Log basket</col>");
        MenuEntry drop = entry("Drop", "<col=ff9040>Log basket</col>");
        MenuEntry other = entry("Fill", "<col=ff9040>Bucket</col>");

        assertEquals(
                List.of("Pendant of Ates: Teleports > (Nemus Retreat)"),
                MenuHighlight.describe(new MenuEntry[] {teleports, other}, Map.of("Pendant of Ates", List.of())));

        MenuHighlight.apply(
                new MenuEntry[] {teleports, fill, drop, other},
                Map.of("Log basket", List.of("Fill"), "Pendant of Ates", List.of("Nemus Retreat")),
                Color.GREEN);

        verify(fill).setOption("<col=00ff00>Fill</col>");
        verify(destination).setOption("<col=00ff00>Nemus Retreat</col>");
        verify(drop, never()).setOption(anyString());
        verify(other, never()).setOption(anyString());
        // the way into the submenu
        verify(teleports).setOption("<col=00ff00>Teleports</col>");
    }
}
