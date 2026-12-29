package com.valemaster;

import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarbitID;

/**
 * The totem sites in clockwise loop order from the Auburnvale bank, which is the reverse of most of the
 * game's own numbering.
 */
enum Site {
    SEVEN(
            VarbitID.ENT_TOTEMS_SITE_7_BASE,
            ObjectID.ENT_TOTEMS_SITE_7_BASE,
            ObjectID.ENT_TOTEMS_SITE_7_OFFERINGS,
            1453,
            3341),
    SIX(
            VarbitID.ENT_TOTEMS_SITE_6_BASE,
            ObjectID.ENT_TOTEMS_SITE_6_BASE,
            ObjectID.ENT_TOTEMS_SITE_6_OFFERINGS,
            1477,
            3332),
    FIVE(
            VarbitID.ENT_TOTEMS_SITE_5_BASE,
            ObjectID.ENT_TOTEMS_SITE_5_BASE,
            ObjectID.ENT_TOTEMS_SITE_5_OFFERINGS,
            1438,
            3305),
    FOUR(
            VarbitID.ENT_TOTEMS_SITE_4_BASE,
            ObjectID.ENT_TOTEMS_SITE_4_BASE,
            ObjectID.ENT_TOTEMS_SITE_4_OFFERINGS,
            1413,
            3286),
    THREE(
            VarbitID.ENT_TOTEMS_SITE_3_BASE,
            ObjectID.ENT_TOTEMS_SITE_3_BASE,
            ObjectID.ENT_TOTEMS_SITE_3_OFFERINGS,
            1385,
            3274),
    TWO(
            VarbitID.ENT_TOTEMS_SITE_2_BASE,
            ObjectID.ENT_TOTEMS_SITE_2_BASE,
            ObjectID.ENT_TOTEMS_SITE_2_OFFERINGS,
            1346,
            3319),
    ONE(
            VarbitID.ENT_TOTEMS_SITE_1_BASE,
            ObjectID.ENT_TOTEMS_SITE_1_BASE,
            ObjectID.ENT_TOTEMS_SITE_1_OFFERINGS,
            1370,
            3375),
    EIGHT(
            VarbitID.ENT_TOTEMS_SITE_8_BASE,
            ObjectID.ENT_TOTEMS_SITE_8_BASE,
            ObjectID.ENT_TOTEMS_SITE_8_OFFERINGS,
            1398,
            3329);

    /** Varbits per site; each site's block starts at its BASE varbit. */
    static final int VARBITS = 18;

    final int varbit;
    final int totemObject;
    final int offeringsObject;
    final WorldPoint location;

    Site(int varbit, int totemObject, int offeringsObject, int x, int y) {
        this.varbit = varbit;
        this.totemObject = totemObject;
        this.offeringsObject = offeringsObject;
        this.location = new WorldPoint(x, y, 0);
    }
}
