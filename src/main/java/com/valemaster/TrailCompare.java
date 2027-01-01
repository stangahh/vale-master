package com.valemaster;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.runelite.api.coords.WorldPoint;

/**
 * The line to the next stop by way of any flowers, and how much they add to the walk. Shortest Path draws one route
 * at a time, to the stop itself, so it is asked to work these out without drawing them: the direct one, and each leg
 * of a detour.
 */
final class TrailCompare {
    static final String ID = "valemaster:";
    /** Tiles further apart than this are a teleport or the like, not a step. */
    static final int STEP = 2;

    /** How far from the direct route the player can be before it is worked out afresh. */
    private static final int STRAYED = 5;

    /** The flowers and then the destination: a point, or a set of which any will do. */
    private List<Object> stops = List.of();

    private final Map<Integer, List<WorldPoint>> routes = new java.util.HashMap<>();
    private int generation;
    private boolean unasked;
    /** The line to draw, kept up until a whole new one is known. */
    private List<WorldPoint> line = List.of();
    /** How much of the line comes before the first flower, or all of it without one. */
    private int firstLeg;
    /** What to use at each tile a route jumps from. */
    private final Map<WorldPoint, String> jumps = new java.util.HashMap<>();

    /**
     * Call each tick. Questions go out a tick after the stops change, because Shortest Path drops them if a
     * new route is set after they are asked.
     *
     * @return the queries to send, usually none
     */
    List<Map<String, Object>> update(List<WorldPoint> flowers, Object destination, WorldPoint player) {
        List<Object> next = new ArrayList<>(flowers);
        if (destination != null) {
            next.add(destination);
        }
        boolean strayed = !routes.isEmpty() && line.stream().allMatch(point -> point.distanceTo(player) > STRAYED);
        if (next.isEmpty()) {
            line = List.of();
        }
        if (strayed || !next.equals(stops)) {
            stops = next;
            routes.clear();
            jumps.clear();
            generation++;
            unasked = !next.isEmpty();
            return List.of();
        }
        if (!unasked) {
            return List.of();
        }
        unasked = false;
        List<Map<String, Object>> queries = new ArrayList<>();
        queries.add(query(0, player, stops.get(stops.size() - 1)));
        Object from = player;
        // A lone destination is the direct route, so only a detour has legs to measure.
        for (int i = 0; stops.size() > 1 && i < stops.size(); i++) {
            queries.add(query(i + 1, from, stops.get(i)));
            from = stops.get(i);
        }
        return queries;
    }

    private Map<String, Object> query(int number, Object start, Object target) {
        return Map.of("id", ID + generation + ":" + number, "start", start, "target", target);
    }

    /** Takes a Shortest Path answer, ignoring those to other plugins or to stops since changed. Returns its teleports. */
    List<String> result(Map<String, Object> data) {
        List<String> found = new ArrayList<>();
        String id = String.valueOf(data.get("id"));
        String mine = ID + generation + ":";
        if (!id.startsWith(mine)) {
            return found;
        }
        if ("CANCELLED".equals(data.get("reason"))) {
            unasked = true;
            return found;
        }
        List<WorldPoint> path = new ArrayList<>();
        for (Object point : (List<?>) data.get("path")) {
            path.add((WorldPoint) point);
        }
        if (!path.isEmpty()) {
            routes.put(Integer.parseInt(id.substring(mine.length())), path);
        }
        for (Object transport : (List<?>) data.getOrDefault("transports", List.of())) {
            Map<?, ?> edge = (Map<?, ?>) transport;
            WorldPoint origin = (WorldPoint) edge.get("origin");
            Object name = edge.get("displayInfo") != null ? edge.get("displayInfo") : edge.get("objectInfo");
            if (name != null && origin.distanceTo((WorldPoint) edge.get("destination")) > STEP) {
                // Shortest Path ends an object's description with its ID.
                String use = name.toString().replaceAll(" \\d+$", "");
                jumps.put(origin, use);
                found.add(use + " " + tile(origin) + " to " + tile((WorldPoint) edge.get("destination")));
            }
        }
        if (routes.size() != (stops.size() > 1 ? stops.size() + 1 : 1)) {
            return found;
        }
        List<WorldPoint> whole = new ArrayList<>();
        for (int i = 1; i <= stops.size() && stops.size() > 1; i++) {
            whole.addAll(routes.get(i));
        }
        line = stops.size() > 1 ? whole : direct();
        firstLeg = stops.size() > 1 ? routes.get(1).size() : line.size();
        return found;
    }

    static String tile(WorldPoint point) {
        return point.getX() + "," + point.getY() + "," + point.getPlane();
    }

    /**
     * The line from where the player is now. Only the first leg is trimmed, so that a route doubling back cannot
     * hide a flower not yet reached.
     */
    List<WorldPoint> ahead(WorldPoint player) {
        int from = 0;
        for (int i = 1; i < Math.min(firstLeg, line.size()); i++) {
            if (line.get(i).distanceTo(player) < line.get(from).distanceTo(player)) {
                from = i;
            }
        }
        return line.subList(from, line.size());
    }

    /** What to use at a tile of the line, or null if it is just walked from. */
    String jumpFrom(WorldPoint tile) {
        return jumps.get(tile);
    }

    /** Whether the line still ahead teleports by way of something whose description has this word, in lower case. */
    boolean uses(String word, WorldPoint player) {
        return jump(word, player) != null;
    }

    /** The description of that teleport, or null if the line ahead has none. */
    String jump(String word, WorldPoint player) {
        return jumps.entrySet().stream()
                .filter(jump -> ahead(player).contains(jump.getKey())
                        && jump.getValue().toLowerCase().contains(word))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    private List<WorldPoint> direct() {
        return routes.getOrDefault(0, List.of());
    }

    /** Extra tiles the flowers add, or 0 until every route is known. */
    int extra() {
        if (stops.isEmpty() || routes.size() != stops.size() + 1) {
            return 0;
        }
        int detour = 0;
        for (int i = 1; i <= stops.size(); i++) {
            detour += routes.get(i).size() - 1;
        }
        return Math.max(0, detour - (direct().size() - 1));
    }
}
