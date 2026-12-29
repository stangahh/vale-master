package com.valemaster;

import java.awt.Dimension;
import java.awt.Graphics2D;
import javax.inject.Inject;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.TitleComponent;

/** What is waiting at each totem site, kept apart from the guide so it can be moved on its own. */
class OfferingsOverlay extends OverlayPanel {
    @Inject
    private ValeMasterPlugin plugin;

    @Inject
    private ValeMasterConfig config;

    OfferingsOverlay() {
        setPosition(OverlayPosition.TOP_LEFT);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        if (!plugin.inValley || !config.showOfferings()) {
            return null;
        }
        int total = plugin.totems.values().stream()
                .mapToInt(totem -> totem.offerings)
                .sum();
        if (total == 0) {
            return null;
        }
        panelComponent
                .getChildren()
                .add(TitleComponent.builder().text("Vale offerings").build());
        plugin.totems.forEach((site, totem) -> {
            if (totem.offerings > 0) {
                line("Totem " + (site.ordinal() + 1), totem.offerings);
            }
        });
        line("Total", total);
        return super.render(graphics);
    }

    private void line(String name, int offerings) {
        panelComponent
                .getChildren()
                .add(LineComponent.builder()
                        .left(name)
                        .right(String.format("%,d", offerings))
                        .build());
    }
}
