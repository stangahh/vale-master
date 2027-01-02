package com.valemaster;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.runelite.api.gameval.ItemID;

/** Chooses the loadout from what the player owns. */
final class Gear {
    private static final int SLOTS = 28;
    static final int HALF_LOOP = 4;

    private static final List<List<String>> RUN_SLOTS = List.of(
            List.of("Graceful hood", "Carpenter's helmet"),
            List.of("Graceful top", "Carpenter's shirt"),
            List.of("Graceful legs", "Carpenter's trousers"),
            List.of("Graceful boots", "Carpenter's boots"),
            List.of("Graceful gloves"),
            List.of("Max cape", "Agility cape(t)", "Agility cape", "Graceful cape"));

    private Gear() {}

    static final class Supplies {
        final Tier tier;
        final ValeMasterConfig.Method method;
        final Tier.Decoration decoration;

        boolean premade() {
            return method == ValeMasterConfig.Method.PREMADE;
        }

        Supplies(Tier tier, ValeMasterConfig.Method method, Tier.Decoration decoration) {
            this.tier = tier;
            this.method = method;
            this.decoration = decoration;
        }
    }

    /** What to set out with. */
    static final class Trip {
        /** Premade decorations to take, by item, in the order they are laid out. */
        final Map<Integer, Integer> decorations;
        /** Logs to take, counting those in the basket. */
        final int logs;

        final int inBasket;

        Trip(Map<Integer, Integer> decorations, int logs, int inBasket) {
            this.decorations = decorations;
            this.logs = logs;
            this.inBasket = inBasket;
        }

        int decorationCount() {
            return decorations.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    /**
     * Premade decorations get the inventory slots first, and logs cover the rest.
     *
     * @param otherSlots slots taken by gear and anything else
     * @param available what can be used, as {@link #available} gives it
     * @param carried what is in the bag already
     */
    static Trip trip(
            Supplies supplies,
            int otherSlots,
            boolean basket,
            int pending,
            Map<Integer, Integer> available,
            Map<Integer, Integer> carried,
            int fletching) {
        boolean premadeOnly = supplies.premade();
        int cost = supplies.decoration.logs;
        int ready = premadeOnly ? 4 * Site.values().length : decorations(available, supplies.tier, fletching);
        int totems = tripSize(pending, otherSlots, basket, supplies.method, cost, ready);
        int free = SLOTS - otherSlots;
        // Each totem still needs a log to build it, however many decorations there are. With a basket one
        // slot stays clear of decorations to empty logs into, or enough for a shield and a build log.
        int buildable = Math.min(totems, count(available, supplies.tier.logId));
        int reserved = premadeOnly ? 1 : 2 * cost - 1;
        int room = Math.max(0, Math.min(4 * buildable, basket ? free - reserved : free));

        Map<Integer, Integer> decorations = new LinkedHashMap<>();
        List<Tier.Decoration> most = new ArrayList<>(supplies.tier.decorations);
        most.sort((a, b) -> Integer.compare(count(available, b.id), count(available, a.id)));
        most.removeIf(decoration -> decoration.level > fletching);
        // Those in the bag have their slots already, whatever kind the bank has most of.
        for (Map<Integer, Integer> from : List.of(carried, available)) {
            for (Tier.Decoration decoration : most) {
                int take = Math.min(room, count(from, decoration.id) - count(decorations, decoration.id));
                if (take > 0) {
                    decorations.merge(decoration.id, take, Integer::sum);
                    room -= take;
                }
            }
        }
        int taken = decorations.values().stream().mapToInt(Integer::intValue).sum();

        int logs;
        if (premadeOnly) {
            logs = totems;
        } else if (basket) {
            // Fletching with a basket takes all it can: a full basket and every spare slot.
            logs = Basket.CAPACITY + Math.max(0, free - taken);
        } else {
            logs = (1 + 4 * cost) * totems - cost * taken;
        }
        return new Trip(decorations, logs, basket ? Math.min(Basket.CAPACITY, logs) : 0);
    }

    static int count(Map<Integer, Integer> items, int id) {
        return items.getOrDefault(id, 0);
    }

    static int decorations(Map<Integer, Integer> items, Tier tier, int fletching) {
        return tier.decorations.stream()
                .filter(d -> d.level <= fletching)
                .mapToInt(d -> count(items, d.id))
                .sum();
    }

    /**
     * The best tier the items can cover half a loop with, failing that any totem, or null. {@code only} restricts
     * the tier.
     */
    static Supplies supplies(
            Map<Integer, Integer> items,
            int fletching,
            ValeMasterConfig.Method wanted,
            Tier only,
            ValeMasterConfig.FletchFor fletchFor) {
        Supplies fallback = null;
        Tier[] tiers = Tier.values();
        for (int i = tiers.length - 1; i >= 0; i--) {
            Tier tier = tiers[i];
            if (fletching < tier.level || only != null && only != tier) {
                continue;
            }
            int logs = count(items, tier.logId);
            int premade = decorations(items, tier, fletching);
            boolean canPremade = logs >= 1 && premade >= 4;
            // Premade decorations count towards the first totem, and the rest of it is fletched.
            int cost = tier.toFletch(fletching, fletchFor).logs;
            boolean canFletch = logs >= 1 && logs + Math.min(4, premade) * cost >= 1 + 4 * cost;
            ValeMasterConfig.Method method = null;
            if (wanted == ValeMasterConfig.Method.PREMADE) {
                method = canPremade ? ValeMasterConfig.Method.PREMADE : null;
            } else if (wanted == ValeMasterConfig.Method.FLETCH ? logs >= 1 + 4 * cost : canFletch) {
                method = ValeMasterConfig.Method.FLETCH;
            }
            if (method == null) {
                continue;
            }
            Tier.Decoration decoration = method == ValeMasterConfig.Method.FLETCH
                    ? tier.toFletch(fletching, fletchFor)
                    : tier.decorations.stream()
                            .filter(d -> d.level <= fletching)
                            .max((a, b) -> Integer.compare(count(items, a.id), count(items, b.id)))
                            .orElseThrow();
            Supplies supplies = new Supplies(tier, method, decoration);
            // A better wood that runs out after a totem or two is passed over for one that covers half a loop.
            int used = wanted == ValeMasterConfig.Method.FLETCH ? 0 : Math.min(4 * HALF_LOOP, premade);
            boolean covers = logs >= HALF_LOOP
                    && (method == ValeMasterConfig.Method.PREMADE
                            ? premade >= 4 * HALF_LOOP
                            : logs + used * cost >= HALF_LOOP * (1 + 4 * cost));
            if (covers) {
                return supplies;
            }
            fallback = fallback == null ? supplies : fallback;
        }
        return fallback;
    }

    /**
     * The best tier the player holds anything of, however little, or null. The end of a load can be too
     * small to start on and still finish the totem in front of the player.
     */
    static Supplies leftovers(
            Map<Integer, Integer> items,
            int fletching,
            ValeMasterConfig.Method wanted,
            Tier only,
            ValeMasterConfig.FletchFor fletchFor) {
        Tier[] tiers = Tier.values();
        for (int i = tiers.length - 1; i >= 0; i--) {
            Tier tier = tiers[i];
            if (fletching < tier.level || only != null && only != tier) {
                continue;
            }
            if (wanted != ValeMasterConfig.Method.PREMADE && count(items, tier.logId) > 0) {
                return new Supplies(tier, ValeMasterConfig.Method.FLETCH, tier.toFletch(fletching, fletchFor));
            }
            if (decorations(items, tier, fletching) > 0) {
                return new Supplies(tier, ValeMasterConfig.Method.PREMADE, tier.toFletch(fletching, fletchFor));
            }
        }
        return null;
    }

    /**
     * Why this wood was picked and how to change it, in words for the player.
     *
     * @param best what the bank and everything carried would give
     */
    static String reason(
            Supplies chosen,
            Supplies best,
            int inBasket,
            String basketName,
            Map<Integer, Integer> owned,
            int fletching,
            Tier only) {
        if (only != null) {
            return "You picked " + only.title.toLowerCase() + " in the Logs setting. Set it to Auto to use your best.";
        }
        if (best != null && best.tier.ordinal() > chosen.tier.ordinal()) {
            return (inBasket > 0 ? "Your " + basketName + " still has " + inBasket : "You have some in your bag")
                    + ", so they get used first. To switch, bank them or set Logs to " + best.tier.title + ".";
        }
        for (int i = Tier.values().length - 1; i > chosen.tier.ordinal(); i--) {
            Tier better = Tier.values()[i];
            if (fletching >= better.level && count(owned, better.logId) > 0) {
                return "You have too few " + better.title.toLowerCase() + " supplies for " + HALF_LOOP + " totems.";
            }
        }
        return "The best logs you own and can use.";
    }

    /** Why {@link #supplies} found nothing, in words for the player. */
    static String shortfall(
            Map<Integer, Integer> items,
            int fletching,
            ValeMasterConfig.Method wanted,
            Tier only,
            ValeMasterConfig.FletchFor fletchFor) {
        String wood = only == null ? "" : only.title.toLowerCase() + " ";
        int level = only == null ? Tier.OAK.level : only.level;
        if (fletching < level) {
            return "You need level " + level + " Fletching" + (only == null ? "" : " for " + wood.trim());
        }
        if (wanted != ValeMasterConfig.Method.PREMADE) {
            boolean longbows = fletchFor == ValeMasterConfig.FletchFor.FASTEST_XP
                    && supplies(items, fletching, wanted, only, ValeMasterConfig.FletchFor.FEWEST_LOGS) != null;
            return longbows
                    ? "Not enough " + wood + "logs for shields. Set Fletch for to Fewest logs"
                    : "Not enough " + wood + "logs";
        }
        for (Tier tier : Tier.values()) {
            if ((only == null || only == tier) && decorations(items, tier, fletching) >= 4) {
                return "You need " + (only == null ? "a log" : "a " + wood + "log") + " to build with";
            }
        }
        return "You need 4 premade " + (only == null ? "items of one wood" : wood + "items");
    }

    static boolean has(Map<Integer, Integer> items, int... ids) {
        for (int id : ids) {
            if (count(items, id) > 0) {
                return true;
            }
        }
        return false;
    }

    /** The knife, log basket and outfit worth bringing. Outfits are matched by name to cover recolours. */
    static Set<Integer> equipment(
            Map<Integer, Integer> items, Map<String, Integer> byName, int agility, ValeMasterConfig.Outfit outfit) {
        Set<Integer> chosen = new LinkedHashSet<>();
        chosen.add(has(items, ItemID.FLETCHING_KNIFE) ? ItemID.FLETCHING_KNIFE : ItemID.KNIFE);
        for (int basket : new int[] {
            ItemID.FORESTRY_BASKET_CLOSED, ItemID.FORESTRY_BASKET_OPEN, ItemID.LOG_BASKET_CLOSED, ItemID.LOG_BASKET_OPEN
        }) {
            if (has(items, basket)) {
                chosen.add(basket);
                break;
            }
        }
        if (has(items, ItemID.PENDANT_OF_ATES)) {
            chosen.add(ItemID.PENDANT_OF_ATES);
        }
        // Back to the bank from the far side of the valley.
        for (int whistle : new int[] {
            ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE,
            ItemID.HG_QUETZALWHISTLE_PERFECTED,
            ItemID.HG_QUETZALWHISTLE_ENHANCED,
            ItemID.HG_QUETZALWHISTLE_BASIC
        }) {
            if (has(items, whistle)) {
                chosen.add(whistle);
                break;
            }
        }
        boolean construction = outfit == ValeMasterConfig.Outfit.CONSTRUCTION
                || outfit == ValeMasterConfig.Outfit.AUTO && agility >= 65;
        for (List<String> slot : RUN_SLOTS) {
            List<String> order = new ArrayList<>(slot);
            // There is no Carpenter's cape, so the capes keep their order.
            if (construction && slot.get(0).startsWith("Graceful")) {
                java.util.Collections.reverse(order);
            }
            order.stream().filter(byName::containsKey).findFirst().ifPresent(name -> {
                Integer graceful = name.startsWith("Graceful") ? Graceful.piece(items, RUN_SLOTS.indexOf(slot)) : null;
                chosen.add(graceful != null ? graceful : byName.get(name));
            });
        }
        return chosen;
    }

    /**
     * Totems to take supplies for, given the slots other items occupy and whether a basket holds logs.
     *
     * @param ready decorations already made, which take a slot each rather than their logs
     */
    static int tripSize(
            int pending, int otherSlots, boolean basket, ValeMasterConfig.Method method, int cost, int ready) {
        int free = SLOTS - otherSlots;
        int wanted = pending == 0 ? Site.values().length : pending;
        if (basket && method == ValeMasterConfig.Method.PREMADE) {
            // The logs ride in the basket, leaving the slots for four decorations a totem and one to empty into.
            return Math.max(1, Math.min(wanted, (free - 1) / 4));
        }
        int totems = basket ? wanted : Math.min(HALF_LOOP, wanted);
        int room = basket ? free + Basket.CAPACITY : free;
        while (totems > 1 && slots(totems, cost, ready) > room) {
            totems--;
        }
        return totems;
    }

    /** A build log a totem, the decorations already made, and the logs for the rest. */
    private static int slots(int totems, int cost, int ready) {
        int used = Math.min(4 * totems, ready);
        return totems + used + cost * (4 * totems - used);
    }

    /** Whether there is too little room for even one totem. */
    static boolean cramped(Supplies supplies, int otherSlots, int ready) {
        int cost = supplies.decoration.logs;
        boolean premade = supplies.premade();
        int needed = premade ? 5 : slots(1, cost, ready);
        return SLOTS - otherSlots < needed;
    }

    /**
     * What a trip can draw on. When only fletching, banked decorations are left alone, but those already carried
     * still count.
     */
    static Map<Integer, Integer> available(
            Map<Integer, Integer> bank,
            Map<Integer, Integer> carried,
            int basketLogs,
            Tier tier,
            ValeMasterConfig.Method wanted) {
        Map<Integer, Integer> available = new HashMap<>(bank);
        if (wanted == ValeMasterConfig.Method.FLETCH) {
            tier.decorations.forEach(d -> available.remove(d.id));
        }
        carried.forEach((id, quantity) -> available.merge(id, quantity, Integer::sum));
        if (basketLogs > 0) {
            available.merge(tier.logId, basketLogs, Integer::sum);
        }
        return available;
    }
}
