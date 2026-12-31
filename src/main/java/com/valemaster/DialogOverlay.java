package com.valemaster;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.util.Arrays;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.Text;

/** Marks the right choices in the carving and fletching dialogs and on the flight map. */
class DialogOverlay extends Overlay {
    private static final int DIALOG_OPTIONS = 10;
    private static final Color DIM = new Color(0, 0, 0, 160);
    private static final int[] FLIGHT_MAPS = {InterfaceID.QuetzalMenu.ICONS, InterfaceID.QuetzalwhistleMenu.ICONS};

    @Inject
    private Client client;

    @Inject
    private ValeMasterPlugin plugin;

    @Inject
    private ValeMasterConfig config;

    DialogOverlay() {
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_WIDGETS);
    }

    private List<Integer> spiritsHere() {
        WorldPoint player = client.getLocalPlayer().getWorldLocation();
        for (Site site : Site.values()) {
            if (site.location.distanceTo(player) <= Planner.AT_SITE) {
                return plugin.totems.get(site).spiritsToCarve();
            }
        }
        return List.of();
    }

    /** Marks where to fly on the map the whistle opens, when the drawn route flies there. */
    void flight(Graphics2D graphics, boolean flies) {
        if (!flies) {
            return;
        }
        for (int map : FLIGHT_MAPS) {
            outlineAuburnvale(graphics, client.getWidget(map));
        }
    }

    private void outlineAuburnvale(Graphics2D graphics, Widget widget) {
        if (widget == null || widget.isHidden()) {
            return;
        }
        String[] actions = widget.getActions();
        if (actions != null && Arrays.asList(actions).contains("Auburnvale")) {
            graphics.setColor(config.color());
            graphics.setStroke(new BasicStroke(2));
            graphics.draw(widget.getBounds());
            return;
        }
        for (Widget[] children :
                new Widget[][] {widget.getDynamicChildren(), widget.getStaticChildren(), widget.getNestedChildren()}) {
            if (children != null) {
                for (Widget child : children) {
                    outlineAuburnvale(graphics, child);
                }
            }
        }
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        Planner.Step step = plugin.step;
        if (!plugin.inValley || step == null) {
            return null;
        }
        flight(
                graphics,
                plugin.trailCompare.uses("whistle", client.getLocalPlayer().getWorldLocation()));
        Widget title = client.getWidget(InterfaceID.Skillmulti.TITLE);
        if (title == null || title.isHidden()) {
            return null;
        }
        boolean carving = title.getText().toLowerCase().contains("animal");
        // Carving needs no supplies, so go by the totem in front of the player, not the current step.
        List<Integer> spirits = carving ? spiritsHere() : List.of();
        // Slots past the last spirit are not options, and cover more than the dialog.
        int options = carving ? TotemState.SPIRITS.size() : DIALOG_OPTIONS;
        for (int i = 0; i < options; i++) {
            Widget option = client.getWidget(InterfaceID.Skillmulti.A + i);
            if (option == null || option.isHidden()) {
                continue;
            }
            boolean wanted = carving
                    ? spirits.contains(i + 1)
                    : step.making() > 0
                            && Text.removeTags(option.getName()).equalsIgnoreCase(plugin.supplies.decoration.name);
            if (wanted) {
                graphics.setColor(config.color());
                graphics.setStroke(new BasicStroke(2));
                graphics.draw(option.getBounds());
            } else if (!spirits.isEmpty()) {
                graphics.setColor(DIM);
                graphics.fill(option.getBounds());
            }
        }
        return null;
    }
}
