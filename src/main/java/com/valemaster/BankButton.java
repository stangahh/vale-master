package com.valemaster;

import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.api.widgets.JavaScriptCallback;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetPositionMode;
import net.runelite.api.widgets.WidgetType;

/** A button in the bank's title bar that switches the loadout filter. It only changes what is shown. */
@Singleton
class BankButton {
    private static final int SIZE = 25;
    private static final int ICON = 19;
    private static final int RIGHT = 60;
    private static final int TOP = 5;

    @Inject
    private Client client;

    private Widget tile;
    private Widget icon;

    /** Call on the client thread, after the bank has opened. */
    void add(Runnable onClick) {
        remove();
        Widget bank = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
        if (bank == null || bank.isHidden()) {
            return;
        }
        tile = graphic(bank, SIZE, 0, onClick);
        icon = graphic(bank, ICON, (SIZE - ICON) / 2, onClick);
        // The Fletching skill icon.
        icon.setSpriteId(SpriteID.Staticons._11);
    }

    /** A clickable square, inset from the button's corner. */
    private static Widget graphic(Widget parent, int size, int inset, Runnable onClick) {
        Widget widget = parent.createChild(-1, WidgetType.GRAPHIC);
        widget.setXPositionMode(WidgetPositionMode.ABSOLUTE_RIGHT);
        widget.setOriginalX(RIGHT + inset);
        widget.setOriginalY(TOP + inset);
        widget.setOriginalWidth(size);
        widget.setOriginalHeight(size);
        widget.setAction(0, "Toggle Vale filter");
        widget.setHasListener(true);
        widget.setOnOpListener((JavaScriptCallback) event -> onClick.run());
        widget.revalidate();
        return widget;
    }

    void show(boolean filtering) {
        if (tile != null) {
            tile.setSpriteId(
                    filtering
                            ? SpriteID.Miscgraphics.EQUIPMENT_SLOT_SELECTED
                            : SpriteID.Miscgraphics.EQUIPMENT_SLOT_TILE);
            // Opacity runs from 0, solid, to 255, invisible.
            icon.setOpacity(filtering ? 0 : 120);
        }
    }

    void remove() {
        if (tile != null) {
            tile.setHidden(true);
            icon.setHidden(true);
            tile = null;
            icon = null;
        }
    }
}
