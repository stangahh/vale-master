package com.valemaster;

import com.google.inject.Provides;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.inject.Inject;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameObject;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.Tile;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameObjectDespawned;
import net.runelite.api.events.GameObjectSpawned;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.ItemDespawned;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.NpcDespawned;
import net.runelite.api.events.NpcSpawned;
import net.runelite.api.events.PostMenuSort;
import net.runelite.api.events.VarbitChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDependency;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.plugins.banktags.tabs.Layout;
import net.runelite.client.plugins.banktags.tabs.LayoutManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.Text;

@PluginDescriptor(
        name = "Vale Master",
        internalName = "vale-master",
        description = "Guides each step of the Vale Totems minigame",
        tags = {"vale", "totems", "fletching", "varlamore", "minigame", "guide"})
@PluginDependency(BankTagsPlugin.class)
public class ValeMasterPlugin extends Plugin {
    private static final String BANK_TAG = "valemaster";
    private static final List<WorldPoint> BANKS = List.of(new WorldPoint(1417, 3353, 0), new WorldPoint(1386, 3308, 0));
    private static final int ARRIVED = 6;
    /** Ents move between sites this often. */
    private static final int VISIT_TICKS = 80;

    /**
     * The valley's shortcuts: the log balance, which swaps the player's walk pose, and the jumps over the wall and
     * stepping stones.
     */
    private static final Set<Integer> CROSSING = Set.of(
            AnimationID.HUMAN_WALK_LOGBALANCE,
            AnimationID.HUMAN_WALK_LOGBALANCE_READY,
            AnimationID.HUMAN_WALK_LOGBALANCE_STUMBLE,
            AnimationID.HUMAN_WALK_LOGBALANCE_LOOP,
            AnimationID.HUMAN_WALK_CRUMBLEDWALL,
            AnimationID.HUMAN_SPOT_JUMP,
            AnimationID.HUMAN_STEPPINGSTONEJUMP);

    /** Banking a basket's logs or leaves gets a message in a tick or so. None means there is nothing inside. */
    private static final int ANSWER_TICKS = 3;
    /** Longest walk to an item that was clicked. */
    private static final int TAKE_TICKS = 50;

    private static final Pattern LEAVES_BANKED = Pattern.compile("leaves from your (Forestry kit into your )?bank");
    private static final Set<String> USES_LOGS = Set.of("Use", "Make", "Build", "Decorate");
    /**
     * Tiles a teleport item must save over walking. A whistle takes 11 or 12 ticks from click to landing, which is
     * 22 to 24 tiles of running, and Shortest Path counts 4 of them itself.
     */
    private static final int TELEPORT_SAVES = 20;

    private static final Map<String, Object> DRAW_NOTHING =
            Map.of("drawTiles", false, "drawMinimap", false, "drawMap", false);

    /** Settings for this plugin's routes only: what is carried, with no detour to fetch anything. */
    static Map<String, Object> pathSettings(Map<Integer, Integer> carried) {
        return Map.of(
                "useTeleportationItems",
                "Inventory",
                "includeBankPath",
                false,
                "useFairyRings",
                false,
                "costConsumableTeleportationItems",
                TELEPORT_SAVES,
                "costNonConsumableTeleportationItems",
                TELEPORT_SAVES,
                // Added to the consumable cost for any whistle that uses charges.
                "costQuetzalWhistle",
                Gear.has(carried, ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE) ? TELEPORT_SAVES : 0);
    }

    @Inject
    private Client client;

    @Inject
    private ClientThread clientThread;

    @Inject
    private ValeMasterConfig config;

    @Inject
    private ItemManager itemManager;

    @Inject
    private OverlayManager overlayManager;

    @Inject
    private PluginManager pluginManager;

    @Inject
    private EventBus eventBus;

    @Inject
    private TagManager tagManager;

    @Inject
    private BankTagsService bankTagsService;

    @Inject
    Tracker tracker;

    @Inject
    private BankButton bankButton;

    @Inject
    private LayoutManager layoutManager;

    @Inject
    private ConfigManager configManager;

    @Inject
    private SceneOverlay sceneOverlay;

    @Inject
    private DialogOverlay dialogOverlay;

    @Inject
    private BankOverlay bankOverlay;

    @Inject
    private ItemHighlightOverlay itemOverlay;

    @Inject
    private PanelOverlay panelOverlay;

    @Inject
    private OfferingsOverlay offeringsOverlay;

    @Inject
    private MapRouteOverlay mapRouteOverlay;

    final Map<Site, GameObject> totemObjects = new EnumMap<>(Site.class);
    final Map<Site, GameObject> offeringObjects = new EnumMap<>(Site.class);
    final Set<GameObject> entTrails = new LinkedHashSet<>();
    final Set<GameObject> bankObjects = new LinkedHashSet<>();
    final Set<NPC> bankers = new LinkedHashSet<>();

    /** Items in the bank filter. */
    final Set<Integer> loadout = new LinkedHashSet<>();
    /** What to take from the bank, and how many. */
    final Map<Integer, Integer> withdraw = new LinkedHashMap<>();
    /** Inventory items the current step uses. */
    final Set<Integer> useItems = new LinkedHashSet<>();

    final Basket basket = new Basket();
    /** Bank positions of the loadout; -1 is empty. */
    int[] layout = new int[0];

    private int[] shownLayout = new int[0];

    Map<Site, TotemState> totems = new EnumMap<>(Site.class);
    Planner.Step step;
    Planner.Cue cue = Planner.Cue.NONE;
    final TrailRoute trailRoute = new TrailRoute();
    Gear.Supplies supplies;
    /** The basket holds another wood, to be emptied into the bank. */
    boolean staleBasket;
    /** The player is on a shortcut. */
    private boolean crossing;
    /** The item on the ground last clicked to pick up. */
    private int taking = -1;

    private int takingUntil;
    /** When the basket was clicked at the bank with no answer yet, or -1. */
    private int unansweredSince = -1;
    /** The bag holds logs of a wood that is not being used. */
    boolean otherLogs;
    /** Too little room for a totem's supplies. */
    boolean cramped;
    /** Logs the trip calls for, counting those in the basket. */
    private int tripLogs;

    private Map<Integer, Integer> tripDecorations = Map.of();
    /** How many logs the basket is being stocked to. */
    int basketGoal;
    /** Items to bank to make room. */
    final Set<Integer> junk = new LinkedHashSet<>();
    /** What to drop so that the basket can be emptied, or null. */
    Tier.Decoration toDrop;
    /** The right-click options the guide wanted as of the last tick. */
    private Map<String, List<String>> wantedNow = Map.of();
    /** What a left click on each item does, as the menu under the mouse has shown. Learned again after a restart. */
    private final Map<String, String> leftClicks = new HashMap<>();

    /** The decoration the totem takes next, or -1 with none in the bag. */
    int decoration = -1;

    private Site decorating;

    int knife = ItemID.KNIFE;

    private boolean knifeCarried;
    private boolean stringsCarried;
    /** Shortest Path's settings, read once a tick rather than every frame. */
    private Color routeColor = Color.RED;

    private final Set<String> routeHidden = new LinkedHashSet<>();
    /** Why there are no supplies, when there are none. */
    String shortfall;
    /** Why this wood was picked, for the player. */
    String reason;

    private boolean bankTagsEnabled;
    boolean inValley;
    boolean bankSeen;
    boolean carriesBasket;
    boolean shortestPathMissing;
    /** What to change in Reimagined World Map's settings for it to draw the way, or null. */
    String mapSetting;
    /** Whether Reimagined World Map is drawing the way, so nothing is known about its route. */
    boolean mapRoutes;
    /** Bows are being made, the spool is empty and there are strings to fill it with. */
    boolean emptySpool;

    private final Map<Integer, Integer> bank = new HashMap<>();
    private Site last;
    /** The site the guide is sending the player to, or null once there. */
    private Site heading;
    /** Item names by ID; looking one up builds the whole item definition. */
    private final Map<Integer, String> names = new HashMap<>();
    /** The tick ents last visited, or 0 if none has been seen. */
    private int visitedAt;
    /** Set from opening the bank until the basket is stocked or the player walks off. */
    private boolean stocking;

    private WorldPoint previous;
    private int animatedAt;
    /** The cue and action worked out on the last tick, before any holding back. */
    private Planner.Cue seenCue = Planner.Cue.NONE;

    private Planner.Action planned;
    private boolean crossed;
    /** The objects of the shortcuts on the line. */
    final List<TileObject> shortcutObjects = new ArrayList<>();
    /** Each shortcut's object name and option, for its right-click menu. */
    private final Map<String, List<String>> shortcutOptions = new HashMap<>();
    /** What Reimagined World Map was last asked to route to, or null. */
    private Object guided;
    /** Shortest Path was told not to draw that one as well. */
    private boolean guidedAlone;

    /** Whether Shortest Path is holding this plugin's route settings. */
    private boolean overridden;

    final TrailCompare trailCompare = new TrailCompare();

    @Provides
    ValeMasterConfig provideConfig(ConfigManager configManager) {
        return configManager.getConfig(ValeMasterConfig.class);
    }

    @Override
    protected void startUp() {
        basket.trace = tracker::log;
        keepDirectionsOff();
        overlayManager.add(sceneOverlay);
        overlayManager.add(dialogOverlay);
        overlayManager.add(itemOverlay);
        overlayManager.add(bankOverlay);
        overlayManager.add(panelOverlay);
        overlayManager.add(offeringsOverlay);
        overlayManager.add(mapRouteOverlay);
        tracker.start(this::getPluginDirectory);
        tagManager.registerTag(BANK_TAG, id -> loadout.contains(itemManager.canonicalize(id)));
        clientThread.invokeLater(() -> {
            loadBasket();
            scanScene();
            // The bank may already be open when the plugin starts.
            openBank();
        });
    }

    @Override
    protected void shutDown() {
        overlayManager.remove(sceneOverlay);
        overlayManager.remove(dialogOverlay);
        overlayManager.remove(itemOverlay);
        overlayManager.remove(bankOverlay);
        overlayManager.remove(panelOverlay);
        overlayManager.remove(offeringsOverlay);
        overlayManager.remove(mapRouteOverlay);
        // Not deferred: a reloaded copy registers the same tag straight after this.
        tagManager.unregisterTag(BANK_TAG);
        clientThread.invokeLater(() -> {
            closeBankFilter();
            layoutManager.removeLayout(BANK_TAG);
            bankButton.remove();
            releaseShortestPath();
            tracker.flush();
        });
        clearScene();
        step = null;
        inValley = false;
        forgetVisits();
    }

    @Subscribe
    public void onGameTick(GameTick tick) {
        Player player = client.getLocalPlayer();
        WorldPoint here = player == null ? null : player.getWorldLocation();
        inValley = inValley();
        bankTagsEnabled = bankTagsOn();
        boolean moving = here != null && !here.equals(previous);
        previous = here;
        // Fletching restarts its animation for each item, so allow for the gaps.
        if (player != null && player.getAnimation() != -1) {
            animatedAt = client.getTickCount();
        }
        boolean busy = client.getTickCount() - animatedAt <= 2;
        Map<Integer, Integer> carried = items(InventoryID.INV);
        items(InventoryID.WORN).forEach((id, quantity) -> carried.merge(id, quantity, Integer::sum));
        tracker.tick(inValley, carried);
        readEachTick();
        if (!bankOpen()) {
            unansweredSince = -1;
        }
        basket.open = carried.containsKey(ItemID.LOG_BASKET_OPEN) || carried.containsKey(ItemID.FORESTRY_BASKET_OPEN);
        if (basket.update(client.getTickCount(), items(InventoryID.INV), bankSeen ? bank : null, freeSlots())) {
            saveBasket();
        }
        if (!inValley) {
            step = null;
            forgetVisits();
            releaseShortestPath();
            return;
        }
        crossing = player != null
                && (CROSSING.contains(player.getPoseAnimation()) || CROSSING.contains(player.getAnimation()));
        update(here, carried);
        // Nothing can be fletched on a shortcut, so there it only says to run on.
        Planner.Cue now = Planner.cue(step, here, moving && !crossing, busy && !crossing);
        // A shortcut is not a misreading, so its cue changes at once, going on and coming off.
        cue = crossing || crossed ? now : Planner.settle(cue, seenCue, now);
        seenCue = now;
        crossed = crossing;
        findShortcuts(here);
        updateUseItems();
        pickDecoration();
        wantedNow = wantedOptions();
        if (filtering() && !Arrays.equals(layout, shownLayout)) {
            openBankFilter();
        }
        bankButton.show(filtering());
    }

    private boolean inValley() {
        Player player = client.getLocalPlayer();
        if (player == null) {
            return false;
        }
        WorldPoint point = player.getWorldLocation();
        return point.getX() >= 1320 && point.getX() <= 1505 && point.getY() >= 3255 && point.getY() <= 3400;
    }

    private void update(WorldPoint here, Map<Integer, Integer> carried) {
        Map<Site, TotemState> states = new EnumMap<>(Site.class);
        for (Site site : Site.values()) {
            states.put(site, TotemState.read(site, client::getVarbitValue));
            // Every visit wears the totems down together.
            TotemState before = totems.get(site);
            if (before != null && before.durability > states.get(site).durability) {
                visitedAt = client.getTickCount();
            }
        }
        totems = states;

        int fletching = client.getBoostedSkillLevel(Skill.FLETCHING);
        Map<Integer, Integer> owned = new HashMap<>(carried);
        bank.forEach((id, quantity) -> owned.merge(id, quantity, Integer::sum));
        Tier only = config.logs() == ValeMasterConfig.LogChoice.AUTO
                ? null
                : Tier.valueOf(config.logs().name());
        Gear.Supplies had = supplies;
        Map<Integer, Integer> withBasket = new HashMap<>(carried);
        for (Tier tier : Tier.values()) {
            if (basket.count(tier.logId) > 0) {
                owned.merge(tier.logId, basket.count(tier.logId), Integer::sum);
            }
            if (basket.reachable(tier.logId, carried.keySet()) > 0) {
                withBasket.merge(tier.logId, basket.reachable(tier.logId, carried.keySet()), Integer::sum);
            }
        }
        Gear.Supplies best = Gear.supplies(owned, fletching, config.method(), only, config.fletchFor());
        Gear.Supplies inHand = Gear.supplies(withBasket, fletching, config.method(), only, config.fletchFor());
        if (inHand == null) {
            Gear.Supplies rest = Gear.leftovers(withBasket, fletching, config.method(), only, config.fletchFor());
            boolean enough = rest != null
                    && Planner.next(
                                            totems,
                                            last,
                                            heading,
                                            here,
                                            rest,
                                            carried,
                                            fletching,
                                            0,
                                            basket.reachable(rest.tier.logId, carried.keySet()))
                                    .action
                            != Planner.Action.BANK;
            inHand = enough ? rest : null;
        }
        // At the bank a better wood is only a few clicks away. Elsewhere what is carried gets used up.
        boolean switching = inHand != null
                && best != null
                && best.halfLoop
                && best.tier.ordinal() > inHand.tier.ordinal()
                && (bankOpen() || stocking && here != null && nearBank(here));
        supplies = inHand != null && !switching ? inHand : best;
        String hadReason = reason;
        reason = supplies == null ? null : Gear.reason(supplies, owned, fletching, only);
        shortfall =
                supplies == null ? Gear.shortfall(owned, fletching, config.method(), only, config.fletchFor()) : null;

        // A first pile needs a slot, and suggesting one with a full bag would hold up the work that frees it.
        Planner.Step before = step;
        step = Planner.next(
                totems,
                last,
                heading,
                here,
                supplies,
                carried,
                fletching,
                roomForOfferings() ? config.collectAt() : 0,
                supplies == null ? 0 : basket.reachable(supplies.tier.logId, carried.keySet()));
        heading = step.site;
        if (supplies != null && step.site != null) {
            boolean spool = Gear.has(carried, ItemID.BOWSTRING_SPOOL);
            int strings = spool ? client.getVarbitValue(VarbitID.BOWSTRING_SPOOL_CHARGES) : 0;
            step = Planner.string(step, totems.get(step.site), supplies.tier, here, bag(), strings);
        }
        Planner.Action next = step.action;
        boolean carved = before != null
                && before.action == Planner.Action.CARVE
                && totems.get(before.site).carved() == 3;
        if (before != null && !carved && !bankOpen() && Planner.hold(planned, next)) {
            step = before;
            // the held step still speaks of what it was going to use
            if (supplies == null) {
                supplies = had;
                reason = hadReason;
                shortfall = null;
            }
        }
        planned = next;
        updateLoadout(owned, carried, fletching);
        guideLoading();
        checkBasketBeforeBanking();
        makeRoomToEmpty(here);
        putSparesAway(carried);
        WorldPoint target = target(here);
        routeTrails(here, target);
        ValeMasterConfig.Directions chosen = config.directions();
        boolean directions = chosen != ValeMasterConfig.Directions.OFF;
        if (!directions) {
            releaseShortestPath();
        }
        boolean shortestPath = enabled(ValeMasterConfig.Directions.SHORTEST_PATH.label);
        boolean map = enabled(ValeMasterConfig.Directions.REIMAGINED_WORLD_MAP.label);
        mapRoutes = directions && map && (!shortestPath || chosen == ValeMasterConfig.Directions.REIMAGINED_WORLD_MAP);
        shortestPathMissing = directions && !shortestPath && !map;
        mapSetting = mapRoutes ? mapSetting() : null;
        List<WorldPoint> flowers = directions ? trailRoute.remaining() : List.of();
        // Shortest Path is given every bank, as only it knows which is quickest to reach.
        Object destination = !directions || target == null && flowers.isEmpty()
                ? null
                : step.action == Planner.Action.BANK
                        ? Set.copyOf(BANKS)
                        : step.site == null ? null : step.site.location;
        if (mapRoutes) {
            guideMap(destination);
            // No line of ours to draw or measure.
            flowers = List.of();
            destination = null;
        } else if (guided != null) {
            releaseShortestPath();
        }
        trailCompare.limit = config.trailDetour();
        // Halfway over a shortcut there is no way to walk on, so only a teleport would be found.
        List<Map<String, Object>> queries = crossing ? List.of() : trailCompare.update(flowers, destination, here);
        if (!queries.isEmpty()) {
            // Settings alone, with no target, so that Shortest Path draws nothing of its own.
            overridden = true;
            eventBus.post(new PluginMessage("shortestpath", "path", Map.of("config", pathSettings(carried))));
        }
        if (!queries.isEmpty()) {
            tracker.log("route from " + TrailCompare.tile(here) + " to "
                    + (destination instanceof WorldPoint ? TrailCompare.tile((WorldPoint) destination) : "a bank")
                    + " flowers " + flowers.size());
        }
        for (Map<String, Object> query : queries) {
            eventBus.post(new PluginMessage("shortestpath", "query", query));
        }
        // Flowers are picked by straight line, then checked against the real walk.
        boolean measured = trailCompare.measured(trailRoute.remaining());
        if (measured && trailCompare.extra() > config.trailDetour()) {
            trailRoute.reject();
        } else if (measured || !directions || shortestPathMissing || mapRoutes) {
            // Without a route to measure, the straight line picking is all there is.
            trailRoute.confirm();
        }

        if (tracker.enabled()) {
            StringBuilder description = new StringBuilder("step ").append(step);
            if (supplies != null) {
                description.append(' ').append(supplies.tier).append(' ').append(supplies.method);
            }
            if (step.site != null) {
                description.append(" [").append(totems.get(step.site)).append(']');
            }
            tracker.step(description.toString());
        }
    }

    /** A basket that may still hold logs is worth emptying before walking back for more. */
    private void checkBasketBeforeBanking() {
        if (step.action == Planner.Action.BANK && carriesBasket && !basket.known() && !bankOpen() && freeSlots() > 0) {
            step = new Planner.Step(Planner.Action.EMPTY_BASKET, step.site, 0);
        }
    }

    /** The game empties nothing into a full bag. Only at a bank can something be put away rather than dropped. */
    private void makeRoomToEmpty(WorldPoint here) {
        toDrop = null;
        if (step.action != Planner.Action.EMPTY_BASKET || staleBasket || freeSlots() > 0) {
            return;
        }
        int[] spare = supplies == null ? new int[0] : Planner.decorationOrder(bag(), supplies.tier);
        // Using up what is in the bag makes the room, and is work that has to be done anyway.
        Planner.Step useUp = step.site == null || supplies == null
                ? null
                : Planner.useUp(
                        step.site,
                        totems.get(step.site),
                        supplies,
                        spare.length,
                        Gear.count(items(InventoryID.INV), supplies.tier.logId));
        if (useUp != null) {
            step = useUp;
            return;
        }
        if (spare.length == 0 || nearBank(here)) {
            step = new Planner.Step(Planner.Action.BANK, step.site, 0);
            return;
        }
        int last = spare[spare.length - 1];
        toDrop = supplies.tier.decorations.stream()
                .filter(decoration -> decoration.id == last)
                .findFirst()
                .orElse(null);
    }

    /** With the bank open a basket empties into it, which is only wanted for another wood. */
    boolean closeToEmpty() {
        return step.action == Planner.Action.EMPTY_BASKET && bankOpen() && !staleBasket;
    }

    /** Whether the next click is the bank's own button for emptying what is carried. */
    boolean emptyWithButton() {
        return step.action == Planner.Action.EMPTY_BASKET && bankOpen() && staleBasket && containersButton();
    }

    /** The bank's settings can hide it. */
    private boolean containersButton() {
        return client.getVarbitValue(VarbitID.BANK_HIDEDEPOSITCONTAINERS) == 0;
    }

    /**
     * At the bank a forestry basket has one option, which banks its logs, or else its leaves. It is labelled Empty
     * when it holds either and Fill when it holds neither, except that it can still say Fill early in a session.
     */
    private static boolean fillBanks(int id) {
        return id == ItemID.FORESTRY_BASKET_CLOSED || id == ItemID.FORESTRY_BASKET_OPEN;
    }

    /** More than the trip takes of one thing can fill the bag and leave no room for the rest. */
    private void putSparesAway(Map<Integer, Integer> carried) {
        if (step.action != Planner.Action.BANK || supplies == null || !bankOpen() || freeSlots() > 0) {
            return;
        }
        supplies.tier.decorations.stream()
                .map(decoration -> decoration.id)
                .filter(id -> Gear.count(carried, id) > Gear.count(tripDecorations, id))
                .forEach(junk::add);
        int logId = supplies.tier.logId;
        int inBag = Gear.count(carried, logId);
        // The knife and the like come first, and the logs can be taken again after them.
        boolean gearToTake = withdraw.keySet().stream()
                .anyMatch(id -> id != logId && !tripDecorations.containsKey(id) && Gear.has(bank, id));
        if (inBag > 0 && gearToTake) {
            junk.add(logId);
        }
        if (inBag > 0
                && inBag + (carriesBasket ? basket.count(logId) : 0) > tripLogs
                && !Collections.disjoint(withdraw.keySet(), tripDecorations.keySet())) {
            junk.add(logId);
        }
        cramped |= !junk.isEmpty();
    }

    /**
     * Replaces the step while the basket is being stocked. The basket cannot be filled with the bank open, so
     * this carries on with it closed.
     */
    private void guideLoading() {
        Player player = client.getLocalPlayer();
        stocking = (stocking || bankOpen()) && player != null && nearBank(player.getWorldLocation());
        staleBasket = false;
        if (!stocking || supplies == null || !carriesBasket) {
            return;
        }
        int logId = supplies.tier.logId;
        // Other logs in the bag would go into the basket with the new ones, and clutter leaves no room to work in.
        if (otherLogs || cramped && !junk.isEmpty()) {
            step = new Planner.Step(Planner.Action.BANK, null, 0);
            return;
        }
        // Another wood left in the basket takes the room the new logs need. Emptying is also how to count it.
        if (basket.holdsOther(logId) || !basket.known()) {
            staleBasket = bankOpen();
            step = new Planner.Step(staleBasket ? Planner.Action.EMPTY_BASKET : Planner.Action.BANK, null, 0);
            return;
        }
        // The rest of the gear comes first, as it takes up slots. Premade decorations wait until the basket is
        // full, or filling it would take a trip for every slot they left over.
        Set<Integer> decorations =
                supplies.tier.decorations.stream().map(d -> d.id).collect(Collectors.toSet());
        if (withdraw.keySet().stream().anyMatch(id -> id != logId && !decorations.contains(id))) {
            return;
        }
        boolean basketFull = basket.total() >= Basket.CAPACITY;
        boolean decorationsToTake = freeSlots() > 0
                && withdraw.keySet().stream().anyMatch(id -> decorations.contains(id) && bank.containsKey(id));
        if (basketFull && decorationsToTake) {
            step = new Planner.Step(Planner.Action.BANK, null, 0);
            return;
        }
        boolean premade = supplies.premade();
        int wanted = withdraw.getOrDefault(logId, 0);
        // With everything taken, a log in the bag is there to build with.
        if (premade && wanted == 0 && Collections.disjoint(withdraw.keySet(), decorations)) {
            stocking = false;
            return;
        }
        // Nor is the basket worth the clicks when the logs and decorations all fit in the bag as they are.
        if (premade && fitsInBag(logId, decorations)) {
            stocking = false;
            return;
        }
        int inBag = Gear.count(items(InventoryID.INV), logId);
        basketGoal = premade ? Math.min(Basket.CAPACITY, tripLogs) : Basket.CAPACITY;
        Planner.Action action =
                Planner.loading(inBag, basket.total(), wanted == 0 ? 0 : freeSlots(), Gear.count(bank, logId));
        if (action != null) {
            step = new Planner.Step(action, null, 0);
        } else if (decorationsToTake && basket.total() > 0) {
            // The bank is out of logs. Those in the basket come out next, and would take the decorations' slots.
            step = new Planner.Step(Planner.Action.BANK, null, 0);
        } else {
            stocking = false;
        }
    }

    /** A pile already due is collected before anything is used up, so it needs a slot of its own. */
    private boolean fitsInBag(int logId, Set<Integer> decorations) {
        int toTake = withdraw.entrySet().stream()
                .filter(e -> e.getKey() == logId || decorations.contains(e.getKey()))
                .mapToInt(Map.Entry::getValue)
                .sum();
        boolean due = !items(InventoryID.INV).containsKey(ItemID.ENT_TOTEMS_LOOT)
                && totems.values().stream().anyMatch(t -> Planner.collectable(t, config.collectAt()));
        return toTake <= freeSlots() - (due ? 1 : 0);
    }

    boolean roomForOfferings() {
        return freeSlots() > 0 || items(InventoryID.INV).containsKey(ItemID.ENT_TOTEMS_LOOT);
    }

    String basketName() {
        return Basket.name(items(InventoryID.INV).keySet());
    }

    boolean bankOpen() {
        Widget window = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
        return window != null && !window.isHidden();
    }

    private int freeSlots() {
        ItemContainer inventory = client.getItemContainer(InventoryID.INV);
        return inventory == null
                ? 28
                : 28
                        - (int) Arrays.stream(inventory.getItems())
                                .filter(item -> item.getId() > 0)
                                .count();
    }

    @Subscribe
    public void onPluginMessage(PluginMessage event) {
        if (event.getNamespace().equals("shortestpath") && event.getName().equals("result")) {
            trailCompare.result(event.getData()).forEach(teleport -> tracker.log("route teleport " + teleport));
            tracker.log("trail compare " + event.getData().get("id") + " reason="
                    + event.getData().get("reason") + " extra=" + trailCompare.extra()
                    + " teleport="
                    + (trailCompare.uses("whistle", previous) || trailCompare.uses("pendant", previous)));
        }
    }

    /** Trails are worth it on the way to a totem, not on the way to the bank or a pile. */
    private void routeTrails(WorldPoint here, WorldPoint target) {
        Set<WorldPoint> unused = entTrails.stream()
                .filter(SceneOverlay::unused)
                .map(GameObject::getWorldLocation)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        tracker.trails(unused);
        // Nothing at a bank should pull the player away from stocking up, but flowers already on the way stay.
        boolean toTotem = step.action != Planner.Action.BANK
                && step.action != Planner.Action.COLLECT
                && !stocking
                && !bankOpen()
                && (!nearBank(here) || !trailRoute.remaining().isEmpty());
        // Keep going for a started pair even when the second flower is right beside the totem.
        if (!toTotem
                || step.site == null
                || target == null && trailRoute.remaining().size() != 1) {
            trailRoute.clear();
            return;
        }
        trailRoute.update(unused, here, step.site.location, config.trailDetour());
    }

    /** Roughly how long the totem stands, or -1 until a visit has been seen to time it from. */
    int secondsLeft(Site site) {
        TotemState totem = totems.get(site);
        if (visitedAt == 0 || totem.durability < 1) {
            return -1;
        }
        int untilVisit = VISIT_TICKS - (client.getTickCount() - visitedAt) % VISIT_TICKS;
        return (int) Math.round(((totem.durability - 1) * VISIT_TICKS + untilVisit) * 0.6);
    }

    private void updateLoadout(Map<Integer, Integer> owned, Map<Integer, Integer> carried, int fletching) {
        Map<String, Integer> byName = new HashMap<>();
        owned.keySet().forEach(id -> byName.put(name(id), id));
        Set<Integer> equipment =
                Gear.equipment(owned, byName, client.getRealSkillLevel(Skill.AGILITY), config.outfit());

        // The spool earns its slot only when bows are being made, with strings on it or to put on it.
        emptySpool = false;
        if (supplies != null
                && supplies.tier.unstrung().contains(supplies.decoration)
                && Gear.has(owned, ItemID.BOWSTRING_SPOOL)) {
            boolean charged = client.getVarbitValue(VarbitID.BOWSTRING_SPOOL_CHARGES) > 0;
            emptySpool = !charged && Gear.has(owned, ItemID.BOW_STRING);
            if (charged || emptySpool) {
                equipment.add(ItemID.BOWSTRING_SPOOL);
            }
            if (emptySpool) {
                equipment.add(ItemID.BOW_STRING);
            }
        }

        // Wielded, the fletching knife cuts faster but cannot start on logs: that takes a knife in the bag.
        boolean wielded = Gear.has(items(InventoryID.WORN), ItemID.FLETCHING_KNIFE);
        if (wielded) {
            equipment.add(ItemID.KNIFE);
        }

        List<int[]> worn = new ArrayList<>();
        List<Integer> slots = new ArrayList<>();
        carriesBasket = false;
        for (int id : equipment) {
            String name = name(id);
            int position =
                    wielded && id == ItemID.FLETCHING_KNIFE ? BankLayout.OFF_HAND : BankLayout.wornPosition(id, name);
            if (position >= 0) {
                worn.add(new int[] {position, id});
            } else {
                slots.add(id);
            }
            if (Basket.isBasket(id)) {
                carriesBasket = carried.containsKey(id);
            }
        }

        // The knife is used on other items all trip, so it goes last of the tools, beside the supplies.
        slots.sort(Comparator.comparingInt(ValeMasterPlugin::toolOrder));

        loadout.clear();
        withdraw.clear();
        cramped = false;
        junk.clear();
        otherLogs = false;
        for (int id : equipment) {
            if (!carried.containsKey(id) && bank.containsKey(id)) {
                // a new spool holds 250
                withdraw.put(id, id == ItemID.BOW_STRING ? Math.min(250, bank.get(id)) : 1);
            }
        }
        if (supplies != null) {
            addSupplies(slots, equipment, carried, fletching);
        }
        layout = BankLayout.of(worn, slots);
        // Taking things out changes what is still to get; the tab must not reshuffle under the mouse for that.
        if (filtering() && bankOpen() && BankLayout.holds(shownLayout, layout)) {
            layout = shownLayout.clone();
        }
        for (int id : layout) {
            if (id > 0) {
                loadout.add(id);
            }
        }
    }

    private static int toolOrder(int id) {
        if (Basket.isBasket(id)) {
            return 0;
        }
        if (id == ItemID.KNIFE || id == ItemID.FLETCHING_KNIFE) {
            return 2;
        }
        // The whistle is ahead of the knife, and the spool and strings follow it.
        return id == ItemID.HG_QUETZALWHISTLE_BASIC
                        || id == ItemID.HG_QUETZALWHISTLE_ENHANCED
                        || id == ItemID.HG_QUETZALWHISTLE_PERFECTED
                        || id == ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE
                ? 1
                : 3;
    }

    private String name(int id) {
        return names.computeIfAbsent(
                id, key -> itemManager.getItemComposition(key).getName());
    }

    private void addSupplies(
            List<Integer> slots, Set<Integer> equipment, Map<Integer, Integer> carried, int fletching) {
        int logId = supplies.tier.logId;
        boolean basketOwned = equipment.stream().anyMatch(Basket::isBasket);
        int pending = (int) totems.values().stream().filter(TotemState::pending).count();

        ItemContainer inventory = client.getItemContainer(InventoryID.INV);
        List<Integer> others = inventory == null
                ? List.of()
                : Arrays.stream(inventory.getItems())
                        .map(Item::getId)
                        .filter(id -> id > 0
                                && id != logId
                                && !equipment.contains(id)
                                && supplies.tier.decorations.stream().noneMatch(d -> d.id == id))
                        .collect(Collectors.toList());
        Map<Integer, Integer> available =
                Gear.available(bank, carried, basket.count(logId), supplies.tier, config.method());
        // Offerings need somewhere to go once the first pile is picked up.
        int otherSlots = slots.size() + others.size() + (carried.containsKey(ItemID.ENT_TOTEMS_LOOT) ? 0 : 1);
        cramped = Gear.cramped(supplies, otherSlots, Gear.decorations(available, supplies.tier, fletching));
        // Offerings are the point of the trip, so they are never something to bank away.
        if (cramped) {
            others.stream().filter(id -> id != ItemID.ENT_TOTEMS_LOOT).forEach(junk::add);
        }
        for (Tier tier : Tier.values()) {
            if (others.contains(tier.logId)) {
                otherLogs = true;
                junk.add(tier.logId);
            }
        }
        Gear.Trip trip = Gear.trip(supplies, otherSlots, basketOwned, pending, available, carried, fletching);

        trip.decorations.forEach((id, quantity) -> {
            for (int i = 0; i < quantity; i++) {
                slots.add(id);
            }
            need(id, quantity - Gear.count(carried, id));
        });
        for (int i = 0; i < trip.logs - trip.inBasket; i++) {
            slots.add(logId);
        }
        // A basket that is all logs shows as one slot of them, so there is something to withdraw from.
        if (trip.logs == trip.inBasket && trip.logs > 0) {
            slots.add(logId);
        }
        tripLogs = trip.logs;
        tripDecorations = trip.decorations;
        int held = Gear.count(carried, logId) + (basketOwned ? basket.count(logId) : 0);
        need(logId, trip.logs - held);
    }

    private void need(int id, int quantity) {
        if (quantity > 0) {
            withdraw.put(id, quantity);
        }
    }

    void updateUseItems() {
        useItems.clear();
        if (toDrop != null) {
            useItems.add(toDrop.id);
        } else if (step.action == Planner.Action.EMPTY_BASKET && !closeToEmpty() && !emptyWithButton()
                || step.action == Planner.Action.FILL_BASKET) {
            items(InventoryID.INV).keySet().stream().filter(Basket::isBasket).forEach(useItems::add);
        }
        if (emptySpool && Gear.has(items(InventoryID.INV), ItemID.BOW_STRING)) {
            useItems.add(ItemID.BOWSTRING_SPOOL);
            useItems.add(ItemID.BOW_STRING);
        }
        // What Shortest Path means to teleport with, under the names it gives them.
        if (trailCompare.uses("whistle", previous)) {
            items(InventoryID.INV).keySet().stream()
                    .filter(id -> id == ItemID.HG_QUETZALWHISTLE_BASIC
                            || id == ItemID.HG_QUETZALWHISTLE_ENHANCED
                            || id == ItemID.HG_QUETZALWHISTLE_PERFECTED
                            || id == ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE)
                    .forEach(useItems::add);
        }
        if (trailCompare.uses("pendant of ates", previous)) {
            useItems.add(ItemID.PENDANT_OF_ATES);
        }
        // Building and decorating are clicks on the totem, so only fletching marks its items.
        boolean prompted = cue == Planner.Cue.FLETCH_NOW;
        if (supplies != null && step.stringing > 0 && (step.action == Planner.Action.STRING || prompted)) {
            useItems.add(ItemID.BOWSTRING_SPOOL);
            supplies.tier.unstrung().forEach(bow -> useItems.add(bow.id));
        } else if (supplies != null && (step.action == Planner.Action.FLETCH || prompted)) {
            useItems.add(supplies.tier.logId);
            useItems.add(
                    Gear.count(items(InventoryID.INV), ItemID.FLETCHING_KNIFE) > 0
                            ? ItemID.FLETCHING_KNIFE
                            : ItemID.KNIFE);
        }
    }

    /** Runs after other plugins have built the menu. */
    @Subscribe(priority = -1)
    public void onMenuOpened(MenuOpened event) {
        Map<String, List<String>> wanted = wantedOptions();
        MenuHighlight.describe(event.getMenuEntries(), wanted).forEach(menu -> tracker.log("menu " + menu));
        MenuHighlight.apply(event.getMenuEntries(), wanted, config.color());
        colourTargets(event.getMenuEntries());
    }

    private static final Set<MenuAction> OBJECT_OPTIONS = EnumSet.of(
            MenuAction.GAME_OBJECT_FIRST_OPTION,
            MenuAction.GAME_OBJECT_SECOND_OPTION,
            MenuAction.GAME_OBJECT_THIRD_OPTION,
            MenuAction.GAME_OBJECT_FOURTH_OPTION,
            MenuAction.GAME_OBJECT_FIFTH_OPTION);

    /** The option on the totem, pile, booth or banker that the guide is sending the player to. */
    private void colourTargets(MenuEntry[] entries) {
        Player player = client.getLocalPlayer();
        if (!inValley || step == null || player == null) {
            return;
        }
        if (bankNext()) {
            Object bank = bankTarget(player.getWorldLocation());
            if (bank instanceof NPC) {
                MenuHighlight.apply(entries, entry -> entry.getNpc() == bank, "Bank", config.color());
            } else if (bank != null) {
                MenuHighlight.apply(entries, on((GameObject) bank), "Bank", config.color());
            }
        } else if (step.site != null) {
            // Carving has its own window, so only these are options on an object.
            boolean collect = step.action == Planner.Action.COLLECT;
            String option = collect
                    ? "Claim"
                    : step.action == Planner.Action.BUILD
                            ? "Build"
                            : step.action == Planner.Action.DECORATE ? "Decorate" : null;
            GameObject object = (collect ? offeringObjects : totemObjects).get(step.site);
            if (option != null && object != null) {
                MenuHighlight.apply(entries, on(object), option, config.color());
            }
        }
    }

    /** Matches menu entries on this object and no other of its kind. */
    private static Predicate<MenuEntry> on(GameObject object) {
        return entry -> OBJECT_OPTIONS.contains(entry.getType())
                && entry.getIdentifier() == object.getId()
                && entry.getParam0() == object.getSceneMinLocation().getX()
                && entry.getParam1() == object.getSceneMinLocation().getY();
    }

    boolean bankNext() {
        return step.action == Planner.Action.BANK || step.action == Planner.Action.WITHDRAW_LOGS && !bankOpen();
    }

    /** The booth or banker the line leads to, or the nearest one without a line: a GameObject, an NPC or null. */
    Object bankTarget(WorldPoint from) {
        List<WorldPoint> path = trailCompare.ahead(from);
        WorldPoint end = path.isEmpty() ? from : path.get(path.size() - 1);
        GameObject booth = bankObjects.stream()
                .min(Comparator.comparingInt(object -> object.getWorldLocation().distanceTo(end)))
                .orElse(null);
        NPC banker = bankers.stream()
                .min(Comparator.comparingInt(npc -> npc.getWorldLocation().distanceTo(end)))
                .orElse(null);
        boolean nearer = banker != null
                && (booth == null
                        || banker.getWorldLocation().distanceTo(end)
                                < booth.getWorldLocation().distanceTo(end));
        return nearer ? banker : booth;
    }

    /** Looks for the object of each shortcut on the line, beside where it is used from. */
    private void findShortcuts(WorldPoint here) {
        shortcutObjects.clear();
        shortcutOptions.clear();
        WorldView view = client.getTopLevelWorldView();
        if (here == null || view == null) {
            return;
        }
        trailCompare.shortcuts(here).forEach((origin, shortcut) -> {
            TileObject object = find(view, origin, shortcut.objectId);
            if (object == null) {
                return;
            }
            shortcutObjects.add(object);
            ObjectComposition composition = composition(shortcut.objectId);
            if (composition == null) {
                return;
            }
            for (String action : composition.getActions()) {
                if (action != null && shortcut.use.startsWith(action)) {
                    shortcutOptions.put(Text.removeTags(composition.getName()), List.of(action));
                }
            }
        });
    }

    private static TileObject find(WorldView view, WorldPoint origin, int id) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                LocalPoint local = LocalPoint.fromWorld(view, origin.dx(dx).dy(dy));
                if (local == null) {
                    continue;
                }
                Tile tile = view.getScene().getTiles()[origin.getPlane()][local.getSceneX()][local.getSceneY()];
                if (tile == null) {
                    continue;
                }
                List<TileObject> objects = new ArrayList<>(Arrays.asList(tile.getGameObjects()));
                objects.add(tile.getWallObject());
                objects.add(tile.getGroundObject());
                objects.add(tile.getDecorativeObject());
                for (TileObject object : objects) {
                    if (object != null && object.getId() == id) {
                        return object;
                    }
                }
            }
        }
        return null;
    }

    private ObjectComposition composition(int id) {
        ObjectComposition composition = client.getObjectDefinition(id);
        return composition != null && composition.getImpostorIds() != null ? composition.getImpostor() : composition;
    }

    /** The right-click options worth picking now, by item or object name. */
    Map<String, List<String>> wantedOptions() {
        Map<String, List<String>> wanted = new HashMap<>(shortcutOptions);
        // Away from the valley there is no step, but the last withdraw list remains.
        if (step == null) {
            return wanted;
        }
        for (int id : useItems) {
            if (Basket.isBasket(id)) {
                // A forestry basket's Fill opens a level down, where "Log basket" is what to fill.
                wanted.put(
                        name(id),
                        step.action != Planner.Action.EMPTY_BASKET
                                ? List.of("Fill", "Log basket")
                                : staleBasket && fillBanks(id) ? List.of("Empty", "Fill") : List.of("Empty"));
            }
        }
        if (toDrop != null) {
            wanted.put(name(toDrop.id), List.of("Drop"));
        }
        if (trailCompare.uses("whistle", previous)) {
            useItems.stream()
                    .filter(id -> name(id).contains("quetzal whistle"))
                    .forEach(id -> wanted.put(name(id), List.of("Signal")));
        }
        String pendant = trailCompare.jump("pendant of ates", previous);
        if (pendant != null) {
            // Worn it offers the destination itself, carried it has to be rubbed first.
            wanted.put(name(ItemID.PENDANT_OF_ATES), List.of("Rub", pendant.replaceFirst("^[^:]*: *(\\d+\\. *)?", "")));
        }
        if (bankOpen()) {
            withdraw.forEach((id, quantity) -> wanted.put(name(id), withdrawOptions(id, quantity)));
            junk.forEach(id -> wanted.put(name(id), List.of("=Deposit-All")));
        }
        return wanted;
    }

    /** The Withdraw options that take the amount wanted. */
    private List<String> withdrawOptions(int id, int quantity) {
        if (step.action == Planner.Action.WITHDRAW_LOGS || quantity > 1 && quantity >= bank.getOrDefault(id, 0)) {
            return List.of("=Withdraw-All");
        }
        if (quantity == 1 || quantity == 5 || quantity == 10) {
            return List.of("=Withdraw-" + quantity);
        }
        // The amount last typed is offered by its number.
        return List.of("=Withdraw-" + quantity, "?=Withdraw-X");
    }

    /** Whether a left click on the item does what the step needs. */
    boolean leftClickWorks(String where, int itemId) {
        List<String> wanted = wantedNow.get(name(itemId));
        // With no option called for, the plain click is the one to make.
        return wanted == null || MenuHighlight.matches(leftClicks.getOrDefault(where + itemId, ""), wanted);
    }

    /** Only reads the menu, after anything such as Menu Entry Swapper has had its say. */
    @Subscribe(priority = -2)
    public void onPostMenuSort(PostMenuSort event) {
        if (!inValley || client.isMenuOpen()) {
            return;
        }
        MenuEntry[] entries = client.getMenu().getMenuEntries();
        if (entries.length > 0) {
            learnLeftClick(entries[entries.length - 1]);
        }
    }

    void learnLeftClick(MenuEntry top) {
        Widget widget = top.getWidget();
        if (widget == null) {
            return;
        }
        int itemId = top.getItemId() > 0 ? top.getItemId() : widget.getItemId();
        if (itemId > 0) {
            leftClicks.put(where(widget) + itemId, Text.removeTags(top.getOption()));
        }
    }

    static String where(Widget widget) {
        int group = WidgetUtil.componentToInterface(widget.getId());
        // The bag beside the bank has a menu of its own, with other left clicks.
        return group == InterfaceID.BANKMAIN
                ? "bank:"
                : group == InterfaceID.BANKSIDE ? "side:" : group == InterfaceID.WORNITEMS ? "worn:" : "bag:";
    }

    /** Once a totem has its first decoration, the game keeps to that kind for as long as it lasts. */
    private void pickDecoration() {
        int[] order = supplies == null ? new int[0] : Planner.decorationOrder(bag(), supplies.tier);
        boolean under = step.action == Planner.Action.DECORATE
                && step.site == decorating
                && totems.get(step.site).decorations > 0
                && Arrays.stream(order).anyMatch(id -> id == decoration);
        if (!under) {
            decorating = step.site;
            decoration = order.length > 0 ? order[0] : -1;
        }
    }

    private void readEachTick() {
        Map<Integer, Integer> bag = items(InventoryID.INV);
        knifeCarried = Gear.has(bag, ItemID.KNIFE, ItemID.FLETCHING_KNIFE);
        stringsCarried = Gear.has(bag, ItemID.BOW_STRING);
        knife = Planner.knife(bag(), Gear.has(items(InventoryID.WORN), ItemID.FLETCHING_KNIFE));
        // Shortest Path's own colour, so the line looks the way it has been set to.
        Color colour = configManager.getConfiguration("shortestpath", "colourPath", Color.class);
        routeColor = colour == null ? Color.RED : colour;
        routeHidden.clear();
        for (String setting : List.of("drawTiles", "drawMinimap", "drawMap")) {
            if ("false".equals(configManager.getConfiguration("shortestpath", setting))) {
                routeHidden.add(setting);
            }
        }
    }

    boolean knifeInBag() {
        return knifeCarried;
    }

    /** The item in each inventory slot, in order. */
    private int[] bag() {
        ItemContainer inventory = client.getItemContainer(InventoryID.INV);
        return inventory == null
                ? new int[0]
                : Arrays.stream(inventory.getItems()).mapToInt(Item::getId).toArray();
    }

    boolean stringsInBag() {
        return stringsCarried;
    }

    /** Where the player stood at the last tick. */
    WorldPoint here() {
        return previous;
    }

    WorldPoint nearestBank(WorldPoint from) {
        return BANKS.stream()
                .min((a, b) -> Integer.compare(a.distanceTo(from), b.distanceTo(from)))
                .orElseThrow();
    }

    private WorldPoint target(WorldPoint here) {
        WorldPoint target =
                step.action == Planner.Action.BANK ? nearestBank(here) : step.site == null ? null : step.site.location;
        return target == null || target.distanceTo(here) <= ARRIVED ? null : target;
    }

    /** Drops the route settings last given to Shortest Path. */
    private void releaseShortestPath() {
        guided = null;
        if (overridden) {
            overridden = false;
            eventBus.post(new PluginMessage("shortestpath", "clear"));
        }
    }

    Color routeColor() {
        return routeColor;
    }

    /** Whether Shortest Path is set to draw there; it does unless turned off. */
    boolean routeDrawn(String setting) {
        return !routeHidden.contains(setting);
    }

    /** What to change in Reimagined World Map before it will plan the way itself, or null. */
    private String mapSetting() {
        // It picks Shortest Path by itself when that is installed first.
        if ("SHORTEST_PATH".equals(configManager.getConfiguration("hdmapreforged", "routePlanner"))) {
            return "Set Route planner to Reimagined World Map in that plugin's settings";
        }
        return "false".equals(configManager.getConfiguration("hdmapreforged", "routeFollowPlugins"))
                ? "Turn on \"Follow other plugins' directions\" in Reimagined World Map"
                : null;
    }

    /** Directions used to be a tickbox. One that was unticked stays off. */
    private void keepDirectionsOff() {
        if ("false".equals(configManager.getConfiguration(ValeMasterConfig.GROUP, "shortestPath"))) {
            configManager.setConfiguration(ValeMasterConfig.GROUP, "directions", ValeMasterConfig.Directions.OFF);
        }
        configManager.unsetConfiguration(ValeMasterConfig.GROUP, "shortestPath");
    }

    @Subscribe
    public void onProfileChanged(ProfileChanged event) {
        keepDirectionsOff();
    }

    private boolean enabled(String plugin) {
        return pluginManager.getPlugins().stream()
                .anyMatch(p -> plugin.equals(p.getName()) && pluginManager.isPluginEnabled(p));
    }

    /**
     * Reimagined World Map follows Shortest Path's messages and draws the way itself. It answers no queries, so it
     * only gets the next stop, or every bank to pick from.
     */
    private void guideMap(Object next) {
        if (next == null) {
            if (guided != null) {
                releaseShortestPath();
            }
        } else if (!next.equals(guided) || guidedAlone != (mapSetting == null)) {
            guided = next;
            guidedAlone = mapSetting == null;
            overridden = true;
            tracker.log(
                    "map route to " + (next instanceof WorldPoint ? TrailCompare.tile((WorldPoint) next) : "a bank"));
            // Shortest Path hears this too. It is told to draw nothing until the clear, unless the line is its job.
            eventBus.post(new PluginMessage(
                    "shortestpath", "path", Map.of("target", next, "config", guidedAlone ? DRAW_NOTHING : Map.of())));
        }
    }

    private Map<Integer, Integer> items(int containerId) {
        Map<Integer, Integer> items = new HashMap<>();
        ItemContainer container = client.getItemContainer(containerId);
        if (container != null) {
            for (Item item : container.getItems()) {
                if (item.getId() > 0 && item.getQuantity() > 0) {
                    items.merge(item.getId(), item.getQuantity(), Integer::sum);
                }
            }
        }
        return items;
    }

    @Subscribe
    public void onItemContainerChanged(ItemContainerChanged event) {
        if (event.getContainerId() != InventoryID.BANK) {
            return;
        }
        bank.clear();
        for (Item item : event.getItemContainer().getItems()) {
            // Placeholders keep an item's slot with none of it.
            if (item.getId() > 0
                    && item.getQuantity() > 0
                    && itemManager.getItemComposition(item.getId()).getPlaceholderTemplateId() == -1) {
                bank.merge(item.getId(), item.getQuantity(), Integer::sum);
            }
        }
        bankSeen = true;
    }

    @Subscribe
    public void onWidgetLoaded(WidgetLoaded event) {
        if (event.getGroupId() == InterfaceID.BANKMAIN) {
            // The bank's contents and the loadout are known a tick after it opens.
            clientThread.invokeLater(this::openBank);
        }
    }

    private void openBank() {
        if (!inValley() || !bankOpen()) {
            return;
        }
        onGameTick(new GameTick());
        // Deferred again when clicked, as the filter cannot be changed from inside a widget's script.
        if (!bankTagsEnabled()) {
            bankButton.remove();
            return;
        }
        bankButton.add(() -> clientThread.invokeLater(this::toggleBankFilter));
        if (config.filterBank()) {
            openBankFilter();
        }
        bankButton.show(filtering());
    }

    private void toggleBankFilter() {
        boolean on = !filtering();
        configManager.setConfiguration(ValeMasterConfig.GROUP, "filterBank", on);
        if (on) {
            openBankFilter();
        } else {
            closeBankFilter();
        }
        bankButton.show(filtering());
    }

    /** A dependency that is switched off stays off, and then tags and layouts do nothing. */
    private boolean bankTagsOn() {
        return pluginManager.getPlugins().stream()
                .anyMatch(p -> p instanceof BankTagsPlugin && pluginManager.isPluginEnabled(p));
    }

    boolean bankTagsEnabled() {
        return bankTagsEnabled;
    }

    boolean filtering() {
        return bankTagsEnabled() && BANK_TAG.equals(bankTagsService.getActiveTag());
    }

    private void openBankFilter() {
        // Without supplies the loadout is just the gear, which still has to replace what was shown before.
        if (bankTagsEnabled()) {
            shownLayout = layout.clone();
            layoutManager.saveLayout(new Layout(BANK_TAG, shownLayout));
            bankTagsService.openBankTag(BANK_TAG, 0);
            tracker.log("bank filter " + loadout + " withdraw " + withdraw);
        }
    }

    private void closeBankFilter() {
        if (filtering()) {
            bankTagsService.closeBankTag();
            tracker.log("bank filter off");
        }
    }

    @Subscribe
    public void onVarbitChanged(VarbitChanged event) {
        Player player = client.getLocalPlayer();
        int id = event.getVarbitId();
        for (Site site : Site.values()) {
            // Offerings and durability also change when ents visit, so only the player's own work counts.
            if (id >= site.varbit
                    && id <= site.varbit + 6
                    && player != null
                    && site.location.distanceTo(player.getWorldLocation()) <= Planner.AT_SITE) {
                last = site;
            }
        }
    }

    private void loadBasket() {
        basket.load(configManager.getRSProfileConfiguration(ValeMasterConfig.GROUP, "basket"));
    }

    private void saveBasket() {
        configManager.setRSProfileConfiguration(ValeMasterConfig.GROUP, "basket", basket.save());
        tracker.log("basket " + basket.save());
    }

    @Subscribe
    public void onRuneScapeProfileChanged(RuneScapeProfileChanged event) {
        loadBasket();
    }

    @Subscribe
    public void onMenuOptionClicked(MenuOptionClicked event) {
        // The guide colours the options it wants, and the click reports them coloured.
        String option = Text.removeTags(event.getMenuOption());
        // Emptying can be on the basket itself, the bank's button, or a confirmation.
        if (bankOpen() && option.equals("Empty containers")) {
            // It does nothing for a basket left in the bank.
            if (carriesBasket) {
                basket.banked();
                saveBasket();
            }
        } else if (option.startsWith("Withdraw") || option.startsWith("Deposit")) {
            // Banking the basket itself moves none of its logs, and what else the bank moves is not the basket's.
            int id = event.getItemId();
            if (option.startsWith("Withdraw") && Arrays.stream(Tier.values()).anyMatch(tier -> tier.logId == id)) {
                int has = Gear.count(bank, id);
                int amount = option.matches("Withdraw-\\d{1,9}")
                        ? Math.min(has, Integer.parseInt(option.substring("Withdraw-".length())))
                        : option.equals("Withdraw-All") ? has : 0;
                basket.withdrawn(client.getTickCount(), id, amount);
            } else {
                basket.banking(client.getTickCount());
                boolean everything = option.equals("Deposit inventory");
                for (Tier tier : option.startsWith("Deposit") ? Tier.values() : new Tier[0]) {
                    if (everything || tier.logId == id) {
                        basket.deposited(client.getTickCount(), tier.logId, everything || option.equals("Deposit-All"));
                    }
                }
            }
        } else if (Basket.isBasket(event.getItemId()) || option.startsWith("Empty")) {
            if (bankOpen() && fillBanks(event.getItemId()) && !basket.known()) {
                int now = client.getTickCount();
                if (unansweredSince < 0) {
                    unansweredSince = now;
                } else if (now - unansweredSince >= ANSWER_TICKS) {
                    basket.banked();
                    saveBasket();
                    unansweredSince = -1;
                    return;
                }
            }
            basket.used(
                    client.getTickCount(),
                    // A forestry basket's Fill lists what to fill it with.
                    option.startsWith("Empty") || bankOpen() && option.equals("Fill") && fillBanks(event.getItemId())
                            ? Basket.Use.EMPTY
                            : option.startsWith("Fill") || option.equals("Log basket")
                                    ? Basket.Use.FILL
                                    : Basket.Use.OTHER);
        } else if (option.equals("Take")) {
            taking = event.getId();
            takingUntil = client.getTickCount() + TAKE_TICKS;
        } else if (option.equals("Drop")) {
            basket.dropped(client.getTickCount(), event.getItemId());
        } else if (USES_LOGS.contains(option)) {
            basket.cancel(client.getTickCount());
        }
        if (inValley) {
            tracker.clicked(event);
        }
    }

    @Subscribe
    public void onChatMessage(ChatMessage event) {
        ChatMessageType type = event.getType();
        if (type == ChatMessageType.GAMEMESSAGE || type == ChatMessageType.SPAM || type == ChatMessageType.MESBOX) {
            String message = Text.removeTags(event.getMessage().replace("<br>", " "));
            if (message.startsWith("You get some ") && message.contains("logs")) {
                basket.chopped();
            }
            if (LEAVES_BANKED.matcher(message).find() && basketName().startsWith("forestry")) {
                // At the bank a forestry basket only moves leaves once it has no logs.
                basket.banked();
                saveBasket();
                unansweredSince = -1;
            } else if (basket.message(message)) {
                saveBasket();
                unansweredSince = -1;
            }
        }
        if (inValley) {
            tracker.chat(event);
        }
    }

    @Subscribe
    public void onItemDespawned(ItemDespawned event) {
        int id = event.getItem().getId();
        Player player = client.getLocalPlayer();
        if (id == taking
                && client.getTickCount() <= takingUntil
                && Arrays.stream(Tier.values()).anyMatch(tier -> tier.logId == id)
                && player != null
                && event.getTile().getWorldLocation().distanceTo(player.getWorldLocation()) <= 2) {
            basket.pickedUp(id);
            taking = -1;
        }
    }

    @Subscribe
    public void onGameObjectSpawned(GameObjectSpawned event) {
        add(event.getGameObject());
    }

    @Subscribe
    public void onGameObjectDespawned(GameObjectDespawned event) {
        GameObject object = event.getGameObject();
        totemObjects.values().remove(object);
        offeringObjects.values().remove(object);
        entTrails.remove(object);
        bankObjects.remove(object);
    }

    @Subscribe
    public void onNpcSpawned(NpcSpawned event) {
        add(event.getNpc());
    }

    @Subscribe
    public void onNpcDespawned(NpcDespawned event) {
        bankers.remove(event.getNpc());
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event) {
        // no ticks follow a logout, so write now
        tracker.flush();
        if (event.getGameState() == GameState.HOPPING) {
            forgetVisits();
        } else if (event.getGameState() == GameState.LOADING) {
            clearScene();
        } else if (event.getGameState() == GameState.LOGIN_SCREEN) {
            // Another account may log in next.
            bank.clear();
            bankSeen = false;
            last = null;
            heading = null;
            step = null;
            inValley = false;
            forgetVisits();
        }
    }

    /** Ent visits cannot be seen from elsewhere, so the timing starts over, unlike on a mere area load. */
    private void forgetVisits() {
        visitedAt = 0;
        planned = null;
        cue = seenCue = Planner.Cue.NONE;
        totems = new EnumMap<>(Site.class);
        // Overlays can still render, and a step reads the totems.
        step = null;
    }

    private void clearScene() {
        totemObjects.clear();
        offeringObjects.clear();
        entTrails.clear();
        bankObjects.clear();
        bankers.clear();
        shortcutObjects.clear();
        shortcutOptions.clear();
        trailRoute.clear();
    }

    /** Picks up what spawned before the plugin started. */
    private void scanScene() {
        if (client.getGameState() != GameState.LOGGED_IN) {
            return;
        }
        for (Tile[] column : client.getTopLevelWorldView().getScene().getTiles()[0]) {
            for (Tile tile : column) {
                if (tile != null) {
                    for (GameObject object : tile.getGameObjects()) {
                        if (object != null) {
                            add(object);
                        }
                    }
                }
            }
        }
        client.getTopLevelWorldView().npcs().forEach(this::add);
    }

    private void add(GameObject object) {
        int id = object.getId();
        for (Site site : Site.values()) {
            if (id == site.totemObject) {
                totemObjects.put(site, object);
                return;
            }
            if (id == site.offeringsObject) {
                offeringObjects.put(site, object);
                return;
            }
        }
        if (id == net.runelite.api.gameval.ObjectID.ENT_TOTEMS_TRAIL_PART_0
                || id == net.runelite.api.gameval.ObjectID.ENT_TOTEMS_TRAIL_PART_1) {
            entTrails.add(object);
        } else if (nearBank(object.getWorldLocation())) {
            ObjectComposition composition = composition(id);
            if (composition != null && offersBank(composition.getActions())) {
                bankObjects.add(object);
            }
        }
    }

    private void add(NPC npc) {
        NPCComposition composition = npc.getTransformedComposition();
        if (composition != null && nearBank(npc.getWorldLocation()) && offersBank(composition.getActions())) {
            bankers.add(npc);
        }
    }

    private static boolean nearBank(WorldPoint point) {
        return BANKS.stream().anyMatch(bank -> bank.distanceTo(point) <= 10);
    }

    private static boolean offersBank(String[] actions) {
        return actions != null && new ArrayList<>(Arrays.asList(actions)).contains("Bank");
    }
}
