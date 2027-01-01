package com.valemaster;

import java.awt.Color;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.runelite.api.MenuEntry;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;

/** Colours the right-click options the guide wants used. It only recolours: nothing is added, moved or removed. */
class MenuHighlight {
    /** wanted maps a name to the options to colour: how each starts, or "=" and the whole of it. */
    static void apply(MenuEntry[] entries, Map<String, List<String>> wanted, Color color) {
        for (MenuEntry entry : entries) {
            List<String> options = wanted.get(Text.removeTags(entry.getTarget()));
            if (options != null) {
                path(entry, options, color);
            }
        }
    }

    /** The shape of each wanted menu, such as "Log basket: Use, Fill > (Log basket)", to check guesses against. */
    static List<String> describe(MenuEntry[] entries, Map<String, List<String>> wanted) {
        return Arrays.stream(entries)
                .filter(entry -> wanted.containsKey(Text.removeTags(entry.getTarget())))
                .map(entry -> Text.removeTags(entry.getTarget()) + ": " + tree(entry))
                .collect(Collectors.toList());
    }

    private static String tree(MenuEntry entry) {
        String option = Text.removeTags(entry.getOption());
        return entry.getSubMenu() == null
                ? option
                : option + " > ("
                        + Arrays.stream(entry.getSubMenu().getMenuEntries())
                                .map(MenuHighlight::tree)
                                .collect(Collectors.joining(", "))
                        + ")";
    }

    /** Colours every wanted option at or under this entry, and each entry on the way down to one. */
    private static boolean path(MenuEntry entry, List<String> options, Color color) {
        String option = Text.removeTags(entry.getOption());
        boolean wanted = matches(option, options);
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

    static boolean matches(String option, List<String> wanted) {
        return wanted.stream().anyMatch(w -> w.startsWith("=") ? option.equals(w.substring(1)) : option.startsWith(w));
    }

    private static void colour(MenuEntry entry, Color color) {
        entry.setOption(ColorUtil.wrapWithColorTag(Text.removeTags(entry.getOption()), color));
    }
}
