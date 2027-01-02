package com.valemaster;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Shape;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.TextComponent;

/**
 * Outlines the bank's Empty containers button when it is the next click, and says which wood the filtered bank
 * shows and why, in the space the layout leaves under the gear.
 */
class BankOverlay extends Overlay {
    /**
     * Under the five rows of gear and left of the inventory, in the bank's grid of 48 by 36. The grid starts
     * 51 in, as tag tabs cover the left edge.
     */
    static final Rectangle SPACE = new Rectangle(51, 5 * 36 + 4, 4 * 48 - 8, 2 * 36);

    @Inject
    private Client client;

    @Inject
    private ValeMasterPlugin plugin;

    @Inject
    private ValeMasterConfig config;

    BankOverlay() {
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.MANUAL);
        drawAfterInterface(InterfaceID.BANKMAIN);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        Widget button = client.getWidget(InterfaceID.Bankmain.DEPOSITCONTAINERS);
        if (plugin.inValley
                && plugin.step != null
                && plugin.emptyWithButton()
                && button != null
                && !button.isHidden()) {
            Color colour = config.color();
            graphics.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), 60));
            graphics.fill(button.getBounds());
            graphics.setColor(colour);
            graphics.draw(button.getBounds());
        }
        Widget items = client.getWidget(InterfaceID.Bankmain.ITEMS);
        Gear.Supplies supplies = plugin.supplies;
        if (!plugin.inValley
                || supplies == null
                || plugin.reason == null
                || items == null
                || items.isHidden()
                || !plugin.filtering()) {
            return null;
        }
        Rectangle bank = items.getBounds();
        Shape clip = graphics.getClip();
        graphics.clip(bank);
        int x = bank.x + SPACE.x;
        int y = bank.y + SPACE.y - items.getScrollY();

        graphics.setFont(FontManager.getRunescapeFont());
        y += graphics.getFontMetrics().getAscent();
        text(graphics, "Using " + supplies.tier.title.toLowerCase() + " logs", x, y, Color.WHITE);
        graphics.setFont(FontManager.getRunescapeSmallFont());
        FontMetrics small = graphics.getFontMetrics();
        for (String line : wrap(plugin.reason, small, SPACE.width)) {
            y += small.getHeight();
            text(graphics, line, x, y, Color.LIGHT_GRAY);
        }
        graphics.setClip(clip);
        return null;
    }

    private static void text(Graphics2D graphics, String text, int x, int y, Color color) {
        TextComponent component = new TextComponent();
        component.setText(text);
        component.setColor(color);
        component.setPosition(new Point(x, y));
        component.render(graphics);
    }

    static List<String> wrap(String text, FontMetrics font, int width) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && font.stringWidth(longer) > width) {
                lines.add(line);
                longer = word;
            }
            line = longer;
        }
        lines.add(line);
        return lines;
    }
}
