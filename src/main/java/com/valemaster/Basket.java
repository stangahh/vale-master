package com.valemaster;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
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
    /** Ticks to wait for logs to move after a basket click. They take one at most, but a log basket can ask first. */
    private static final int WINDOW = 30;
    /** The same once something else has been clicked. */
    private static final int INTERRUPTED_WINDOW = 2;

    private static final Pattern CONTENTS = Pattern.compile("(\\d+)\\s*x\\s*([A-Za-z]+)");

    enum Use {
        FILL,
        EMPTY,
        OTHER
    }

    private final Map<Integer, Integer> logs = new HashMap<>();
    private Integer pickedUp;
    private boolean chopped;
    /** Whether the basket being carried is open. */
    boolean open;

    private boolean known;
    private Use pending;
    /** A Fill or Empty whose logs had not moved when the other was clicked. */
    private Use earlier;

    private boolean earlierInterrupted;
    /** When a Fill was clicked whose logs have not been seen moving, or -1. */
    private int filledAt = -1;
    /** Woods put in the bank, which the bag may show in the same tick as a Fill, and whether all of each went. */
    private final Map<Integer, Boolean> deposited = new HashMap<>();

    private int depositedUntil;
    /** That Empty was itself clicked just after a Fill. */
    private boolean filledBefore;

    private int until;
    /** Something else that uses logs was clicked after the Fill, so only a move that looks like a Fill is its own. */
    private boolean interrupted;

    private Map<Integer, Integer> inventory;
    private Map<Integer, Integer> bank;
    /** The game has just said the basket is full. */
    private boolean full;
    /** The game has just said there is no room to empty into. */
    private boolean noRoom;
    /** The game has just said there are no logs to fill it with. */
    private boolean nothingToFill;
    /** Logs asked for from the bank that have not reached the bag, and how many if that is known. */
    private Integer withdrawing;

    /** Another wood was asked for before it, and has not reached the bag either. */
    private boolean twoWoods;

    private int withdrawal;
    private int withdrawnAt;
    /** A Fill was clicked before they arrived, so the two can show up as one change. */
    private boolean filledAfter;
    /** The game said the bag had no room for all of them, or for any, so for a moment it was full. */
    private boolean bagFilled;

    /** What was counted when the game said it had all come out, to check against what arrives. */
    private Integer claimed;
    /** The game has just said that only some of the logs fitted in the bag. */
    private boolean overflowed;
    /** The basket was emptied and filled at about the same time. */
    private boolean refilled;
    /** A log just built with or dropped, which can hide what the basket moved in the same tick. */
    private final List<Integer> spent = new ArrayList<>();
    /** A log the player has clicked to drop, until it goes. */
    private Integer dropping;

    private int droppingUntil;
    /** What could still be landing: each thing that moves logs, and when. The bag only shows their sum. */
    private final List<Integer> fills = new ArrayList<>();

    private final List<Integer> empties = new ArrayList<>();
    private final List<Integer> withdrawals = new ArrayList<>();
    private final List<Integer> builds = new ArrayList<>();
    /** Drops, deposits, pick-ups and chopping, which look the same as part of a Fill or an Empty. */
    private final List<Integer> others = new ArrayList<>();
    /** The game said what was inside after the last of them. */
    private boolean proved;

    private int now;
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
        proved = false;
        if (use != Use.OTHER) {
            (use == Use.FILL ? fills : empties).add(tick);
        }
        trace.accept("basket click " + use + (pending == null ? "" : ", replacing " + pending));
        filledBefore = use == Use.FILL && pending == Use.EMPTY && earlier == Use.FILL;
        if (pending != use) {
            earlier = pending == Use.OTHER ? null : pending;
            earlierInterrupted = interrupted;
        }
        pending = use;
        filledAt = use == Use.FILL ? tick : filledAt;
        interrupted = false;
        if (use == Use.EMPTY && filledAfter && withdrawing != null) {
            // Withdrawn, filled and emptied all at once, so there is no telling what stayed inside.
            known = false;
        }
        filledAfter =
                use == Use.FILL && withdrawing != null && (filledAfter || tick <= withdrawnAt + INTERRUPTED_WINDOW);
        if (filledAfter && twoWoods) {
            // Only the last withdrawal is followed, and the bag has shown neither.
            known = false;
        }
        until = tick + WINDOW;
    }

    /** The player did something else that moves or uses logs, so the next change is not the basket's. */
    void cancel(int tick) {
        filledAt = pending == Use.FILL ? filledAt : -1;
        if (earlier == Use.FILL) {
            // Logs being used could pass for its own.
            earlierInterrupted = true;
        }
        // Nothing that uses logs can add any, and an Empty only counts logs arriving.
        if (pending == Use.OTHER) {
            drop("logs used");
        } else if (pending == Use.FILL && !interrupted) {
            // The Fill's logs can still be on their way: the game takes a tick or two.
            interrupted = true;
            until = Math.min(until, tick + INTERRUPTED_WINDOW);
        }
    }

    /** Something was clicked in the bank, other than logs to withdraw. */
    void banking(int tick) {
        if (withdrawing != null && filledAfter && pending == Use.FILL) {
            // The bank is open again, so the last logs have all gone inside without the bag ever showing them.
            logs.put(withdrawing, count(withdrawing) + Math.min(withdrawal, CAPACITY - total()));
            known &= withdrawal > 0;
            withdrawing = null;
            drop("went straight in");
        }
        cancel(tick);
    }

    /** Logs were asked for from the bank, or 0 when the amount is not known. */
    void withdrawn(int tick, int logId, int amount) {
        withdrawals.add(tick);
        // These come after what was banked.
        deposited.remove(logId);
        proved = false;
        banking(tick);
        earlier = null;
        if (pending == Use.EMPTY) {
            // It would have happened before the bank could be used, and these logs would pass for its own.
            drop("withdrawing");
        }
        twoWoods = withdrawing != null && (twoWoods || withdrawing != logId);
        withdrawing = logId;
        withdrawal = amount;
        withdrawnAt = tick;
        filledAfter = false;
    }

    private void other(int tick) {
        others.add(tick);
        proved = false;
    }

    void deposited(int tick, int logId, boolean all) {
        if (inventory == null || Gear.count(inventory, logId) == 0 && withdrawing == null) {
            return;
        }
        other(tick);
        deposited.put(logId, all);
        depositedUntil = tick + INTERRUPTED_WINDOW;
    }

    void dropped(int tick, int logId) {
        if (Arrays.stream(Tier.values()).anyMatch(tier -> tier.logId == logId)) {
            other(tick);
        }
        if (pending == Use.FILL) {
            // The Fill was clicked first, so it may have taken this log already.
            cancel(tick);
        } else {
            dropping = logId;
            droppingUntil = tick + INTERRUPTED_WINDOW;
        }
    }

    /** A log was picked up. An open basket takes it in before the bag does. */
    void pickedUp(int logId) {
        other(now + 1);
        pickedUp = logId;
    }

    /** Logs were chopped, which an open basket also takes in. */
    void chopped() {
        other(now + 1);
        chopped = true;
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
    boolean update(int tick, Map<Integer, Integer> bag, Map<Integer, Integer> bankNow, int freeSlots) {
        boolean freeSlot = freeSlots > 0;
        int emptied = claimed == null ? 0 : claimed;
        if (inventory != null && pending == Use.FILL) {
            deposited.forEach((id, all) -> {
                if (Gear.count(bag, id) < Gear.count(inventory, id)) {
                    known &= all;
                    inventory.put(id, 0);
                }
            });
        }
        if (pending == Use.FILL || tick > depositedUntil) {
            deposited.clear();
        }
        boolean changed = false;
        if (inventory == null) {
            // Dropped before the bag was first seen, so it is already missing from it.
            dropping = null;
        }
        if (dropping != null) {
            int gone = Gear.count(inventory, dropping) - Gear.count(bag, dropping);
            if (dropping.equals(pickedUp) && !(open && total() < CAPACITY)) {
                // One came back in the same tick, which hides one going.
                gone++;
            }
            // An Empty that filled the bag would have left no slot, so it hid the drop.
            if (tick <= droppingUntil && gone > 0 || pending == Use.EMPTY && overflowed && freeSlot) {
                spent.add(dropping);
                dropping = null;
            } else if (gone != 0 || tick > droppingUntil) {
                dropping = null;
            }
        }
        Map<Integer, Integer> inventoryNow = new HashMap<>(bag);
        spent.forEach(id -> inventoryNow.merge(id, 1, Integer::sum));
        if (inventory != null) {
            int arrived = -emptied;
            for (Tier tier : Tier.values()) {
                arrived += Gear.count(inventoryNow, tier.logId) - Gear.count(inventory, tier.logId);
            }
            boolean taken = open && total() < CAPACITY && (pending != null || arrived <= 0);
            if (pickedUp != null && taken) {
                logs.merge(pickedUp, 1, Integer::sum);
                trace.accept("basket took a picked up log");
                changed = true;
            } else if (pickedUp != null) {
                // It went in the bag, so it is not one the basket gave.
                inventoryNow.merge(pickedUp, -1, Integer::sum);
            }
            if (chopped && taken) {
                // How many were chopped is not known.
                known = false;
                changed = true;
            }
        }
        boolean pickedInside = open && (pickedUp != null || chopped);
        if (pickedInside && inventory == null) {
            known = false;
        }
        pickedUp = null;
        chopped = false;
        if (withdrawing != null && inventory != null) {
            // Another wood can only have gone in. More of it is from a withdrawal before this one.
            int gained = 0;
            for (Tier tier : Tier.values()) {
                int gain = Gear.count(inventoryNow, tier.logId) - Gear.count(inventory, tier.logId);
                gained += withdrawing == tier.logId ? gain : Math.min(0, gain);
            }
            if (bagFilled || gained != 0 || nothingToFill || tick > withdrawnAt + INTERRUPTED_WINDOW) {
                if (filledAfter && pending == Use.FILL && withdrawal == 0 && gained == 0 && !bagFilled) {
                    // However many there were went straight inside.
                    known = false;
                    changed = true;
                    drop("withdrawal not seen");
                } else if (filledAfter && pending == Use.FILL) {
                    // They reached the bag first. Of a bag that was full, every empty slot is a log that went inside.
                    inventory.merge(withdrawing, bagFilled ? gained + freeSlots : withdrawal, Integer::sum);
                } else if (pending == Use.EMPTY && !overflowed && gained > 0) {
                    // An Empty that gives anything says so, and this one has not yet.
                    inventory.merge(withdrawing, gained, Integer::sum);
                }
                withdrawing = null;
            }
        }
        bagFilled = false;
        if (refilled && inventory != null) {
            // No log is lost between the two, so whatever the bag did not gain is in the basket.
            for (Tier tier : Tier.values()) {
                int gained = Gear.count(inventoryNow, tier.logId) - Gear.count(inventory, tier.logId);
                // More of a wood than was counted means the count was wrong.
                known &= gained <= count(tier.logId);
                logs.put(tier.logId, Math.max(0, count(tier.logId) - gained));
            }
            earlier = null;
            filledAt = -1;
            pending = total() > 0 ? null : pending;
            changed = true;
        }
        refilled = false;
        if (full) {
            if (known && pending == Use.FILL && inventory != null && movesAs(Use.FILL, inventoryNow)) {
                // Clicked twice: the logs that went in are counted below, and show which wood filled it.
                full = false;
            }
            changed |= full && fillUp(inventoryNow);
            full = false;
        }
        if (pending != null && pending != Use.OTHER && until >= 0 && inventory == null) {
            // Clicked before the bag was ever seen, so there is no telling what moved.
            known = false;
            changed = true;
            drop("bag not seen yet");
        }
        if (pending != null && inventory != null) {
            if (until < 0) {
                until = tick + WINDOW;
            }
            if (tick <= until) {
                Use latest = pending;
                if (earlier != null && movesAs(earlier, inventoryNow)) {
                    boolean latestInterrupted = interrupted;
                    pending = earlier;
                    interrupted = earlierInterrupted;
                    changed |= moved(inventoryNow, bankNow, freeSlot);
                    pending = latest;
                    interrupted = latestInterrupted;
                    earlier = null;
                } else {
                    changed |= moved(inventoryNow, bankNow, freeSlot);
                }
            } else {
                // A click that moved nothing may just not have happened, so it says nothing about the count.
                drop("nothing moved");
            }
        }
        if (filledAt >= 0 && pending != Use.FILL && inventory != null) {
            if (tick <= filledAt + INTERRUPTED_WINDOW && total() < CAPACITY && fills(inventoryNow)) {
                // The answer to an Empty clicked around the same time came first, and hid this.
                Use latest = pending;
                pending = Use.FILL;
                interrupted = false;
                changed |= moved(inventoryNow, bankNow, freeSlot);
                pending = latest;
            } else if (tick > filledAt + INTERRUPTED_WINDOW) {
                filledAt = -1;
            }
        }
        // Only now: with Empty clicked twice, the first one's logs arrive in the same tick as the second's refusal.
        if (noRoom && pending != Use.FILL) {
            drop("no room");
        }
        noRoom = false;
        if (nothingToFill && pending == Use.FILL) {
            drop("no logs");
        }
        nothingToFill = false;
        if (overflowed && inventory != null) {
            // It gave all there was room for. With nothing seen arriving, something else took the room at once.
            if (pending == Use.EMPTY) {
                known = false;
                drop("arrived unseen");
                changed = true;
            }
            overflowed = false;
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
        if (unsure(tick, pickedInside)) {
            known = false;
            changed = true;
            trace.accept("basket unsure: several things at once");
        }
        now = tick;
        inventory = new HashMap<>(bag);
        spent.clear();
        bank = bankNow == null ? null : logsIn(bankNow);
        return changed;
    }

    /** Whether too much landed at about the same time to tell what the basket's part of it was. */
    private boolean unsure(int tick, boolean inside) {
        int kinds = 0;
        for (List<Integer> landing : List.of(fills, empties, withdrawals, builds, others)) {
            // A click takes a tick at most to land, and what is not the basket's can then still hide the next.
            landing.removeIf(at -> at < tick - (landing == others ? 2 : 1));
            kinds += landing.isEmpty() ? 0 : 1;
        }
        boolean used = !fills.isEmpty() || !empties.isEmpty();
        return known
                && (!proved || inside)
                && (used || inside)
                && (kinds > 2
                        || twoWoods && !withdrawals.isEmpty()
                        || others.size() > 1
                        || kinds > 1 && !others.isEmpty()
                        || !empties.isEmpty() && !withdrawals.isEmpty());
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

    /** Whether the logs that left the bag are all a Fill would take, rather than the few another action uses. */
    private boolean fills(Map<Integer, Integer> inventoryNow) {
        int had = 0;
        int have = 0;
        for (Tier tier : Tier.values()) {
            had += Gear.count(inventory, tier.logId);
            have += Gear.count(inventoryNow, tier.logId);
        }
        int left = have - spent.size();
        return had - have > 0 && (left <= 0 || had - have >= CAPACITY - total());
    }

    private boolean moved(Map<Integer, Integer> inventoryNow, Map<Integer, Integer> bankNow, boolean freeSlot) {
        int toInventory = 0;
        int toBank = 0;
        int before = total();
        if (pending == Use.FILL && interrupted && !fills(inventoryNow)) {
            return false;
        }
        for (Tier tier : Tier.values()) {
            int id = tier.logId;
            int inventoryGain = Gear.count(inventoryNow, id) - Gear.count(inventory, id);
            int bankGain = pending == Use.FILL || bank == null || bankNow == null
                    ? 0
                    : Gear.count(bankNow, id) - Gear.count(bank, id);
            if (pending == Use.EMPTY) {
                // Emptying takes nothing from the bank, so a loss is an earlier withdrawal being reported.
                bankGain = Math.max(0, bankGain);
            }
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
            } else if (interrupted && -gained > CAPACITY - total()) {
                // The rest went on whatever else was clicked.
                logs.put(id, count(id) + CAPACITY - total());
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
        filledAt = pending == Use.FILL ? -1 : filledAt;
        // The bank takes everything, so any deposit from a basket leaves it empty.
        if (toBank > 0 && toInventory == 0 || pending == Use.EMPTY && toInventory > 0 && freeSlot && !overflowed) {
            if (known && pending == Use.EMPTY && toBank == 0) {
                check(before, toInventory);
            }
            logs.clear();
            known = true;
        } else if (pending == Use.FILL && toInventory < 0 && toBank == 0) {
            fillUp(inventoryNow);
        }
        // One click moves logs once. The second of a double click finds a full bag or an empty basket.
        pending = null;
        earlier = null;
        return true;
    }

    /** Takes the basket to be full if the inventory still has logs it did not accept. */
    private boolean fillUp(Map<Integer, Integer> inventoryNow) {
        for (Tier tier : Tier.values()) {
            int used = Collections.frequency(spent, tier.logId);
            if (Gear.count(inventoryNow, tier.logId) > used) {
                logs.put(tier.logId, count(tier.logId) + CAPACITY - total());
                known = true;
                return true;
            }
        }
        return false;
    }

    /** The bank has been given everything inside, whatever was counted. */
    void banked() {
        trace.accept("basket banked, counted=" + total());
        logs.clear();
        known = true;
        drop("banked");
    }

    /** @param message a game message with tags removed */
    boolean message(String message) {
        // Filling with leaves moves no logs.
        if (message.contains("Forestry kit")) {
            drop("leaves");
            return false;
        }
        if (message.contains("empty")) {
            // The Empty is answered, so later answers are for the Fill after it.
            filledBefore = false;
        }
        if (message.startsWith("You can't empty your basket")) {
            noRoom = true;
            return false;
        }
        if (message.startsWith("You don't have enough inventory space")) {
            bagFilled = true;
            return false;
        }
        if (message.startsWith("You have no logs that can be stored")) {
            if (filledBefore) {
                // From a Fill before the Empty, not the one after it. Several clicks each get their own.
                return false;
            }
            nothingToFill = true;
            return false;
        }
        if (message.contains("basket is full") || message.contains("basket is already full")) {
            // Which wood fills it comes from what is left in the inventory.
            full = true;
            // That settles the count, whatever arrived from the bank.
            withdrawing = null;
            return false;
        }
        if (message.startsWith("You erect a")) {
            for (Tier tier : Tier.values()) {
                if (message.contains(" " + tier.title.toLowerCase() + " ")) {
                    spent.add(tier.logId);
                    builds.add(now + 1);
                }
            }
            return false;
        }
        if (message.startsWith("You empty as many")) {
            overflowed = true;
            if (pending == null) {
                // Clicked more than once, and a slot came free in between.
                pending = Use.EMPTY;
                until = -1;
            }
            // A Fill just before it can hide what came out, and the other way round.
            refilled = pending == Use.EMPTY && earlier == Use.FILL;
            // If it was full, that was before this.
            full &= !refilled;
            return false;
        }
        if (message.equals("You empty your basket.") && pending == Use.FILL) {
            // Filled again at once, so some of them may be back inside before the bag is next seen.
            refilled = true;
            return false;
        }
        if (refilled && message.contains("basket is empty")) {
            // The second of a double click, still before the Fill.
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
            boolean banked = message.contains("into the bank");
            if (banked) {
                // Nothing of it will show in the bag.
                empties.clear();
            }
            claimed = wasKnown && !banked ? before : null;
            if (banked && withdrawing != null && withdrawal > 0) {
                // All of them includes those it was only just given.
                withdrawal += count(withdrawing);
            }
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
        proved = pending != Use.FILL;
        if (message.startsWith("The basket contains")) {
            if (wasKnown) {
                check(before, total());
            }
            // A log basket's Check goes on to offer to empty it, through a dialog rather than the item.
            pending = Use.EMPTY;
            until = -1;
        } else if (pending != Use.FILL) {
            // The message has already counted any logs that are about to show up as moved. A Fill clicked since is
            // still to come.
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
