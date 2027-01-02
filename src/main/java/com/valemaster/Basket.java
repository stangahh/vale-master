package com.valemaster;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.gameval.ItemID;

/**
 * What the log or forestry basket holds. The game rarely says, so it is worked out from where logs went:
 * after a basket is used, whatever the inventory and bank lost between them went into it. Some outcomes
 * also prove the exact count: a Fill that leaves logs behind means the basket is full, and an Empty that
 * leaves room in the inventory means there is nothing left in it.
 */
final class Basket {
    static final int CAPACITY = 28;
    /** Ticks to wait for logs to move after a basket click. A Fill has been seen to take 12. */
    private static final int WINDOW = 30;

    private static final Pattern CONTENTS = Pattern.compile("(\\d+)\\s*x\\s*([A-Za-z]+)");

    enum Use {
        FILL,
        EMPTY,
        OTHER
    }

    private final Map<Integer, Integer> logs = new HashMap<>();
    private boolean known;
    private Use pending;
    /** A Fill or Empty whose logs had not moved when the other was clicked. */
    private Use earlier;

    private int until;
    private Map<Integer, Integer> inventory;
    private Map<Integer, Integer> bank;
    /** The game has just said the basket is full. */
    private boolean full;
    /** The game has just said there is no room to empty into. */
    private boolean noRoom;
    /** What was counted when the game said it had all come out, to check against what arrives. */
    private Integer claimed;
    /** Where decisions and miscounts are written, for the debug log. */
    Consumer<String> trace = line -> {};

    /** False while there may be more or fewer logs inside than counted. */
    boolean known() {
        return known;
    }

    int count(int logId) {
        return logs.getOrDefault(logId, 0);
    }

    /** Whether it holds logs of any other wood than this. */
    boolean holdsOther(int logId) {
        return total() > count(logId);
    }

    int total() {
        return logs.values().stream().mapToInt(Integer::intValue).sum();
    }

    static boolean isBasket(int itemId) {
        return itemId == ItemID.LOG_BASKET_CLOSED
                || itemId == ItemID.LOG_BASKET_OPEN
                || itemId == ItemID.FORESTRY_BASKET_CLOSED
                || itemId == ItemID.FORESTRY_BASKET_OPEN;
    }

    /** What the game calls the carried basket, in lowercase. */
    static String name(Set<Integer> carried) {
        return carried.contains(ItemID.FORESTRY_BASKET_CLOSED) || carried.contains(ItemID.FORESTRY_BASKET_OPEN)
                ? "forestry basket"
                : "log basket";
    }

    /** Logs that can be had from the basket where the player stands: none unless it is being carried. */
    int reachable(int logId, Set<Integer> carried) {
        return carried.stream().anyMatch(Basket::isBasket) ? count(logId) : 0;
    }

    void used(int tick, Use use) {
        trace.accept("basket click " + use + (pending == null ? "" : ", replacing " + pending));
        earlier = pending == use || pending == Use.OTHER ? null : pending;
        pending = use;
        until = tick + WINDOW;
    }

    /** The player did something else that moves or uses logs, so the next change is not the basket's. */
    void cancel() {
        // Logs being used could pass for the earlier click's.
        earlier = null;
        // Nothing that uses logs can add any, and an Empty only counts logs arriving.
        if (pending != Use.EMPTY) {
            drop("logs used");
        }
    }

    private void drop(String why) {
        if (pending != null) {
            trace.accept("basket " + pending + " dropped: " + why);
            pending = null;
        }
        earlier = null;
    }

    private void check(int counted, int actual) {
        if (counted != actual) {
            trace.accept("basket mismatch counted=" + counted + " actual=" + actual);
        }
    }

    /**
     * Call each tick.
     *
     * @param bankNow the bank's contents, or null if it has not been seen
     * @param freeSlot whether the inventory has room for another log
     * @return whether the contents changed
     */
    boolean update(int tick, Map<Integer, Integer> inventoryNow, Map<Integer, Integer> bankNow, boolean freeSlot) {
        boolean changed = false;
        if (full) {
            changed |= fillUp(inventoryNow);
            full = false;
        }
        if (pending != null && inventory != null) {
            if (until < 0) {
                until = tick + WINDOW;
            }
            if (tick <= until) {
                Use latest = pending;
                if (earlier != null && movesAs(earlier, inventoryNow)) {
                    pending = earlier;
                    changed |= moved(inventoryNow, bankNow, freeSlot);
                    pending = latest;
                    earlier = null;
                } else {
                    changed |= moved(inventoryNow, bankNow, freeSlot);
                }
            } else {
                // A click that moved nothing may just not have happened, so it says nothing about the count.
                drop("nothing moved");
            }
        }
        // Only now: with Empty clicked twice, the first one's logs arrive in the same tick as the second's refusal.
        if (noRoom) {
            drop("no room");
            noRoom = false;
        }
        if (claimed != null && inventory != null) {
            int arrived = 0;
            for (Tier tier : Tier.values()) {
                arrived += Gear.count(inventoryNow, tier.logId) - Gear.count(inventory, tier.logId);
            }
            // None arriving means they went to the bank.
            if (arrived > 0) {
                check(claimed, arrived);
            }
            claimed = null;
        }
        inventory = new HashMap<>(inventoryNow);
        bank = bankNow == null ? null : logsIn(bankNow);
        return changed;
    }

    private static Map<Integer, Integer> logsIn(Map<Integer, Integer> items) {
        Map<Integer, Integer> found = new HashMap<>();
        for (Tier tier : Tier.values()) {
            found.put(tier.logId, Gear.count(items, tier.logId));
        }
        return found;
    }

    /** Whether the bag's logs have changed the way this use changes them. */
    private boolean movesAs(Use use, Map<Integer, Integer> inventoryNow) {
        int gained = 0;
        for (Tier tier : Tier.values()) {
            gained += Gear.count(inventoryNow, tier.logId) - Gear.count(inventory, tier.logId);
        }
        return use == Use.FILL ? gained < 0 : gained > 0;
    }

    private boolean moved(Map<Integer, Integer> inventoryNow, Map<Integer, Integer> bankNow, boolean freeSlot) {
        int toInventory = 0;
        int toBank = 0;
        int before = total();
        for (Tier tier : Tier.values()) {
            int id = tier.logId;
            int inventoryGain = Gear.count(inventoryNow, id) - Gear.count(inventory, id);
            int bankGain = pending == Use.FILL || bank == null || bankNow == null
                    ? 0
                    : Gear.count(bankNow, id) - Gear.count(bank, id);
            int gained = inventoryGain + bankGain;
            // The bank reports a withdrawal late, so during a Fill its change is not the basket's.
            // Emptying only takes logs out and filling only puts them in, so a move the other way is something else,
            // such as a withdrawal from a bank that closed before it could report it.
            if (gained == 0 || pending == Use.EMPTY && gained < 0 || pending == Use.FILL && gained > 0) {
                continue;
            }
            toInventory += inventoryGain;
            toBank += bankGain;
            // More came out than was counted, or more went in than there was room for, so the count was wrong.
            if (gained > count(id)) {
                if (known) {
                    check(count(id), gained);
                }
                known = false;
                logs.put(id, 0);
            } else if (-gained > CAPACITY - total()) {
                known = false;
                logs.clear();
                logs.put(id, Math.min(CAPACITY, -gained));
            } else {
                logs.put(id, count(id) - gained);
            }
        }
        if (toInventory == 0 && toBank == 0) {
            return false;
        }
        trace.accept("basket " + pending + " moved bag=" + toInventory + " bank=" + toBank);
        // The bank takes everything, so any deposit from a basket leaves it empty.
        if (toBank > 0 && toInventory == 0 || pending == Use.EMPTY && toInventory > 0 && freeSlot) {
            if (known && pending == Use.EMPTY && toBank == 0) {
                check(before, toInventory);
            }
            logs.clear();
            known = true;
        } else if (pending == Use.FILL && toInventory < 0 && toBank == 0) {
            fillUp(inventoryNow);
        }
        // One click moves logs once.
        pending = null;
        earlier = null;
        return true;
    }

    /** Takes the basket to be full if the inventory still has logs it did not accept. */
    private boolean fillUp(Map<Integer, Integer> inventoryNow) {
        for (Tier tier : Tier.values()) {
            if (Gear.count(inventoryNow, tier.logId) > 0) {
                logs.put(tier.logId, count(tier.logId) + CAPACITY - total());
                known = true;
                return true;
            }
        }
        return false;
    }

    /** @param message a game message with tags removed */
    boolean message(String message) {
        // Filling with leaves moves no logs.
        if (message.contains("Forestry kit")) {
            drop("leaves");
            return false;
        }
        if (message.startsWith("You can't empty your basket")) {
            noRoom = true;
            return false;
        }
        if (message.contains("basket is full") || message.contains("basket is already full")) {
            // Which wood fills it comes from what is left in the inventory.
            full = true;
            return false;
        }
        int before = total();
        boolean wasKnown = known;
        if (message.contains("basket is empty")) {
            if (wasKnown) {
                check(before, 0);
            }
            logs.clear();
        } else if (message.startsWith("You empty your basket")) {
            claimed = wasKnown ? before : null;
            logs.clear();
        } else if (message.startsWith("The basket contains")) {
            logs.clear();
            Matcher matcher = CONTENTS.matcher(message);
            while (matcher.find()) {
                for (Tier tier : Tier.values()) {
                    if (tier.title.equalsIgnoreCase(matcher.group(2))) {
                        logs.put(tier.logId, Integer.parseInt(matcher.group(1)));
                    }
                }
            }
        } else {
            return false;
        }
        known = true;
        if (message.startsWith("The basket contains")) {
            if (wasKnown) {
                check(before, total());
            }
            // A log basket's Check goes on to offer to empty it, through a dialog rather than the item.
            pending = Use.EMPTY;
            until = -1;
        } else {
            // The message has already counted any logs that are about to show up as moved.
            pending = null;
        }
        return true;
    }

    String save() {
        StringBuilder saved = new StringBuilder(known ? "known" : "guess");
        logs.forEach((id, quantity) -> saved.append(',').append(id).append(':').append(quantity));
        return saved.toString();
    }

    void load(String saved) {
        logs.clear();
        known = false;
        inventory = null;
        bank = null;
        if (saved == null) {
            return;
        }
        String[] parts = saved.split(",");
        known = parts[0].equals("known");
        for (int i = 1; i < parts.length; i++) {
            String[] entry = parts[i].split(":");
            logs.put(Integer.parseInt(entry[0]), Integer.parseInt(entry[1]));
        }
    }
}
