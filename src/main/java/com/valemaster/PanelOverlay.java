package com.valemaster;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.ComponentConstants;
import net.runelite.client.ui.overlay.components.LineComponent;

/** The guide panel: what to do, how, and a warning if something is in the way. */
class PanelOverlay extends OverlayPanel {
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
        line(headline(step), Color.WHITE);
        String detail = detail(step);
        // Widened as far as it takes to keep what to make on one line.
        int width = detail != null && detail.startsWith("Make ")
                ? Math.max(
                        ComponentConstants.STANDARD_WIDTH,
                        graphics.getFontMetrics().stringWidth(detail) + 12)
                : ComponentConstants.STANDARD_WIDTH;
        panelComponent.setPreferredSize(new Dimension(width, 0));
        line(detail, plugin.cue == Planner.Cue.FLETCH_NOW ? Color.GREEN : Color.LIGHT_GRAY);
        line(warning(step), Color.ORANGE);
        return super.render(graphics);
    }

    /** A second sentence gets its own line, in small text. */
    private void line(String text, Color color) {
        if (text != null) {
            for (String sentence : text.split("\\. ")) {
                boolean first = text.startsWith(sentence);
                panelComponent
                        .getChildren()
                        .add(LineComponent.builder()
                                .left(sentence)
                                .leftColor(color)
                                .leftFont(first ? null : FontManager.getRunescapeSmallFont())
                                .build());
            }
        }
    }

    /** The one thing to do, in as few words as will say it. */
    String headline(Planner.Step step) {
        String totem = step.site == null ? "" : " totem " + (step.site.ordinal() + 1);
        int flowers = plugin.trailRoute.remaining().size();
        if (flowers > 0) {
            return "Step on flower " + (3 - flowers);
        }
        if (plugin.cue != Planner.Cue.NONE) {
            return "Run to" + totem;
        }
        switch (step.action) {
            case BANK:
                return plugin.bankOpen() ? "Withdraw your loadout" : "Go to the bank";
            case WITHDRAW_LOGS:
                return plugin.bankOpen() ? "Take out all logs" : "Open the bank";
            case FILL_BASKET:
                return plugin.bankOpen() ? "Close the bank" : "Fill your basket";
            case EMPTY_BASKET:
                return "Empty your basket";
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
        String make =
                supplies == null ? "" : "Make " + step.making() + " " + plural(supplies.decoration.name, step.making());
        switch (plugin.cue) {
            case RUN:
                return step.stringing > 0 ? "Click there, then string" : "Click there, then fletch";
            case FLETCH_NOW:
                return step.stringing > 0 ? "String now. " + step.stringing + " bows" : "Fletch now. " + make;
            case KEEP_RUNNING:
                return step.stringing > 0
                        ? "Keep going. " + step.stringing + " left to string"
                        : "Keep going. " + step.making() + " left to fletch";
            default:
                break;
        }
        String totem = step.site == null ? "" : " totem " + (step.site.ordinal() + 1);
        String fletchable = "";
        // Logs in the basket count, so that emptying it early does not move the number.
        int toMake = step.making() + step.stored;
        if (toMake > 0 && supplies != null) {
            // Without the wood, which the totem and the logs already show.
            String item = supplies.decoration.name.substring(supplies.tier.title.length() + 1);
            fletchable = ". " + toMake + " more " + plural(item, toMake) + " to fletch";
        }
        switch (step.action) {
            case BANK:
                if (plugin.bankOpen()) {
                    return "Take what is outlined";
                }
                if (supplies == null) {
                    return null;
                }
                String premade = supplies.premade() ? " and premade items" : "";
                return "Get " + supplies.tier.title.toLowerCase() + " logs" + premade;
            case WITHDRAW_LOGS:
                return "Basket has " + plugin.basket.total() + " of " + plugin.basketGoal;
            case FILL_BASKET:
                return plugin.bankOpen() ? "Then Fill your basket" : "Right-click it, pick Fill";
            case EMPTY_BASKET:
                return plugin.staleBasket ? "It holds another wood" : "You need the logs in your bag";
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
                return make;
            case STRING:
                return "String " + step.stringing + " bows";
            case COLLECT:
                return "Click the pile at" + totem;
            default:
                int seconds = plugin.secondsLeft(step.site);
                String falls = seconds < 0 ? "It will fall soon" : "Falls in " + seconds + "s";
                return step.topUp ? falls + ". Or go bank" : falls;
        }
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
            return "Open the bank once";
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
        if (plugin.shortestPathMissing) {
            return "Turn on the Shortest Path plugin";
        }
        return plugin.bankOpen() && !plugin.bankTagsEnabled()
                ? "Turn on Bank Tags and reopen the bank for the loadout view"
                : null;
    }
}
