package com.valemaster;

import java.awt.Color;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.runelite.api.MenuEntry;
import net.runelite.client.util.ColorUtil;
import net.runelite.client.util.Text;

/** Colours the right-click options the guide wants used. It only recolours: nothing is added, moved or removed. */
class MenuHighlight {
    /**
     * wanted maps a name to the options to colour: how each starts, or "=" and the whole of it. One starting "?" is
     * coloured only when none of the others is in the menu, so that there is never a second choice marked.
     */
    static void apply(MenuEntry[] entries, Map<String, List<String>> wanted, Color color) {
        wanted.forEach((name, options) -> {
            List<String> first =
                    options.stream().filter(o -> !o.startsWith("?")).collect(Collectors.toList());
            List<String> fallback = options.stream()
                    .filter(o -> o.startsWith("?"))
                    .map(o -> o.substring(1))
                    .collect(Collectors.toList());
            boolean found = false;
            for (MenuEntry entry : entries) {
                if (Text.removeTags(entry.getTarget()).equals(name)) {
                    found |= path(entry, first, color);
                }
            }
            if (!found) {
                for (MenuEntry entry : entries) {
                    if (Text.removeTags(entry.getTarget()).equals(name)) {
                        path(entry, fallback, color);
                    }
                }
            }
        });
    }

    /** Colours an option on one particular object or NPC, not on others of the same name. */
    static void apply(MenuEntry[] entries, Predicate<MenuEntry> target, String option, Color color) {
        for (MenuEntry entry : entries) {
            if (target.test(entry)) {
                path(entry, List.of(option), color);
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

    static boolean matches(String shown, List<String> wanted) {
        // A list's lines can carry the key that picks them, as in "6. Nemus Retreat".
        String option = shown.replaceFirst("^\\w[.:] +", "");
        return wanted.stream().anyMatch(w -> w.startsWith("=") ? option.equals(w.substring(1)) : option.startsWith(w));
    }

    private static void colour(MenuEntry entry, Color color) {
        entry.setOption(ColorUtil.wrapWithColorTag(Text.removeTags(entry.getOption()), color));
    }
}
