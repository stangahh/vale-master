package com.valemaster;

import java.awt.Color;
import net.runelite.client.config.Alpha;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(ValeMasterConfig.GROUP)
public interface ValeMasterConfig extends Config {
    String GROUP = "valemaster";

    enum Method {
        AUTO("Premade, then fletch"),
        PREMADE("Only premade"),
        FLETCH("Only fletch");

        private final String label;

        Method(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    enum FletchFor {
        FASTEST_XP("Fastest XP"),
        FEWEST_LOGS("Fewest logs");

        private final String label;

        FletchFor(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    enum Outfit {
        AUTO,
        RUN_ENERGY,
        CONSTRUCTION
    }

    enum Directions {
        SHORTEST_PATH("Shortest Path"),
        REIMAGINED_WORLD_MAP("Reimagined World Map"),
        OFF("Off");

        final String label;

        Directions(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    enum LogChoice {
        AUTO,
        OAK,
        WILLOW,
        MAPLE,
        YEW,
        MAGIC,
        REDWOOD
    }

    @ConfigItem(keyName = "logs", name = "Logs", description = "Auto uses the best you own and can use", position = 0)
    default LogChoice logs() {
        return LogChoice.AUTO;
    }

    @ConfigItem(
            keyName = "method",
            name = "Decorations",
            description = "Bring them ready made, or fletch them between totems",
            position = 1)
    default ValeMasterConfig.Method method() {
        return ValeMasterConfig.Method.AUTO;
    }

    @ConfigItem(
            keyName = "fletchFor",
            name = "Fletch for",
            description = "Fastest XP fletches shields, at two logs each. Fewest logs fletches longbows or hiking"
                    + " staves. Offerings are the same either way",
            position = 2)
    default ValeMasterConfig.FletchFor fletchFor() {
        return ValeMasterConfig.FletchFor.FASTEST_XP;
    }

    @ConfigItem(
            keyName = "outfit",
            name = "Outfit",
            description = "Auto favours Graceful below 65 Agility, Carpenter's from 65",
            position = 3)
    default ValeMasterConfig.Outfit outfit() {
        return ValeMasterConfig.Outfit.AUTO;
    }

    @ConfigItem(
            keyName = "filterBank",
            hidden = true,
            name = "Filter bank",
            description = "In the valley, show only your loadout when the bank opens",
            position = 4)
    default boolean filterBank() {
        return true;
    }

    @ConfigItem(
            keyName = "directions",
            name = "Directions",
            description =
                    "The plugin that draws the way to your next stop. If you only have one of them turned on, that one is used",
            position = 5)
    default Directions directions() {
        return Directions.SHORTEST_PATH;
    }

    @ConfigItem(
            keyName = "collectAt",
            name = "Collect offerings at",
            description = "Suggest picking up a pile of at least this many; 0 never",
            position = 6)
    default int collectAt() {
        return 500;
    }

    @ConfigItem(
            keyName = "trailExtra",
            name = "Ent trail detour",
            description = "Most extra tiles the ent trail flowers can add to your route. 0 turns them off",
            position = 7)
    default int trailDetour() {
        return 7;
    }

    @ConfigItem(
            keyName = "showOfferings",
            name = "Offerings panel",
            description = "List the offerings waiting at each site",
            position = 8)
    default boolean showOfferings() {
        return true;
    }

    @ConfigItem(
            keyName = "showPileCounts",
            name = "Offerings on piles",
            description = "Show the number of offerings on each pile",
            position = 9)
    default boolean showPileCounts() {
        return true;
    }

    @Alpha
    @ConfigItem(keyName = "color", name = "Highlight colour", description = "Colour of the next step", position = 10)
    default Color color() {
        return Color.CYAN;
    }

    @ConfigItem(
            keyName = "debugLogging",
            name = "Debug logging",
            description = "Writes what you and the plugin did to debug.log in .runelite/plugin-data/vale-master",
            position = 11)
    default boolean debugLogging() {
        return false;
    }
}
