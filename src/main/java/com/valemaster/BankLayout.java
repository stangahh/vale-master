package com.valemaster;

import java.util.Arrays;
import java.util.List;
import net.runelite.api.gameval.ItemID;

/**
 * Lays the loadout out in the bank's eight columns as it should end up: what to wear on the left, placed
 * like the equipment tab, and the 28 inventory slots on the right.
 */
final class BankLayout {
    private static final int COLUMNS = 8;
    private static final int ROWS = 7;
    private static final int INVENTORY_COLUMN = 4;
    private static final int INVENTORY_SLOTS = 28;

    /** Where a wielded item in the off hand is laid out. */
    static final int OFF_HAND = 2 * COLUMNS + 2;

    private BankLayout() {}

    /** The layout position an item is worn in, or -1 if it belongs in the inventory. */
    static int wornPosition(int id, String name) {
        if (id == ItemID.PENDANT_OF_ATES) {
            return at(1, 1);
        }
        if (name.endsWith("hood") || name.endsWith("helmet")) {
            return at(0, 1);
        }
        if (name.contains("cape")) {
            return at(1, 0);
        }
        if (name.endsWith("top") || name.endsWith("shirt")) {
            return at(2, 1);
        }
        if (name.endsWith("legs") || name.endsWith("trousers")) {
            return at(3, 1);
        }
        if (name.endsWith("gloves")) {
            return at(4, 0);
        }
        if (name.endsWith("boots")) {
            return at(4, 1);
        }
        return -1;
    }

    private static int at(int row, int column) {
        return row * COLUMNS + column;
    }

    /** @param worn pairs of position and item ID */
    static int[] of(List<int[]> worn, List<Integer> inventory) {
        int[] layout = new int[ROWS * COLUMNS];
        Arrays.fill(layout, -1);
        worn.forEach(item -> layout[item[0]] = item[1]);
        for (int slot = 0; slot < Math.min(inventory.size(), INVENTORY_SLOTS); slot++) {
            layout[at(slot / 4, INVENTORY_COLUMN + slot % 4)] = inventory.get(slot);
        }
        return layout;
    }
    /** Whether a layout already shows everything another would. */
    static boolean holds(int[] shown, int[] next) {
        return java.util.Arrays.stream(next)
                .allMatch(id -> id <= 0 || java.util.Arrays.stream(shown).anyMatch(other -> other == id));
    }
}
