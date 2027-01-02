package com.valemaster;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntUnaryOperator;

final class TotemState {
    /** Spirit names in the order of the carving dialog; varbit value 1 is the first. */
    static final List<String> SPIRITS = List.of("Buffalo", "Jaguar", "Eagle", "Snake", "Scorpion");

    /** A carved section holds its spirit's number plus this. */
    private static final int CARVED_OFFSET = 9;

    /** A site with nothing built on it. */
    static final TotemState EMPTY = new TotemState(0, new int[3], 0, new int[3], 0, 0);

    final int base;
    final int[] sections;
    final int decorations;
    final int[] spirits;
    final int offerings;
    /** Ent visits the totem has left before it falls. */
    final int durability;
    /** Carved from another wood with nothing carried that fits it, so it is left to fall. Set by the planner. */
    boolean passed;

    TotemState(int base, int[] sections, int decorations, int[] spirits, int offerings, int durability) {
        this.base = base;
        this.sections = sections;
        this.decorations = decorations;
        this.spirits = spirits;
        this.offerings = offerings;
        this.durability = durability;
    }

    static TotemState read(Site site, IntUnaryOperator varbit) {
        int v = site.varbit;
        return new TotemState(
                varbit.applyAsInt(v),
                new int[] {varbit.applyAsInt(v + 3), varbit.applyAsInt(v + 4), varbit.applyAsInt(v + 5)},
                varbit.applyAsInt(v + 6),
                new int[] {varbit.applyAsInt(v + 7), varbit.applyAsInt(v + 8), varbit.applyAsInt(v + 9)},
                varbit.applyAsInt(v + 11),
                varbit.applyAsInt(v + 10));
    }

    boolean built() {
        return base > 0;
    }

    /** The wood it is built from, which is the only one it takes decorations of, or null. */
    Tier wood() {
        return base > 0 && base <= Tier.values().length ? Tier.values()[base - 1] : null;
    }

    int carved() {
        int carved = 0;
        for (int section : sections) {
            carved += section > CARVED_OFFSET ? 1 : 0;
        }
        return carved;
    }

    /** Spirits still to carve, as 1-based dialog positions. */
    List<Integer> spiritsToCarve() {
        List<Integer> remaining = new ArrayList<>();
        for (int spirit : spirits) {
            if (spirit > 0 && spirit <= SPIRITS.size()) {
                remaining.add(spirit);
            }
        }
        for (int section : sections) {
            remaining.remove(Integer.valueOf(section - CARVED_OFFSET));
        }
        return remaining;
    }

    boolean pending() {
        return !built() || carved() < 3 || decorations < 4 && !passed;
    }

    @Override
    public String toString() {
        return "base=" + base + " sections=" + Arrays.toString(sections) + " dec=" + decorations + " spirits="
                + Arrays.toString(spirits) + " offerings=" + offerings + " durability=" + durability;
    }
}
