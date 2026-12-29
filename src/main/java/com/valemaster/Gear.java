package com.valemaster;

import java.util.ArrayList;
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
     * @param available what is carried and banked together
     * @param usePremade false when the player has chosen to fletch everything
     */
    static Trip trip(
            Supplies supplies,
            int otherSlots,
            boolean basket,
            int pending,
            Map<Integer, Integer> available,
            int fletching,
            boolean usePremade) {
        boolean premadeOnly = supplies.method == ValeMasterConfig.Method.PREMADE;
        int cost = supplies.decoration.logs;
        int totems = tripSize(pending, otherSlots, basket, supplies.method, cost);
        int free = SLOTS - otherSlots;
        // Each totem still needs a log to build it, however many decorations there are. With a basket one
        // slot stays clear of decorations, or enough for a shield and a build log, to empty logs into.
        int buildable = Math.min(totems, count(available, supplies.tier.logId));
        int room = !usePremade ? 0 : Math.min(4 * buildable, basket ? free - (2 * cost - 1) : free);

        Map<Integer, Integer> decorations = new LinkedHashMap<>();
        List<Tier.Decoration> most = new ArrayList<>(supplies.tier.decorations);
        most.sort((a, b) -> Integer.compare(count(available, b.id), count(available, a.id)));
        for (Tier.Decoration decoration : most) {
            int take = Math.min(room, count(available, decoration.id));
            if (decoration.level <= fletching && take > 0) {
                decorations.put(decoration.id, take);
                room -= take;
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

    /** The best tier the items can build a totem with, or null. {@code only} restricts the tier. */
    static Supplies supplies(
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
            if (method == ValeMasterConfig.Method.FLETCH) {
                return new Supplies(tier, method, tier.toFletch(fletching, fletchFor));
            }
            if (method == ValeMasterConfig.Method.PREMADE) {
                Tier.Decoration most = tier.decorations.stream()
                        .filter(d -> d.level <= fletching)
                        .max((a, b) -> Integer.compare(count(items, a.id), count(items, b.id)))
                        .orElseThrow();
                return new Supplies(tier, method, most);
            }
        }
        return null;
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

    /** Why {@link #supplies} found nothing, in words for the player. */
    static String shortfall(Map<Integer, Integer> items, int fletching, ValeMasterConfig.Method wanted, Tier only) {
        String wood = only == null ? "" : only.title.toLowerCase() + " ";
        if (wanted != ValeMasterConfig.Method.PREMADE) {
            return "Not enough " + wood + "logs";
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

    /** Totems to take supplies for, given the slots other items occupy and whether a basket holds logs. */
    static int tripSize(int pending, int otherSlots, boolean basket, ValeMasterConfig.Method method, int cost) {
        int free = SLOTS - otherSlots;
        int wanted = pending == 0 ? Site.values().length : pending;
        int fits;
        if (!basket) {
            fits = Math.min(HALF_LOOP, free / (1 + 4 * cost));
        } else if (method == ValeMasterConfig.Method.PREMADE) {
            // The logs ride in the basket, leaving the slots for four decorations a totem and one to empty into.
            fits = (free - 1) / 4;
        } else {
            fits = (free + Basket.CAPACITY) / (1 + 4 * cost);
        }
        return Math.max(1, Math.min(wanted, fits));
    }
}
