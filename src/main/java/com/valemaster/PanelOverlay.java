package com.valemaster;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Map;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.ComponentConstants;
import net.runelite.client.ui.overlay.components.LineComponent;

/** The guide panel: what to do, how, and a warning if something is in the way. */
class PanelOverlay extends OverlayPanel {
    /** Any way the panel says that a single decoration is left to fletch. */
    private static final String LAST_FLETCH = "Make 1 .*|1 more .* to fletch|1 left to fletch";

    private String shown;

    @Inject
    private ValeMasterPlugin plugin;

    PanelOverlay() {
        setPosition(OverlayPosition.TOP_LEFT);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        Planner.Step step = plugin.step;
        if (!plugin.inValley || step == null) {
            return null;
        }
        String headline = headline(step);
        line(headline, Color.WHITE, Color.WHITE);
        String detail = detail(step);
        // Widened as far as it takes to keep what to make on one line.
        int width = detail != null && detail.startsWith("Make ")
                ? Math.max(
                        ComponentConstants.STANDARD_WIDTH,
                        graphics.getFontMetrics().stringWidth(detail) + 12)
                : ComponentConstants.STANDARD_WIDTH;
        panelComponent.setPreferredSize(new Dimension(width, 0));
        Color grey = Color.LIGHT_GRAY;
        // Green once the totem can be built and finished with what is in the bag.
        boolean ready = plugin.cue == Planner.Cue.NONE && step.action == Planner.Action.BUILD && step.toFletch == 0;
        Color first = plugin.cue == Planner.Cue.FLETCH_NOW || ready ? Color.GREEN : grey;
        line(detail, first, grey);
        if (plugin.cue == Planner.Cue.NONE && plugin.trailRoute.shown().isEmpty()) {
            String then = then(step, plugin.totems);
            if (then != null) {
                panelComponent
                        .getChildren()
                        .add(LineComponent.builder()
                                .left(then)
                                .leftColor(Color.GRAY)
                                .leftFont(FontManager.getRunescapeSmallFont())
                                .build());
            }
        }
        String warning = warning(step);
        line(warning, Color.ORANGE, Color.ORANGE);
        if (plugin.tracker.enabled()) {
            log(headline + " | " + detail + " | " + warning);
        }
        return super.render(graphics);
    }

    /** Records what was on screen each time it changes, the countdown aside. */
    private void log(String text) {
        String now = text.replaceAll("Falls in \\d+s", "Falls soon");
        if (!now.equals(shown)) {
            shown = now;
            plugin.tracker.log("panel " + now);
        }
    }

    /** A second sentence gets its own line, in small text. */
    private void line(String text, Color color, Color rest) {
        if (text != null) {
            for (String sentence : text.split("\\. ")) {
                boolean first = text.startsWith(sentence);
                panelComponent
                        .getChildren()
                        .add(LineComponent.builder()
                                .left(sentence)
                                .leftColor(sentence.matches(LAST_FLETCH) ? Color.ORANGE : first ? color : rest)
                                .leftFont(first ? null : FontManager.getRunescapeSmallFont())
                                .build());
            }
        }
    }

    /** The one thing to do, in as few words as will say it. */
    String headline(Planner.Step step) {
        String totem = step.site == null ? "" : " totem " + (step.site.ordinal() + 1);
        int flowers = plugin.trailRoute.shown().size();
        // With the map's route going past them, flowers are only outlined.
        if (flowers > 0 && !plugin.mapRoutes && plugin.toDrop == null) {
            return "Step on flower " + (3 - flowers);
        }
        if (plugin.cue != Planner.Cue.NONE) {
            // Reimagined World Map may teleport, which it does not tell us.
            return (plugin.mapRoutes || travel() != null ? "Go to" : "Run to") + totem;
        }
        switch (step.action) {
            case BANK:
                if (plugin.bankOpen()) {
                    return plugin.otherLogs ? "Bank your other logs" : "Withdraw your loadout";
                }
                return "Go to the bank";
            case WITHDRAW_LOGS:
                return plugin.bankOpen() ? "Take out all logs" : "Open the bank";
            case FILL_BASKET:
                return plugin.bankOpen() ? "Close the bank" : "Fill your basket";
            case EMPTY_BASKET:
                if (plugin.closeToEmpty()) {
                    return "Close the bank";
                }
                if (plugin.staleBasket) {
                    return "Empty your " + plugin.basketName();
                }
                return plugin.toDrop == null ? "Empty your basket" : "Drop 1 " + plugin.toDrop.name;
            case BUILD:
                return "Build" + totem;
            case CARVE:
                return "Carve" + totem;
            case FLETCH:
                return "Use knife on logs";
            case STRING:
                return "Use spool on a bow";
            case DECORATE:
                return "Decorate" + totem;
            case COLLECT:
                return "Collect offerings";
            default:
                return "Wait at" + totem;
        }
    }

    /** How to do it. */
    String detail(Planner.Step step) {
        Gear.Supplies supplies = plugin.supplies;
        // Basket logs count everywhere, so that the run, the wait and the totem agree.
        int total = step.making() + step.stored;
        String make = supplies == null ? "" : "Make " + total + " " + plural(supplies.decoration.name, total);
        switch (plugin.cue) {
            case RUN:
                // Clicking the totem would walk there, past any teleport.
                if (travel() != null) {
                    return travel();
                }
                if (plugin.mapRoutes) {
                    return step.stringing > 0 ? "String on the way" : "Fletch on the way";
                }
                return step.stringing > 0 ? "Click there, then string" : "Click there, then fletch";
            case FLETCH_NOW:
                return step.stringing > 0
                        ? "String now. " + step.stringing + " " + plural("bow", step.stringing)
                        : "Fletch now. Make " + total + " "
                                + (supplies == null ? "" : plural(supplies.decoration.name, total));
            case KEEP_RUNNING:
                return step.stringing > 0
                        ? "Keep going. " + step.stringing + " left to string"
                        : "Keep going. " + total + " left to fletch";
            default:
                break;
        }
        String totem = step.site == null ? "" : " totem " + (step.site.ordinal() + 1);
        String fletchable = "";
        if (total > 0 && supplies != null) {
            // Without the wood, which the totem and the logs already show.
            String item = supplies.decoration.name.substring(supplies.tier.title.length() + 1);
            fletchable = ". " + total + " more " + plural(item, total) + " to fletch";
        }
        switch (step.action) {
            case BANK:
                if (plugin.bankOpen()) {
                    return plugin.otherLogs ? "Then take what is outlined" : "Take what is outlined";
                }
                if (travel() != null) {
                    return travel();
                }
                if (supplies == null) {
                    return null;
                }
                String premade = supplies.premade() ? " and premade items" : "";
                return "Get " + supplies.tier.title.toLowerCase() + " logs" + premade;
            case WITHDRAW_LOGS:
                return "Basket has " + plugin.basket.total() + " of " + plugin.basketGoal;
            case FILL_BASKET:
                if (plugin.bankOpen()) {
                    return "Then Fill your basket";
                }
                boolean oneClick = plugin.useItems.stream()
                        .anyMatch(id -> Basket.isBasket(id) && plugin.leftClickWorks("bag:", id));
                return oneClick ? "Click your basket" : "Right-click it, pick Fill";
            case EMPTY_BASKET:
                if (plugin.closeToEmpty()) {
                    return "Then Empty your basket";
                }
                if (plugin.toDrop != null) {
                    return "Your bag is too full to empty the basket";
                }
                if (plugin.emptyWithButton()) {
                    return "Click Empty containers";
                }
                if (plugin.staleBasket) {
                    return "Right-click it, pick "
                            + (plugin.basketName().startsWith("forestry") ? "Empty or Fill" : "Empty");
                }
                return "You need the logs in your bag";
            case BUILD:
                return "Click the totem" + fletchable;
            case DECORATE:
                int left = 4 - plugin.totems.get(step.site).decorations;
                return left + " " + plural("decoration", left) + " left" + fletchable;
            case CARVE:
                return "Pick "
                        + plugin.totems.get(step.site).spiritsToCarve().stream()
                                .map(spirit -> TotemState.SPIRITS.get(spirit - 1))
                                .collect(Collectors.joining(", "))
                        + fletchable;
            case FLETCH:
                // A totem waiting on decorations gets only those; spares are for the run or a wait.
                return step.toFletch > 0 && plugin.totems.get(step.site).pending()
                        ? "Make " + step.toFletch + " " + plural(supplies.decoration.name, step.toFletch)
                        : make;
            case STRING:
                return "String " + step.stringing + " " + plural("bow", step.stringing);
            case COLLECT:
                return "Click the pile at" + totem;
            default:
                int seconds = plugin.secondsLeft(step.site);
                String falls = seconds < 0 ? "It will fall soon" : "Falls in " + seconds + "s";
                return step.topUp ? falls + ". Or go bank" : falls;
        }
    }

    /** The step after this one, so it can be got ready for. Null when it depends on what happens now. */
    static String then(Planner.Step step, Map<Site, TotemState> totems) {
        switch (step.action) {
            case BUILD:
                return "Then carve it";
            case CARVE:
                return step.toFletch > 0 ? "Then fletch and decorate" : "Then decorate it";
            case FLETCH:
            case STRING:
                return totems.get(step.site).pending() ? "Then decorate it" : null;
            case DECORATE:
                for (int i = 1; i < Site.values().length; i++) {
                    Site next = Site.values()[(step.site.ordinal() + i) % Site.values().length];
                    if (totems.get(next).pending()) {
                        return "Then totem " + (next.ordinal() + 1);
                    }
                }
                return null;
            case BANK:
                return step.site == null ? null : "Then totem " + (step.site.ordinal() + 1);
            default:
                return null;
        }
    }

    /** How the drawn route teleports from here, or null if it is walked. */
    private String travel() {
        WorldPoint here = plugin.here();
        if (plugin.trailCompare.uses("whistle", here)) {
            return "Whistle to Auburnvale";
        }
        return plugin.trailCompare.uses("pendant of ates", here) ? "Use your Pendant of Ates" : null;
    }

    static String plural(String name, int count) {
        if (count == 1) {
            return name;
        }
        if (name.endsWith(" (u)")) {
            return name.substring(0, name.length() - 4) + "s (u)";
        }
        return name.endsWith("staff") ? name.substring(0, name.length() - 2) + "ves" : name + "s";
    }

    String warning(Planner.Step step) {
        boolean filling = step.action == Planner.Action.WITHDRAW_LOGS || step.action == Planner.Action.FILL_BASKET;
        boolean banking = step.action == Planner.Action.BANK;
        if (banking && !plugin.bankSeen) {
            // Nothing is known of the bank yet, and on the way there the trip says enough.
            return travel() == null ? "Open the bank" : null;
        }
        if (banking && plugin.supplies == null) {
            return plugin.shortfall;
        }
        if (banking && plugin.cramped) {
            return "Bank other items to make room";
        }
        if ((filling || banking && plugin.carriesBasket) && !plugin.basket.known()) {
            return "Empty your basket once so it can be counted";
        }
        // A wielded fletching knife does not count: starting on logs takes a knife in the bag.
        if (step.making() > 0 && !plugin.knifeInBag()) {
            return "You need a knife in your bag to fletch";
        }
        if (plugin.emptySpool && (banking || plugin.bankOpen() || plugin.stringsInBag())) {
            return "Fill your bow string spool";
        }
        // The game takes no new totem at a site with this many offerings waiting.
        if (!banking && step.site != null && plugin.totems.get(step.site).offerings >= 15_000) {
            return plugin.roomForOfferings()
                    ? "Offerings pile is full. Collect it to build here"
                    : "Offerings pile is full. Free a slot, then collect it";
        }
        if (plugin.shortestPathMissing) {
            return "Turn on Shortest Path or Reimagined World Map";
        }
        if (plugin.mapSetting != null) {
            return plugin.mapSetting;
        }
        return plugin.bankOpen() && !plugin.bankTagsEnabled()
                ? "Turn on Bank Tags and reopen the bank for the loadout view"
                : null;
    }
}
