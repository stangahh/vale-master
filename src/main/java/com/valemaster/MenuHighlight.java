package com.valemaster;

import java.awt.Color;
import java.util.List;
import java.util.Map;
import net.runelite.api.MenuEntry;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;

/** Colours the right-click options the guide wants used. It only recolours: nothing is added, moved or removed. */
class MenuHighlight {
    /** wanted maps a name to the starts of the options to colour. */
    static void apply(MenuEntry[] entries, Map<String, List<String>> wanted, Color color) {
        for (MenuEntry entry : entries) {
            List<String> options = wanted.get(Text.removeTags(entry.getTarget()));
            if (options != null) {
                path(entry, options, color);
            }
        }
    }

    /** Colours every wanted option at or under this entry, and each entry on the way down to one. */
    private static boolean path(MenuEntry entry, List<String> options, Color color) {
        String option = Text.removeTags(entry.getOption());
        boolean wanted = options.stream().anyMatch(option::startsWith);
        if (entry.getSubMenu() != null) {
            for (MenuEntry sub : entry.getSubMenu().getMenuEntries()) {
                // not short-circuited: every branch gets coloured
                wanted |= path(sub, options, color);
            }
        }
        if (wanted) {
            colour(entry, color);
        }
        return wanted;
    }

    private static void colour(MenuEntry entry, Color color) {
        entry.setOption(ColorUtil.wrapWithColorTag(Text.removeTags(entry.getOption()), color));
    }
}
