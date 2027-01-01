package com.valemaster;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.widgets.WidgetItem;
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
        showOnEquipment();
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
        String where = ValeMasterPlugin.where(item.getWidget());
        boolean inBank = where.equals("bank:");
        boolean worn = where.equals("worn:");
        Integer quantity = inBank ? plugin.withdraw.get(itemId) : null;
        // Only the bag's own copy is in the way; the bank side of the screen counts as the bag.
        boolean deposit = !inBank && !worn && plugin.bankOpen() && plugin.junk.contains(itemId);
        if (inBank ? quantity == null : !deposit && !plugin.useItems.contains(itemId)) {
            return;
        }
        // One mark per kind of item is enough. An unfiltered bank only lists each once, and a worn item is one.
        if (!worn && (!inBank || plugin.filtering()) && item.getWidget().getIndex() != firstSlot(itemId, inBank)) {
            return;
        }
        Rectangle bounds = item.getCanvasBounds();
        Color colour = deposit ? Color.ORANGE : config.color();
        // Filled: a left click does it. Outlined only: it takes the right-click menu.
        if (plugin.leftClickWorks(where, itemId)) {
            graphics.setColor(new Color(colour.getRed(), colour.getGreen(), colour.getBlue(), 60));
            graphics.fill(bounds);
        }
        graphics.setColor(colour);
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
