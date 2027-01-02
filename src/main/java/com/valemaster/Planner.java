package com.valemaster;

import java.util.List;
import java.util.Map;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ItemID;

/** Works out the single next thing to do. Has no client access, so it can be tested. */
final class Planner {
    static final int AT_SITE = 8;

    /** Extra tiles a stop at another totem may add and still count as on the way. */
    private static final int DETOUR = 4;

    /** The same once heading there, so that walking around something does not change the plan. */
    private static final int KEEP_DETOUR = 30;

    private Planner() {}

    enum Action {
        BANK,
        EMPTY_BASKET,
        WITHDRAW_LOGS,
        FILL_BASKET,
        BUILD,
        CARVE,
        FLETCH,
        STRING,
        DECORATE,
        COLLECT,
        WAIT
    }

    /** What to do on the way to a totem that still needs decorations made. */
    enum Cue {
        NONE,
        RUN,
        FLETCH_NOW,
        KEEP_RUNNING
    }

    /** Moving cancels fletching but not the other way round, so the run has to be clicked first. */
    static Cue cue(Step step, WorldPoint player, boolean moving, boolean fletching) {
        if (step.making() + step.stringing == 0
                || step.site == null
                || step.site.location.distanceTo(player) <= AT_SITE) {
            return Cue.NONE;
        }
        if (fletching) {
            return moving ? Cue.KEEP_RUNNING : Cue.RUN;
        }
        return moving ? Cue.FLETCH_NOW : Cue.RUN;
    }

    /**
     * The cue to show. One tick of movement or animation can be misread, so a swap between running and fletching
     * has to be seen twice. Starting and stopping are shown at once.
     */
    static Cue settle(Cue shown, Cue seen, Cue now) {
        return shown == Cue.NONE || now == Cue.NONE || now == seen ? now : shown;
    }

    /**
     * Whether to hold the last step for a tick. Items and totem varbits can update on different ticks, which for
     * that tick looks like a shortage.
     */
    static boolean hold(Action before, Action now) {
        return now == Action.BANK && before != null && before != Action.BANK;
    }

    /** The knife the player brought: one in the bag before a wielded one, the fletching knife before a plain one. */
    static int knife(int[] bag, boolean fletchingKnifeWorn) {
        if (has(bag, ItemID.FLETCHING_KNIFE)) {
            return ItemID.FLETCHING_KNIFE;
        }
        return fletchingKnifeWorn && !has(bag, ItemID.KNIFE) ? ItemID.FLETCHING_KNIFE : ItemID.KNIFE;
    }

    /**
     * The decorations in the bag in the order a totem takes them: every one of the kind that comes first, then every
     * one of the next kind. The order of the slots decides only which kind is first.
     */
    static int[] decorationOrder(int[] bag, Tier tier) {
        Map<Integer, Integer> kinds = new java.util.LinkedHashMap<>();
        for (int id : bag) {
            for (Tier.Decoration decoration : tier.decorations) {
                if (decoration.id == id) {
                    kinds.merge(id, 1, Integer::sum);
                }
            }
        }
        int[] order =
                new int[kinds.values().stream().mapToInt(Integer::intValue).sum()];
        int next = 0;
        for (Map.Entry<Integer, Integer> kind : kinds.entrySet()) {
            java.util.Arrays.fill(order, next, next += kind.getValue(), kind.getKey());
        }
        return order;
    }

    private static boolean has(int[] bag, int item) {
        return java.util.Arrays.stream(bag).anyMatch(id -> id == item);
    }

    static final class Step {
        final Action action;
        final Site site;
        /** Decorations to fletch before this totem can be finished. */
        final int toFletch;
        /** More worth making while there is time, without costing a later totem its logs. */
        final int spare;
        /** Everything is standing and the load is thin, so there is time to restock if wanted. */
        boolean topUp;
        /** Spare ones whose logs are still in the basket. */
        int stored;
        /** Bows to string on the way, so that the next totem gets strung ones. */
        int stringing;

        Step(Action action, Site site, int toFletch) {
            this(action, site, toFletch, 0);
        }

        Step(Action action, Site site, int toFletch, int spare) {
            this.action = action;
            this.site = site;
            this.toFletch = toFletch;
            this.spare = spare;
        }

        int making() {
            return toFletch + spare;
        }

        @Override
        public String toString() {
            return action
                    + (site == null ? "" : " " + site)
                    + (toFletch > 0 ? " fletch=" + toFletch : "")
                    + (spare > 0 ? " spare=" + spare : "")
                    + (stored > 0 ? " stored=" + stored : "")
                    + (stringing > 0 ? " string=" + stringing : "");
        }
    }

    /**
     * @param last the site most recently worked on, or null at the start of a run
     * @param heading the site the player was already sent to, or null
     * @param supplies what the carried items can build with, or null
     * @param collectAt offerings worth picking up; 0 never
     * @param basket logs of the supplies' tier in the basket
     */
    static Step next(
            Map<Site, TotemState> totems,
            Site last,
            Site heading,
            WorldPoint player,
            Gear.Supplies supplies,
            Map<Integer, Integer> inventory,
            int fletching,
            int collectAt,
            int basket) {
        for (TotemState totem : totems.values()) {
            totem.passed = supplies != null
                    && totem.carved() == 3
                    && otherWood(totem, supplies.tier)
                    && Gear.decorations(inventory, totem.wood(), fletching) == 0;
        }
        Site here = null;
        for (Site site : Site.values()) {
            if (site.location.distanceTo(player) <= AT_SITE) {
                here = site;
            }
        }
        if (here != null && collectable(totems.get(here), collectAt)) {
            return new Step(Action.COLLECT, here, 0);
        }

        Site target = here != null && totems.get(here).pending() ? here : null;
        // Walking past one there is too little for, on the way to one that can be finished.
        if (target != null
                && heading != null
                && totems.get(heading).pending()
                && !covered(totems.get(here), supplies, inventory, fletching, basket)
                && covered(totems.get(heading), supplies, inventory, fletching, basket)) {
            target = heading;
        }
        List<Site> loop = List.of(Site.values());
        int from = here != null ? here.ordinal() : last != null ? last.ordinal() : -1;
        for (int i = 1; target == null && i <= loop.size(); i++) {
            Site site = loop.get(Math.floorMod(from + i, loop.size()));
            if (totems.get(site).pending()) {
                target = site;
            }
        }
        // One behind in the loop may have fallen since, and a trip from the bank can go right past it.
        Site next = target;
        // Also kept while passing a totem that needs nothing.
        if (target != null
                && target != here
                && heading != null
                && totems.get(heading).pending()
                && detour(player, heading, target) <= KEEP_DETOUR) {
            target = heading;
        }
        if (here == null && target != null) {
            Site end = target;
            for (Site site : loop) {
                if (totems.get(site).pending()
                        && detour(player, site, end) <= DETOUR
                        // One it would not keep to would send the player back and forth.
                        && detour(player, site, next) <= KEEP_DETOUR / 2
                        && player.distanceTo(site.location) < player.distanceTo(target.location)
                        // Nor one that means going to the bank when the supplies would do for this one.
                        && (covered(totems.get(site), supplies, inventory, fletching, basket)
                                || !covered(totems.get(target), supplies, inventory, fletching, basket))) {
                    target = site;
                }
            }
        }
        boolean waiting = target == null;
        if (waiting) {
            for (Site site : loop) {
                if (collectable(totems.get(site), collectAt)) {
                    return new Step(Action.COLLECT, site, 0);
                }
            }
            // Head for the next to fall. Ties go to the one being stood at, so that walking up to a totem does not
            // send the player on to another, and otherwise to whichever comes first round the loop.
            for (int i = here != null ? 0 : 1; i <= loop.size(); i++) {
                Site site = loop.get(Math.floorMod(from + i, loop.size()));
                if (target == null || totems.get(site).durability < totems.get(target).durability) {
                    target = site;
                }
            }
        }

        // A totem about to fall has to be rebuilt from nothing.
        TotemState totem = waiting ? TotemState.EMPTY : totems.get(target);
        if (supplies == null) {
            return new Step(Action.BANK, target, 0);
        }
        // Another wood takes nothing from the load, which then has to do for the totem after it.
        boolean other = otherWood(totem, supplies.tier);
        int buildLog = totem.built() && !other ? 0 : 1;
        int needed = other ? 4 : 4 - totem.decorations;
        int carried = Gear.decorations(inventory, supplies.tier, fletching);
        int toFletch = supplies.method == ValeMasterConfig.Method.FLETCH ? Math.max(0, needed - carried) : 0;
        int logs = Gear.count(inventory, supplies.tier.logId);
        int cost = supplies.decoration.logs;
        if (!(other && target == here) && !covered(totem, supplies, inventory, fletching, basket)) {
            return new Step(Action.BANK, target, 0);
        }
        if (other) {
            return new Step(totem.carved() < 3 ? Action.CARVE : Action.DECORATE, target, 0);
        }
        // Logs in the basket can be neither built with nor fletched, so they come out on the way there.
        if (logs < buildLog + cost * toFletch) {
            return new Step(Action.EMPTY_BASKET, target, 0);
        }

        int ahead = 0;
        int stored = 0;
        if (supplies.method == ValeMasterConfig.Method.FLETCH) {
            // A totem takes a log to build and four decorations. Making up to four a totem for as many as the
            // supplies cover costs none of them, as long as the build logs are left alone.
            int spent = (totem.built() ? 1 : 0) + cost * totem.decorations;
            int covered = (logs + basket + cost * carried + spent) / (1 + 4 * cost);
            int total = Math.max(0, 4 * covered - totem.decorations - carried - toFletch);
            ahead = Math.max(0, Math.min(total, (logs - buildLog) / cost - toFletch));
            stored = total - ahead;
        }

        Action action;
        if (waiting) {
            boolean there = target.location.distanceTo(player) <= AT_SITE;
            action = there && toFletch + ahead > 0 ? Action.FLETCH : Action.WAIT;
        } else if (!totem.built()) {
            action = Action.BUILD;
        } else if (totem.carved() < 3) {
            action = Action.CARVE;
        } else {
            action = toFletch > 0 ? Action.FLETCH : Action.DECORATE;
        }
        Step step = new Step(action, target, toFletch, ahead);
        step.stored = stored;
        int totemsWorth = Gear.HALF_LOOP;
        step.topUp = waiting
                && (supplies.method == ValeMasterConfig.Method.PREMADE
                        ? carried < 4 * totemsWorth || logs + basket < totemsWorth
                        : logs + basket + cost * carried < (1 + 4 * cost) * totemsWorth);
        return step;
    }

    /** Whether what is carried is enough to finish the totem. */
    private static boolean covered(
            TotemState totem, Gear.Supplies supplies, Map<Integer, Integer> inventory, int fletching, int basket) {
        if (supplies == null) {
            return false;
        }
        boolean other = otherWood(totem, supplies.tier);
        int buildLog = totem.built() && !other ? 0 : 1;
        int missing = (other ? 4 : 4 - totem.decorations) - Gear.decorations(inventory, supplies.tier, fletching);
        int logs = Gear.count(inventory, supplies.tier.logId) + basket;
        return supplies.premade()
                ? missing <= 0 && logs >= buildLog
                : logs >= buildLog + supplies.decoration.logs * Math.max(0, missing);
    }

    /** What the logs and decorations in a full bag can do for a totem before the basket is emptied, or null. */
    static Step useUp(Site site, TotemState totem, Gear.Supplies supplies, int decorations, int logs) {
        if (!totem.pending()) {
            return logs > 0 ? new Step(Action.WAIT, site, 0) : null;
        }
        if (!totem.built()) {
            return logs > 0 ? new Step(Action.BUILD, site, 0) : null;
        }
        if (totem.carved() < 3) {
            return new Step(Action.CARVE, site, 0);
        }
        if (decorations > 0) {
            return new Step(Action.DECORATE, site, 0);
        }
        int makes = Math.min(4 - totem.decorations, logs / supplies.decoration.logs);
        return makes > 0 ? new Step(Action.FLETCH, site, makes) : null;
    }

    /**
     * Adds any stringing to a step, once nothing the next totem needs is left to fletch. Only the unstrung bows the
     * totem would take want a string.
     *
     * @param bag the item in each inventory slot, in order
     */
    static Step string(Step step, TotemState totem, Tier tier, WorldPoint player, int[] bag, int strings) {
        if (step.toFletch > 0
                || step.site == null
                || totem.pending() && otherWood(totem, tier)
                || step.action == Action.BANK
                || step.action == Action.EMPTY_BASKET
                || step.action == Action.COLLECT) {
            return step;
        }
        boolean waiting = step.action == Action.WAIT || !totem.pending();
        int needed = waiting ? 4 : 4 - totem.decorations;
        int unstrung = (int) java.util.Arrays.stream(decorationOrder(bag, tier))
                .limit(needed)
                .filter(id -> tier.unstrung().stream().anyMatch(d -> d.id == id))
                .count();
        int count = Math.max(0, Math.min(unstrung, strings));
        if (count == 0) {
            return step;
        }
        // At the site, string before the bows go on the totem. Waiting there is as good a time as any.
        boolean due = waiting || step.action == Action.DECORATE;
        Action action = due && step.site.location.distanceTo(player) <= AT_SITE ? Action.STRING : step.action;
        Step result = new Step(action, step.site, step.toFletch, step.spare);
        result.topUp = step.topUp;
        result.stored = step.stored;
        result.stringing = count;
        return result;
    }

    /**
     * The next move when stocking up at an open bank with a basket: take logs, fill the basket from the
     * inventory, and repeat until both are full. Null once they are, or the bank has run out.
     */
    static Action loading(int inventoryLogs, int basketLogs, int freeSlots, int bankLogs) {
        if (basketLogs < Basket.CAPACITY && inventoryLogs > 0) {
            return Action.FILL_BASKET;
        }
        return freeSlots > 0 && bankLogs > 0 ? Action.WITHDRAW_LOGS : null;
    }

    /** Extra tiles to walk to one site by way of another. */
    private static int detour(WorldPoint from, Site by, Site to) {
        return from.distanceTo(by.location) + by.location.distanceTo(to.location) - from.distanceTo(to.location);
    }

    private static boolean otherWood(TotemState totem, Tier tier) {
        return totem.wood() != null && totem.wood() != tier;
    }

    static boolean collectable(TotemState totem, int collectAt) {
        return collectAt > 0 && totem.offerings >= collectAt;
    }
}
