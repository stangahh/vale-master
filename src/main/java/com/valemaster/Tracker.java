package com.valemaster;

import java.io.IOException;
import java.io.Writer;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ScheduledExecutorService;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.util.Filepath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A local record of what the player did and what the plugin made of it. With the Debug logging setting
 * on, lines go to debug.log in the plugin's folder; they are also in the client log at debug level.
 * Clicks on other players are skipped, and interface text is left out unless it names an item.
 */
@Singleton
class Tracker {
    private static final Logger log = LoggerFactory.getLogger(Tracker.class);

    @Inject
    private Client client;

    @Inject
    private ValeMasterConfig config;

    @Inject
    private ScheduledExecutorService executor;

    private static final long MAX_BYTES = 5 * 1024 * 1024;
    private static final int FLUSH_TICKS = 10;

    private final List<String> buffer = new ArrayList<>();
    private Callable<Filepath> directory;

    private Map<Integer, Integer> inventory = new HashMap<>();
    private WorldPoint position;
    private String step;
    private Set<WorldPoint> trails = Set.of();
    private int animation = -1;

    boolean enabled() {
        return config.debugLogging() || log.isDebugEnabled();
    }

    void start(Callable<Filepath> directory) {
        this.directory = directory;
    }

    synchronized void log(String message) {
        log.debug("VALE t={} {}", client.getTickCount(), message);
        if (config.debugLogging()) {
            buffer.add(LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS) + " VALE t=" + client.getTickCount() + " "
                    + message);
        }
    }

    /** Writes what has built up, off the client thread. */
    synchronized void flush() {
        if (buffer.isEmpty()) {
            return;
        }
        List<String> lines = List.copyOf(buffer);
        buffer.clear();
        Callable<Filepath> folder = directory;
        executor.execute(() -> {
            try {
                append(folder.call(), lines, MAX_BYTES);
            } catch (Exception e) {
                log.warn("Could not write the Vale Master debug log", e);
            }
        });
    }

    /** Adds to debug.log, first moving a full one aside so that only one older file is kept. */
    static void append(Filepath folder, List<String> lines, long maxBytes) throws IOException {
        folder.createDirectories();
        Filepath file = folder.joinSegment("debug.log");
        if (file.exists() && file.size() >= maxBytes) {
            file.moveTo(folder.joinSegment("debug.old.log"), StandardCopyOption.REPLACE_EXISTING);
        }
        try (Writer writer = file.openBufferedWriter(StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            for (String line : lines) {
                writer.write(line + "\n");
            }
        }
    }

    void tick(boolean inValley, Map<Integer, Integer> carried) {
        if (client.getTickCount() % FLUSH_TICKS == 0) {
            flush();
        }
        Player player = client.getLocalPlayer();
        if (!inValley || player == null) {
            return;
        }
        WorldPoint now = player.getWorldLocation();
        if (client.getTickCount() % 3 == 0 && !now.equals(position)) {
            position = now;
            log("at " + now.getX() + "," + now.getY() + "," + now.getPlane());
        }
        if (player.getAnimation() != animation) {
            animation = player.getAnimation();
            log("animation " + animation);
        }
        if (!carried.equals(inventory)) {
            Map<Integer, Integer> change = new HashMap<>(carried);
            inventory.forEach((id, quantity) -> change.merge(id, -quantity, Integer::sum));
            change.values().removeIf(quantity -> quantity == 0);
            inventory = new HashMap<>(carried);
            log("items " + change);
        }
    }

    void trails(Set<WorldPoint> unused) {
        if (!unused.equals(trails)) {
            trails = Set.copyOf(unused);
            log("trail flowers unused "
                    + unused.stream()
                            .map(point -> point.getX() + "," + point.getY())
                            .collect(Collectors.joining(" ")));
        }
    }

    void step(String description) {
        if (!description.equals(step)) {
            step = description;
            log(description);
        }
    }

    void varbit(VarbitChanged event) {
        int id = event.getVarbitId();
        if (id >= VarbitID.ENT_TOTEMS_SITE_1_TRAIL_BUFF_ACTIVE
                && id <= VarbitID.ENT_TOTEMS_SITE_8_BASE + Site.VARBITS) {
            log("varbit " + id + "=" + event.getValue());
        }
    }

    void clicked(MenuOptionClicked event) {
        MenuEntry entry = event.getMenuEntry();
        if (entry.getPlayer() == null) {
            // friends list and chat targets are player names
            String target = entry.getWidget() == null || event.getItemId() > 0 ? event.getMenuTarget() : "";
            log("click '" + event.getMenuOption() + "' '" + target + "' id=" + event.getId() + " item="
                    + event.getItemId());
        }
    }

    void chat(ChatMessage event) {
        ChatMessageType type = event.getType();
        if (type == ChatMessageType.GAMEMESSAGE || type == ChatMessageType.SPAM || type == ChatMessageType.MESBOX) {
            log("message " + event.getMessage());
        }
    }
}
