package com.valemaster;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.runelite.api.coords.WorldPoint;

/**
 * Picks two ent trail flowers worth stepping on along the way. Both have to be stepped on for the bonus, so
 * they are chosen as a pair and seen through.
 */
final class TrailRoute {
    /** The furthest apart two flowers of one trail are taken to be. */
    private static final int PAIR_SPREAD = 10;
    /** Slack before a chosen pair is given up, so the choice does not flicker as the player moves. */
    private static final int SLACK = 5;
    /** A flower that vanishes this close to the player was stepped on. */
    private static final int STEPPED = 3;
    /** Getting this much further from the next flower than the player had been means it was passed by. */
    private static final int PASSED = 8;

    private final List<WorldPoint> remaining = new ArrayList<>();
    /** Flowers passed by, not suggested again while they last. */
    private final Set<WorldPoint> ignored = new HashSet<>();
    /** Pairs that turned out too long a walk, until the destination changes. */
    private final Set<Set<WorldPoint>> tooFar = new HashSet<>();

    private WorldPoint heading;
    /** The flower being approached, and the nearest the player has been to it. */
    private WorldPoint approaching;

    private int closest;

    /** The chosen pair has been found worth the walk, so the player can be told. */
    private boolean confirmed;

    /** The flowers still to step on, in order. */
    List<WorldPoint> remaining() {
        return remaining;
    }

    /** The flowers to show: none while the chosen pair is still being measured. */
    List<WorldPoint> shown() {
        return confirmed ? remaining : List.of();
    }

    void confirm() {
        confirmed = true;
    }

    void clear() {
        remaining.clear();
        confirmed = false;
    }

    /** Gives up on the chosen pair, unless the first has already been stepped on. */
    void reject() {
        if (remaining.size() == 2) {
            tooFar.add(Set.copyOf(remaining));
            remaining.clear();
        }
    }

    /**
     * @param unused flowers nobody has stepped on
     * @param maxDetour extra tiles worth walking for the bonus; 0 never
     */
    void update(Collection<WorldPoint> unused, WorldPoint player, WorldPoint target, int maxDetour) {
        ignored.retainAll(unused);
        if (!target.equals(heading)) {
            heading = target;
            tooFar.clear();
        }
        if (!remaining.isEmpty()) {
            WorldPoint next = remaining.get(0);
            int distance = player.distanceTo(next);
            if (!next.equals(approaching)) {
                approaching = next;
                closest = distance;
            }
            closest = Math.min(closest, distance);
            if (unused.contains(next) && distance > closest + PASSED) {
                ignored.addAll(remaining);
                remaining.clear();
            }
        }
        boolean started = remaining.size() == 1;
        for (WorldPoint flower : List.copyOf(remaining)) {
            if (!unused.contains(flower)) {
                if (flower.distanceTo(player) > STEPPED) {
                    // It went without being stepped on, so the pair cannot be completed.
                    remaining.clear();
                    started = false;
                    break;
                }
                remaining.remove(flower);
                started = true;
            }
        }
        if (started && !remaining.isEmpty()) {
            return;
        }
        if (remaining.size() == 2 && detour(player, remaining.get(0), remaining.get(1), target) <= maxDetour + SLACK) {
            return;
        }
        // The way there turned out longer than it looked. Chosen again, it would send the player back and forth.
        reject();
        remaining.clear();
        confirmed = false;
        int best = maxDetour + 1;
        for (WorldPoint first : unused) {
            for (WorldPoint second : unused) {
                int cost = detour(player, first, second, target);
                if (maxDetour > 0
                        && !first.equals(second)
                        && !ignored.contains(first)
                        && !ignored.contains(second)
                        && !tooFar.contains(Set.of(first, second))
                        && first.distanceTo(second) <= PAIR_SPREAD
                        && cost < best) {
                    best = cost;
                    remaining.clear();
                    remaining.add(first);
                    remaining.add(second);
                }
            }
        }
    }

    private static int detour(WorldPoint player, WorldPoint first, WorldPoint second, WorldPoint target) {
        return player.distanceTo(first)
                + first.distanceTo(second)
                + second.distanceTo(target)
                - player.distanceTo(target);
    }
}
