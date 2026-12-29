package com.valemaster;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.WidgetItem;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.ui.overlay.WidgetItemOverlay;
import net.runelite.client.ui.overlay.components.TextComponent;

/** Marks what to withdraw in the bank, and what the current step uses in the inventory. */
class ItemHighlightOverlay extends WidgetItemOverlay {
    @Inject
    private Client client;

    @Inject
    private ValeMasterPlugin plugin;

    @Inject
    private ValeMasterConfig config;

    ItemHighlightOverlay() {
        showOnInventory();
        showOnBank();
    }

    /** The first position of an item in the bank layout or the inventory. */
    private int firstSlot(int itemId, boolean inBank) {
        if (inBank) {
            for (int i = 0; i < plugin.layout.length; i++) {
                if (plugin.layout[i] == itemId) {
                    return i;
                }
            }
            return -1;
        }
        ItemContainer inventory = client.getItemContainer(InventoryID.INV);
        if (inventory != null) {
            Item[] items = inventory.getItems();
            for (int i = 0; i < items.length; i++) {
                if (items[i].getId() == itemId) {
                    return i;
                }
            }
        }
        return -1;
    }

    @Override
    public void renderItemOverlay(Graphics2D graphics, int itemId, WidgetItem item) {
        if (!plugin.inValley) {
            return;
        }
        boolean inBank = WidgetUtil.componentToInterface(item.getWidget().getId()) == InterfaceID.BANKMAIN;
        Integer quantity = inBank ? plugin.withdraw.get(itemId) : null;
        if (inBank ? quantity == null : !plugin.useItems.contains(itemId)) {
            return;
        }
        // One mark per kind of item is enough. An unfiltered bank only lists each once.
        if ((!inBank || plugin.filtering()) && item.getWidget().getIndex() != firstSlot(itemId, inBank)) {
            return;
        }
        Rectangle bounds = item.getCanvasBounds();
        graphics.setColor(config.color());
        graphics.draw(bounds);
        if (inBank) {
            TextComponent text = new TextComponent();
            text.setText("+" + quantity);
            text.setColor(Color.GREEN);
            text.setPosition(new java.awt.Point(bounds.x, bounds.y + bounds.height));
            text.render(graphics);
        }
    }
}
