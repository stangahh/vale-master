package com.valemaster;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.inject.Inject;
import javax.inject.Named;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A local record of what the player did and what the plugin made of it, in the client log. Only the
 * player's own actions are kept; nothing about other players is written.
 */
@Singleton
class Tracker {
    private static final Logger log = LoggerFactory.getLogger(Tracker.class);

    @Inject
    private Client client;

    @Inject
    private ValeMasterConfig config;

    @Inject
    @Named("developerMode")
    private boolean developerMode;

    private Map<Integer, Integer> inventory = new HashMap<>();
    private WorldPoint position;
    private String step;
    private Set<WorldPoint> trails = Set.of();
    private int animation = -1;

    boolean enabled() {
        return developerMode || config.debugLogging();
    }

    void log(String message) {
        if (enabled()) {
            log.info("VALE t={} {}", client.getTickCount(), message);
        }
    }

    void tick(boolean inValley, Map<Integer, Integer> carried) {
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
            log("click '" + event.getMenuOption() + "' '" + event.getMenuTarget() + "' id=" + event.getId() + " item="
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
