package com.valemaster;

import java.awt.BasicStroke;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.worldmap.WorldMap;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/** The route on the minimap and world map. Its ground line is drawn under the interfaces by SceneOverlay. */
class MapRouteOverlay extends Overlay {
    @Inject
    private Client client;

    @Inject
    private ValeMasterPlugin plugin;

    MapRouteOverlay() {
        setPosition(OverlayPosition.DYNAMIC);
        setLayer(OverlayLayer.ABOVE_WIDGETS);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        Player player = client.getLocalPlayer();
        WorldView view = client.getTopLevelWorldView();
        if (!plugin.inValley || player == null || view == null) {
            return null;
        }
        List<WorldPoint> path = plugin.trailCompare.ahead(player.getWorldLocation());
        graphics.setColor(plugin.routeColor());
        graphics.setStroke(new BasicStroke(2));
        if (plugin.routeDrawn("drawMinimap")) {
            minimap(graphics, view, path);
        }
        Widget map = client.getWidget(InterfaceID.Worldmap.MAP_CONTAINER);
        if (map != null && !map.isHidden() && plugin.routeDrawn("drawMap")) {
            worldMap(graphics, map.getBounds(), path);
        }
        return null;
    }

    private void minimap(Graphics2D graphics, WorldView view, List<WorldPoint> path) {
        Point last = null;
        for (int i = 0; i < path.size(); i++) {
            LocalPoint local = LocalPoint.fromWorld(view, path.get(i));
            Point point = local == null ? null : Perspective.localToMinimap(client, local);
            join(graphics, path, i, last, point);
            last = point;
        }
    }

    private void worldMap(Graphics2D graphics, Rectangle bounds, List<WorldPoint> path) {
        WorldMap map = client.getWorldMap();
        float zoom = map.getWorldMapZoom();
        Point centre = map.getWorldMapPosition();
        graphics.setClip(bounds);
        Point last = null;
        for (int i = 0; i < path.size(); i++) {
            Point point = new Point((int) (bounds.getCenterX() + (path.get(i).getX() - centre.getX()) * zoom), (int)
                    (bounds.getCenterY() - (path.get(i).getY() - centre.getY()) * zoom));
            join(graphics, path, i, last, point);
            last = point;
        }
        graphics.setClip(null);
    }

    /** Draws the step to path tile {@code i}, leaving a gap where the route jumps. */
    static void join(Graphics2D graphics, List<WorldPoint> path, int i, Point from, Point to) {
        if (from != null && to != null && path.get(i).distanceTo(path.get(i - 1)) <= TrailCompare.STEP) {
            graphics.drawLine(from.getX(), from.getY(), to.getX(), to.getY());
        }
    }
}
