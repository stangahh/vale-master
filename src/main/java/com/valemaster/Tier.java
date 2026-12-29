package com.valemaster;

import java.util.List;
import net.runelite.api.gameval.ItemID;

/** Log tiers, best last. Levels and decorations are from the wiki's Vale Totems strategy page. */
enum Tier {
    OAK(
            20,
            ItemID.OAK_LOGS,
            "Oak",
            25,
            24,
            27,
            ItemID.UNSTRUNG_OAK_SHORTBOW,
            ItemID.OAK_SHORTBOW,
            ItemID.UNSTRUNG_OAK_LONGBOW,
            ItemID.OAK_LONGBOW,
            ItemID.XBOWS_CROSSBOW_STOCK_OAK,
            ItemID.OAK_SHIELD),
    WILLOW(
            35,
            ItemID.WILLOW_LOGS,
            "Willow",
            40,
            39,
            42,
            ItemID.UNSTRUNG_WILLOW_SHORTBOW,
            ItemID.WILLOW_SHORTBOW,
            ItemID.UNSTRUNG_WILLOW_LONGBOW,
            ItemID.WILLOW_LONGBOW,
            ItemID.XBOWS_CROSSBOW_STOCK_WILLOW,
            ItemID.WILLOW_SHIELD),
    MAPLE(
            50,
            ItemID.MAPLE_LOGS,
            "Maple",
            55,
            54,
            57,
            ItemID.UNSTRUNG_MAPLE_SHORTBOW,
            ItemID.MAPLE_SHORTBOW,
            ItemID.UNSTRUNG_MAPLE_LONGBOW,
            ItemID.MAPLE_LONGBOW,
            ItemID.XBOWS_CROSSBOW_STOCK_MAPLE,
            ItemID.MAPLE_SHIELD),
    YEW(
            65,
            ItemID.YEW_LOGS,
            "Yew",
            70,
            69,
            72,
            ItemID.UNSTRUNG_YEW_SHORTBOW,
            ItemID.YEW_SHORTBOW,
            ItemID.UNSTRUNG_YEW_LONGBOW,
            ItemID.YEW_LONGBOW,
            ItemID.XBOWS_CROSSBOW_STOCK_YEW,
            ItemID.YEW_SHIELD),
    MAGIC(
            80,
            ItemID.MAGIC_LOGS,
            "Magic",
            85,
            78,
            87,
            ItemID.UNSTRUNG_MAGIC_SHORTBOW,
            ItemID.MAGIC_SHORTBOW,
            ItemID.UNSTRUNG_MAGIC_LONGBOW,
            ItemID.MAGIC_LONGBOW,
            ItemID.XBOWS_CROSSBOW_STOCK_MAGIC,
            ItemID.MAGIC_SHIELD),
    REDWOOD(90, ItemID.REDWOOD_LOGS, "Redwood");

    final int level;
    final int logId;
    final String title;
    final List<Decoration> decorations;

    Tier(
            int level,
            int logId,
            String title,
            int longLevel,
            int stockLevel,
            int shieldLevel,
            int shortU,
            int shortStrung,
            int longU,
            int longStrung,
            int stock,
            int shield) {
        this.level = level;
        this.logId = logId;
        this.title = title;
        this.decorations = List.of(
                new Decoration(shortU, level, title + " shortbow (u)"),
                new Decoration(shortStrung, level, title + " shortbow"),
                new Decoration(longU, longLevel, title + " longbow (u)"),
                new Decoration(longStrung, longLevel, title + " longbow"),
                new Decoration(stock, stockLevel, title + " stock"),
                new Decoration(shield, shieldLevel, title + " shield", 2));
    }

    Tier(int level, int logId, String title) {
        this.level = level;
        this.logId = logId;
        this.title = title;
        this.decorations = List.of(
                new Decoration(ItemID.REDWOOD_HIKING_STAFF, 90, "Redwood hiking staff"),
                new Decoration(ItemID.REDWOOD_SHIELD, 92, "Redwood shield", 2));
    }

    /** The bows of this wood that still take a string; none for redwood. */
    List<Decoration> unstrung() {
        return this == REDWOOD ? List.of() : List.of(decorations.get(0), decorations.get(2));
    }

    List<Decoration> strung() {
        return this == REDWOOD ? List.of() : List.of(decorations.get(1), decorations.get(3));
    }

    /**
     * What to fletch between totems. Shields give the most XP an hour; the longbow, or the hiking staff, the most
     * XP a log.
     */
    Decoration toFletch(int fletching, ValeMasterConfig.FletchFor fletchFor) {
        Decoration shield = decorations.get(decorations.size() - 1);
        if (fletchFor == ValeMasterConfig.FletchFor.FASTEST_XP && fletching >= shield.level) {
            return shield;
        }
        if (this == REDWOOD) {
            return decorations.get(0);
        }
        Decoration longbow = decorations.get(2);
        return fletching >= longbow.level ? longbow : decorations.get(0);
    }

    static final class Decoration {
        final int id;
        final int level;
        final String name;
        /** Logs it takes to fletch. */
        final int logs;

        Decoration(int id, int level, String name) {
            this(id, level, name, 1);
        }

        Decoration(int id, int level, String name, int logs) {
            this.id = id;
            this.level = level;
            this.name = name;
            this.logs = logs;
        }
    }
}
