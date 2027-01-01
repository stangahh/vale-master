package com.valemaster;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.util.Comparator;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.NPC;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.OverlayUtil;

/** Outlines the next thing to click in the world. */
class SceneOverlay extends Overlay {
    private static final List<Integer> UNUSED_TRAIL_ANIMATIONS = List.of(12344, 12345);

    @Inject
    private Client client;

    @Inject
    private ValeMasterPlugin plugin;

    @Inject
    private ValeMasterConfig config;

    @Inject
    private ItemManager itemManager;

    SceneOverlay() {
        setPosition(OverlayPosition.DYNAMIC);
        // Below the interfaces, so the bank and other windows cover these.
        setLayer(OverlayLayer.ABOVE_SCENE);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        Planner.Step step = plugin.step;
        if (!plugin.inValley || step == null) {
            return null;
        }
        if (step.action == Planner.Action.BANK || step.action == Planner.Action.WITHDRAW_LOGS && !plugin.bankOpen()) {
            bank(graphics);
        } else if (step.site != null) {
            boolean collect = step.action == Planner.Action.COLLECT;
            GameObject object = (collect ? plugin.offeringObjects : plugin.totemObjects).get(step.site);
            if (object != null) {
                String label = step.action.name().charAt(0)
                        + step.action.name().substring(1).toLowerCase();
                outline(graphics, object.getConvexHull(), label, object);
                icon(graphics, object, iconFor(step));
            }
        }
        Player player = client.getLocalPlayer();
        if (plugin.cue == Planner.Cue.FLETCH_NOW && player != null) {
            String prompt = plugin.step.stringing > 0 ? "String now" : "Fletch now";
            net.runelite.api.Point above =
                    player.getCanvasTextLocation(graphics, prompt, player.getLogicalHeight() + 40);
            if (above != null) {
                OverlayUtil.renderTextLocation(graphics, above, prompt, Color.GREEN);
            }
        }
        List<WorldPoint> flowers = plugin.trailRoute.shown();
        route(graphics);
        for (TileObject shortcut : plugin.shortcutObjects) {
            if (shortcut.getClickbox() != null) {
                OverlayUtil.renderPolygon(graphics, shortcut.getClickbox(), config.color());
            }
        }
        for (int i = 0; i < flowers.size(); i++) {
            for (GameObject trail : plugin.entTrails) {
                if (trail.getWorldLocation().equals(flowers.get(i)) && trail.getCanvasTilePoly() != null) {
                    // Numbered from 1 for the first of the pair, even once it has been stepped on.
                    String label = "Flower " + (3 - flowers.size() + i);
                    int extra = plugin.trailCompare.extra();
                    if (i == 0 && extra > 0) {
                        label += " (+" + extra + " tiles)";
                    }
                    OverlayUtil.renderPolygon(graphics, trail.getCanvasTilePoly(), config.color());
                    outlineText(graphics, trail, label);
                }
            }
        }
        if (config.showPileCounts()) {
            plugin.offeringObjects.forEach((site, pile) -> {
                TotemState totem = plugin.totems.get(site);
                if (totem != null && totem.offerings > 0) {
                    String count = String.format("%,d", totem.offerings);
                    net.runelite.api.Point point = pile.getCanvasTextLocation(graphics, count, 60);
                    if (point != null) {
                        OverlayUtil.renderTextLocation(graphics, point, count, Color.YELLOW);
                    }
                }
            });
        }
        return null;
    }

    /** Only the booth or banker the line leads to, or the nearest one without a line. */
    private void bank(Graphics2D graphics) {
        Player player = client.getLocalPlayer();
        if (player == null) {
            return;
        }
        List<WorldPoint> path = plugin.trailCompare.ahead(player.getWorldLocation());
        WorldPoint end = path.isEmpty() ? player.getWorldLocation() : path.get(path.size() - 1);
        GameObject booth = plugin.bankObjects.stream()
                .min(Comparator.comparingInt(object -> object.getWorldLocation().distanceTo(end)))
                .orElse(null);
        NPC banker = plugin.bankers.stream()
                .min(Comparator.comparingInt(npc -> npc.getWorldLocation().distanceTo(end)))
                .orElse(null);
        if (banker != null
                && (booth == null
                        || banker.getWorldLocation().distanceTo(end)
                                < booth.getWorldLocation().distanceTo(end))) {
            if (banker.getConvexHull() != null) {
                OverlayUtil.renderPolygon(graphics, banker.getConvexHull(), config.color());
                OverlayUtil.renderActorOverlayImage(
                        graphics, banker, itemManager.getImage(bankIcon()), config.color(), banker.getLogicalHeight());
            }
        } else if (booth != null) {
            outline(graphics, booth.getConvexHull(), "Bank", booth);
            icon(graphics, booth, bankIcon());
        }
    }

    private int bankIcon() {
        return plugin.supplies == null ? ItemID.KNIFE : plugin.supplies.tier.logId;
    }

    /** What is used on the totem or pile, or -1 where there is nothing to do but wait. */
    private int iconFor(Planner.Step step) {
        Gear.Supplies supplies = plugin.supplies;
        switch (step.action) {
            case BUILD:
            case WITHDRAW_LOGS:
                return supplies == null ? -1 : supplies.tier.logId;
            case CARVE:
            case FLETCH:
                return ItemID.KNIFE;
            case STRING:
                return ItemID.BOW_STRING;
            case DECORATE:
                return supplies == null ? -1 : supplies.decoration.id;
            case COLLECT:
                return ItemID.ENT_TOTEMS_LOOT;
            default:
                return -1;
        }
    }

    private void icon(Graphics2D graphics, GameObject object, int itemId) {
        if (itemId > 0) {
            OverlayUtil.renderImageLocation(
                    client, graphics, object.getLocalLocation(), itemManager.getImage(itemId), 200);
        }
    }

    private void outline(Graphics2D graphics, Shape shape, String label, GameObject object) {
        if (shape == null) {
            return;
        }
        OverlayUtil.renderPolygon(graphics, shape, config.color());
        outlineText(graphics, object, label);
    }

    private void outlineText(Graphics2D graphics, GameObject object, String label) {
        net.runelite.api.Point point = object.getCanvasTextLocation(graphics, label, 0);
        if (point != null) {
            OverlayUtil.renderTextLocation(graphics, point, label, config.color());
        }
    }

    /** The line to the next stop, by way of any flowers worth stepping on. */
    private void route(Graphics2D graphics) {
        Player player = client.getLocalPlayer();
        WorldView view = client.getTopLevelWorldView();
        if (player == null || view == null) {
            return;
        }
        List<WorldPoint> path = plugin.trailCompare.ahead(player.getWorldLocation());
        graphics.setColor(plugin.routeColor());
        graphics.setStroke(new BasicStroke(3));
        boolean ground = plugin.routeDrawn("drawTiles");
        net.runelite.api.Point last = null;
        for (int i = 0; i < path.size(); i++) {
            LocalPoint local = LocalPoint.fromWorld(view, path.get(i));
            net.runelite.api.Point point =
                    local == null ? null : Perspective.localToCanvas(client, local, view.getPlane());
            if (ground) {
                MapRouteOverlay.join(graphics, path, i, last, point);
            }
            String use = plugin.trailCompare.jumpFrom(path.get(i));
            if (use != null && point != null) {
                OverlayUtil.renderTextLocation(graphics, point, use, Color.WHITE);
                graphics.setColor(plugin.routeColor());
            }
            last = point;
        }
    }

    static boolean unused(GameObject trail) {
        if (!(trail.getRenderable() instanceof DynamicObject)) {
            return false;
        }
        Animation animation = ((DynamicObject) trail.getRenderable()).getAnimation();
        return animation != null && UNUSED_TRAIL_ANIMATIONS.contains(animation.getId());
    }
}
