package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.inject.Guice;
import java.util.List;
import java.util.Map;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.AnimationID;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.PluginMessage;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.banktags.BankTagsPlugin;
import net.runelite.client.plugins.banktags.BankTagsService;
import net.runelite.client.plugins.banktags.TagManager;
import net.runelite.client.plugins.banktags.tabs.LayoutManager;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;
import org.mockito.quality.Strictness;

/** Whole game ticks against a stand-in client, standing at the bank. */
public class PluginTest {
    private static final Map<Integer, String> NAMES = Map.of(
            ItemID.LOG_BASKET_CLOSED,
            "Log basket",
            ItemID.KNIFE,
            "Knife",
            ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE,
            "Perfected quetzal whistle(i)");

    @Rule
    public final MockitoRule mockito = MockitoJUnit.rule().strictness(Strictness.LENIENT);

    @Mock
    private Client client;

    @Mock
    private ClientThread clientThread;

    @Mock
    private ItemManager itemManager;

    @Mock
    private PluginManager pluginManager;

    @Mock
    private EventBus eventBus;

    @Mock
    private TagManager tagManager;

    @Mock
    private BankTagsService bankTagsService;

    @Mock
    private LayoutManager layoutManager;

    @Mock
    private ConfigManager configManager;

    @Mock
    private Tracker tracker;

    @Mock
    private BankButton bankButton;

    @Mock(answer = org.mockito.Answers.CALLS_REAL_METHODS)
    private ValeMasterConfig config;

    @InjectMocks
    private ValeMasterPlugin plugin;

    private PanelOverlay panel;

    @Before
    public void atTheBank() {
        Player player = mock(Player.class);
        when(player.getWorldLocation()).thenReturn(new WorldPoint(1417, 3353, 0));
        when(player.getAnimation()).thenReturn(-1);
        when(client.getLocalPlayer()).thenReturn(player);
        when(client.getBoostedSkillLevel(Skill.FLETCHING)).thenReturn(99);
        when(config.directions()).thenReturn(ValeMasterConfig.Directions.OFF);
        when(itemManager.getItemComposition(anyInt())).thenAnswer(call -> {
            ItemComposition composition = mock(ItemComposition.class);
            int id = call.getArgument(0);
            when(composition.getName()).thenReturn(NAMES.getOrDefault(id, "Item " + id));
            when(composition.getPlaceholderTemplateId()).thenReturn(-1);
            return composition;
        });
        panel = new PanelOverlay();
        Guice.createInjector(binder -> binder.bind(ValeMasterPlugin.class).toProvider(() -> plugin))
                .injectMembers(panel);
    }

    private static ItemContainer container(int... idsAndQuantities) {
        Item[] items = new Item[idsAndQuantities.length / 2];
        for (int i = 0; i < items.length; i++) {
            items[i] = new Item(idsAndQuantities[2 * i], idsAndQuantities[2 * i + 1]);
        }
        ItemContainer container = mock(ItemContainer.class);
        when(container.getItems()).thenReturn(items);
        return container;
    }

    private void inventory(int... idsAndQuantities) {
        ItemContainer inventory = container(idsAndQuantities);
        when(client.getItemContainer(InventoryID.INV)).thenReturn(inventory);
    }

    private void bank(int... idsAndQuantities) {
        plugin.onItemContainerChanged(new ItemContainerChanged(InventoryID.BANK, container(idsAndQuantities)));
        Widget window = mock(Widget.class);
        when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(window);
    }

    private void tick() {
        plugin.onGameTick(new GameTick());
    }

    private void basketHolds(String contents) {
        plugin.basket.message("The basket contains: " + contents + ".");
    }

    /** The bag while restocking: the tools, then one slot for each log and staff. */
    private void stocked(int logs, int staffs) {
        int[] items = new int[2 * (3 + logs + staffs)];
        int[] tools = {ItemID.LOG_BASKET_CLOSED, ItemID.KNIFE, ItemID.HG_QUETZALWHISTLE_PERFECTED};
        for (int i = 0; i < items.length / 2; i++) {
            items[2 * i] = i < 3 ? tools[i] : i < 3 + logs ? ItemID.REDWOOD_LOGS : ItemID.REDWOOD_HIKING_STAFF;
            items[2 * i + 1] = 1;
        }
        inventory(items);
    }

    @Test
    public void aFullBasketIsNotEmptiedWhileDecorationsAreStillToCome() {
        stocked(3, 0);
        basketHolds("28 x Redwood logs");
        bank(ItemID.REDWOOD_LOGS, 500, ItemID.REDWOOD_HIKING_STAFF, 21);
        tick();
        assertEquals(Integer.valueOf(21), plugin.withdraw.get(ItemID.REDWOOD_HIKING_STAFF));
        assertEquals(Planner.Action.BANK, plugin.step.action);

        when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
        tick();
        assertEquals(Planner.Action.BANK, plugin.step.action);
    }

    @Test
    public void nothingMoreIsAskedForOnceTheLoadoutIsCarried() {
        stocked(3, 0);
        basketHolds("28 x Redwood logs");
        bank(ItemID.REDWOOD_LOGS, 500, ItemID.REDWOOD_HIKING_STAFF, 21);
        tick();

        stocked(3, 21);
        tick();

        assertTrue(plugin.withdraw.toString(), plugin.withdraw.isEmpty());
        assertEquals(Planner.Action.BUILD, plugin.step.action);
    }

    @Test
    public void openingABankMenuAwayFromTheGuideDoesNotCrash() {
        stocked(3, 0);
        bank(ItemID.REDWOOD_LOGS, 500, ItemID.REDWOOD_HIKING_STAFF, 21);
        tick();
        plugin.step = null;

        assertTrue(plugin.wantedOptions().isEmpty());
    }

    /** getName() is final and reads this. */
    @PluginDescriptor(name = "Reimagined World Map")
    private static class WorldMap extends Plugin {}

    @Test
    public void reimaginedWorldMapIsSentTheNextStopOnce() {
        Plugin map = new WorldMap();
        when(pluginManager.getPlugins()).thenReturn(List.of(map));
        when(pluginManager.isPluginEnabled(map)).thenReturn(true);
        when(config.directions()).thenReturn(ValeMasterConfig.Directions.SHORTEST_PATH);
        stocked(3, 21);
        basketHolds("28 x Redwood logs");
        bank(ItemID.REDWOOD_LOGS, 500);

        tick();
        tick();
        tick();

        ArgumentCaptor<PluginMessage> sent = ArgumentCaptor.forClass(PluginMessage.class);
        verify(eventBus).post(sent.capture());
        assertEquals("path", sent.getValue().getName());
        assertEquals(plugin.step.site.location, sent.getValue().getData().get("target"));
        assertFalse(plugin.shortestPathMissing);
        // The map may teleport there, so nothing says to run or click.
        plugin.cue = Planner.Cue.RUN;
        assertTrue(panel.headline(plugin.step).startsWith("Go to totem"));
        assertEquals("Fletch on the way", panel.detail(plugin.step));
    }

    @PluginDescriptor(name = "Shortest Path")
    private static class Paths extends Plugin {}

    @Test
    public void theChosenPluginGivesDirectionsWhenBothAreOn() {
        Plugin map = new WorldMap();
        Plugin paths = new Paths();
        when(pluginManager.getPlugins()).thenReturn(List.of(map, paths));
        when(pluginManager.isPluginEnabled(map)).thenReturn(true);
        when(pluginManager.isPluginEnabled(paths)).thenReturn(true);
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 25);

        when(config.directions()).thenReturn(ValeMasterConfig.Directions.SHORTEST_PATH);
        tick();
        assertFalse(plugin.mapRoutes);

        when(config.directions()).thenReturn(ValeMasterConfig.Directions.REIMAGINED_WORLD_MAP);
        tick();
        assertTrue(plugin.mapRoutes);

        // Only the other one is on.
        when(pluginManager.isPluginEnabled(map)).thenReturn(false);
        tick();
        assertFalse(plugin.mapRoutes);
        assertFalse(plugin.shortestPathMissing);

        when(pluginManager.isPluginEnabled(paths)).thenReturn(false);
        tick();
        assertTrue(plugin.shortestPathMissing);
    }

    /** Reimagined World Map leaves the drawing to Shortest Path when set to, so hiding that would leave no line. */
    @Test
    public void shortestPathIsOnlyHiddenWhenTheMapPlansTheWay() {
        Plugin map = new WorldMap();
        when(pluginManager.getPlugins()).thenReturn(List.of(map));
        when(pluginManager.isPluginEnabled(map)).thenReturn(true);
        when(config.directions()).thenReturn(ValeMasterConfig.Directions.REIMAGINED_WORLD_MAP);
        when(configManager.getConfiguration("hdmapreforged", "routePlanner")).thenReturn("SHORTEST_PATH");
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 25);
        tick();
        assertTrue(plugin.mapSetting.contains("Route planner"));

        when(configManager.getConfiguration("hdmapreforged", "routePlanner")).thenReturn("OWN");
        tick();
        tick();
        assertNull(plugin.mapSetting);

        ArgumentCaptor<PluginMessage> sent = ArgumentCaptor.forClass(PluginMessage.class);
        verify(eventBus, times(2)).post(sent.capture());
        assertEquals(Map.of(), sent.getAllValues().get(0).getData().get("config"));
        assertFalse(((Map<?, ?>) sent.getAllValues().get(1).getData().get("config")).isEmpty());
    }

    @Test
    public void directionsTurnedOffBeforeTheDropdownStayOff() {
        when(configManager.getConfiguration(ValeMasterConfig.GROUP, "shortestPath"))
                .thenReturn("false");
        plugin.onProfileChanged(null);

        verify(configManager).setConfiguration(ValeMasterConfig.GROUP, "directions", ValeMasterConfig.Directions.OFF);
        verify(configManager).unsetConfiguration(ValeMasterConfig.GROUP, "shortestPath");
    }

    @Test
    public void onlyPremadeWithNothingPremadeSaysSo() {
        when(config.method()).thenReturn(ValeMasterConfig.Method.PREMADE);
        bank(ItemID.MAPLE_LOGS, 500);

        tick();

        assertNull(plugin.supplies);
        assertEquals("You need 4 premade items of one wood", panel.warning(plugin.step));
        assertFalse(plugin.loadout.contains(ItemID.MAPLE_LOGS));
    }

    @Test
    public void onlyPremadeStocksTheBasketWithOnlyTheBuildLogs() {
        when(config.method()).thenReturn(ValeMasterConfig.Method.PREMADE);
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1);
        basketHolds("0 x Maple logs");
        bank(ItemID.MAPLE_LOGS, 500, ItemID.MAPLE_SHIELD, 100);

        tick();

        assertEquals(Planner.Action.WITHDRAW_LOGS, plugin.step.action);
        assertEquals(6, plugin.basketGoal);
        assertEquals(Integer.valueOf(6), plugin.withdraw.get(ItemID.MAPLE_LOGS));

        inventory(
                ItemID.LOG_BASKET_CLOSED,
                1,
                ItemID.KNIFE,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1);
        tick();

        assertEquals(Planner.Action.FILL_BASKET, plugin.step.action);
        // the log basket inside a forestry basket's Fill
        assertEquals(List.of("Fill", "Log basket"), plugin.wantedOptions().get("Log basket"));
    }

    @Test
    public void theBasketIsLeftAloneWhenEverythingFitsInTheBag() {
        when(config.method()).thenReturn(ValeMasterConfig.Method.PREMADE);
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1, ItemID.HG_QUETZALWHISTLE_PERFECTED, 1);
        basketHolds("0 x Maple logs");
        bank(ItemID.MAPLE_LOGS, 500, ItemID.MAPLE_SHIELD, 20);

        tick();

        assertEquals(Planner.Action.BANK, plugin.step.action);
        // the knife comes after the whistle, beside what it is used on
        assertEquals(ItemID.LOG_BASKET_CLOSED, plugin.layout[4]);
        assertEquals(ItemID.HG_QUETZALWHISTLE_PERFECTED, plugin.layout[5]);
        assertEquals(ItemID.KNIFE, plugin.layout[6]);
        assertEquals(Integer.valueOf(5), plugin.withdraw.get(ItemID.MAPLE_LOGS));

        inventory(
                ItemID.LOG_BASKET_CLOSED,
                1,
                ItemID.KNIFE,
                1,
                ItemID.HG_QUETZALWHISTLE_PERFECTED,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1,
                ItemID.MAPLE_LOGS,
                1);
        tick();

        assertEquals(Planner.Action.BANK, plugin.step.action);
    }

    @Test
    public void aBuildLogIsNotPutBackInTheBasketOnceEverythingIsTaken() {
        when(config.method()).thenReturn(ValeMasterConfig.Method.PREMADE);
        int[] held = new int[54];
        for (int i = 0; i < 48; i += 2) {
            held[i] = ItemID.MAPLE_SHIELD;
            held[i + 1] = 1;
        }
        System.arraycopy(
                new int[] {ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1, ItemID.MAPLE_LOGS, 1}, 0, held, 48, 6);
        inventory(held);
        basketHolds("5 x Maple logs");
        bank(ItemID.MAPLE_LOGS, 500);

        tick();

        assertFalse(plugin.step.action == Planner.Action.FILL_BASKET);
    }

    @Test
    public void aWieldedFletchingKnifeStillNeedsAKnifeInTheBag() {
        ItemContainer worn = container(ItemID.FLETCHING_KNIFE, 1);
        when(client.getItemContainer(InventoryID.WORN)).thenReturn(worn);
        bank(ItemID.MAPLE_LOGS, 500, ItemID.KNIFE, 1);

        tick();

        assertEquals(Integer.valueOf(1), plugin.withdraw.get(ItemID.KNIFE));
        // the bank filter shows what is in the loadout
        assertTrue(plugin.loadout.contains(ItemID.KNIFE));
        // shown where it is: with the worn gear, not beside the knife in the bag
        assertEquals(ItemID.FLETCHING_KNIFE, plugin.layout[BankLayout.OFF_HAND]);
    }

    @Test
    public void warnsWhenThereIsNoKnifeInTheBagToFletchWith() {
        Planner.Step fletch = new Planner.Step(Planner.Action.FLETCH, Site.SEVEN, 4);
        tick();

        inventory(ItemID.MAPLE_LOGS, 1);
        tick();
        assertEquals("You need a knife in your bag to fletch", panel.warning(fletch));
        inventory(ItemID.MAPLE_LOGS, 1, ItemID.KNIFE, 1);
        tick();
        assertFalse("You need a knife in your bag to fletch".equals(panel.warning(fletch)));
    }

    @Test
    public void theSpoolIsMarkedOnlyUntilStringingIsUnderWay() {
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1);
        bank(ItemID.MAPLE_LOGS, 500);
        tick();
        plugin.step = new Planner.Step(Planner.Action.BUILD, Site.SEVEN, 0);
        plugin.step.stringing = 1;

        plugin.cue = Planner.Cue.FLETCH_NOW;
        plugin.updateUseItems();
        assertTrue(plugin.useItems.contains(ItemID.BOWSTRING_SPOOL));
        assertEquals("String now. 1 bow", panel.detail(plugin.step));

        // one choice in the dialog strings the rest
        plugin.cue = Planner.Cue.KEEP_RUNNING;
        plugin.updateUseItems();
        assertFalse(plugin.useItems.contains(ItemID.BOWSTRING_SPOOL));
    }

    @Test
    public void anEmptySpoolIsToBeFilled() {
        when(config.method()).thenReturn(ValeMasterConfig.Method.FLETCH);
        when(config.fletchFor()).thenReturn(ValeMasterConfig.FletchFor.FEWEST_LOGS);
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1);
        basketHolds("0 x Maple logs");
        bank(ItemID.MAPLE_LOGS, 500, ItemID.BOWSTRING_SPOOL, 1, ItemID.BOW_STRING, 900);

        tick();

        assertEquals(Integer.valueOf(250), plugin.withdraw.get(ItemID.BOW_STRING));
        assertEquals(Integer.valueOf(1), plugin.withdraw.get(ItemID.BOWSTRING_SPOOL));
        assertEquals("Fill your bow string spool", panel.warning(plugin.step));

        inventory(ItemID.KNIFE, 1, ItemID.BOWSTRING_SPOOL, 1, ItemID.BOW_STRING, 250);
        tick();

        assertTrue(plugin.useItems.contains(ItemID.BOW_STRING));
        assertTrue(plugin.useItems.contains(ItemID.BOWSTRING_SPOOL));

        // with strings on the spool there is nothing to fill
        when(client.getVarbitValue(VarbitID.BOWSTRING_SPOOL_CHARGES)).thenReturn(100);
        tick();

        assertFalse(plugin.emptySpool);
        assertFalse(plugin.useItems.contains(ItemID.BOW_STRING));
    }

    /** The basket, a knife and this many staves. */
    private void staves(int count) {
        int[] items = new int[2 * (2 + count)];
        for (int i = 0; i < 2 + count; i++) {
            items[2 * i] = i == 0 ? ItemID.LOG_BASKET_CLOSED : i == 1 ? ItemID.KNIFE : ItemID.REDWOOD_HIKING_STAFF;
            items[2 * i + 1] = 1;
        }
        inventory(items);
    }

    @Test
    public void chosenFlowersSurviveWalkingPastABank() {
        when(config.trailDetour()).thenReturn(50);
        List<WorldPoint> flowers = List.of(new WorldPoint(1430, 3347, 0), new WorldPoint(1432, 3347, 0));
        inventory(
                ItemID.KNIFE,
                1,
                ItemID.REDWOOD_LOGS,
                1,
                ItemID.REDWOOD_HIKING_STAFF,
                1,
                ItemID.REDWOOD_HIKING_STAFF,
                1,
                ItemID.REDWOOD_HIKING_STAFF,
                1,
                ItemID.REDWOOD_HIKING_STAFF,
                1);
        for (WorldPoint flower : flowers) {
            net.runelite.api.GameObject trail = mock(net.runelite.api.GameObject.class);
            net.runelite.api.DynamicObject shape = mock(net.runelite.api.DynamicObject.class);
            net.runelite.api.Animation animation = mock(net.runelite.api.Animation.class);
            when(animation.getId())
                    .thenReturn(SceneOverlay.UNUSED_TRAIL_ANIMATIONS.iterator().next());
            when(shape.getAnimation()).thenReturn(animation);
            when(trail.getRenderable()).thenReturn(shape);
            when(trail.getWorldLocation()).thenReturn(flower);
            plugin.entTrails.add(trail);
        }
        standAt(new WorldPoint(1395, 3347, 0));
        tick();
        assertEquals(java.util.Set.copyOf(flowers), java.util.Set.copyOf(plugin.trailRoute.remaining()));

        standAt(new WorldPoint(1412, 3350, 0));
        tick();
        assertEquals(java.util.Set.copyOf(flowers), java.util.Set.copyOf(plugin.trailRoute.remaining()));
    }

    @Test
    public void aFullBagDropsADecorationToEmptyTheBasket() {
        staves(26);
        basketHolds("18 x Redwood logs");
        standAt(Site.SEVEN.location);
        tick();

        assertEquals(Planner.Action.EMPTY_BASKET, plugin.step.action);
        plugin.trailRoute.shown().add(Site.SEVEN.location);
        assertEquals("Drop 1 Redwood hiking staff", panel.headline(plugin.step));
        assertEquals("Your bag is too full to empty the basket", panel.detail(plugin.step));
        assertEquals(java.util.Set.of(ItemID.REDWOOD_HIKING_STAFF), plugin.useItems);
        assertEquals(List.of("Drop"), plugin.wantedOptions().get("Item " + ItemID.REDWOOD_HIKING_STAFF));

        staves(25);
        tick();

        assertEquals("Empty your basket", panel.headline(plugin.step));
        assertTrue(plugin.useItems.contains(ItemID.LOG_BASKET_CLOSED));
    }

    @Test
    public void aFullBagAtTheBankPutsSpareDecorationsAway() {
        staves(26);
        basketHolds("18 x Redwood logs");
        bank(ItemID.REDWOOD_LOGS, 500);
        tick();

        assertNull(plugin.toDrop);
        assertEquals(Planner.Action.BANK, plugin.step.action);
        assertTrue(plugin.junk.contains(ItemID.REDWOOD_HIKING_STAFF));
        assertEquals("Bank other items to make room", panel.warning(plugin.step));
    }

    /** Seen in game: with no logs inside, the same option moves leaves in and out. */
    @Test
    public void movingLeavesAtTheBankProvesThereAreNoLogs() {
        for (String message : List.of(
                "You deposit leaves from your Forestry kit into your bank.",
                "You withdraw leaves from your bank to your Forestry kit.")) {
            plugin.basket.load("guess,19669:5");
            inventory(ItemID.FORESTRY_BASKET_OPEN, 1, ItemID.KNIFE, 1);
            assertFalse(plugin.basket.known());

            ChatMessage event = new ChatMessage();
            event.setType(ChatMessageType.GAMEMESSAGE);
            event.setMessage(message);
            plugin.onChatMessage(event);

            assertTrue(plugin.basket.known());
            assertEquals(0, plugin.basket.total());
        }
    }

    @Test
    public void aBasketThatNeverAnswersAtTheBankIsEmpty() {
        plugin.basket.load("guess,19669:5");
        inventory(ItemID.FORESTRY_BASKET_OPEN, 1, ItemID.KNIFE, 1);
        bank(ItemID.REDWOOD_LOGS, 500);
        net.runelite.api.MenuEntry fill = mock(net.runelite.api.MenuEntry.class);
        when(fill.getOption()).thenReturn("Fill");
        when(fill.getItemId()).thenReturn(ItemID.FORESTRY_BASKET_OPEN);
        int start = client.getTickCount();
        plugin.onMenuOptionClicked(new net.runelite.api.events.MenuOptionClicked(fill));
        plugin.onMenuOptionClicked(new net.runelite.api.events.MenuOptionClicked(fill));
        assertFalse(plugin.basket.known());

        when(client.getTickCount()).thenReturn(start + 3);
        plugin.onMenuOptionClicked(new net.runelite.api.events.MenuOptionClicked(fill));
        assertTrue(plugin.basket.known());
        assertEquals(0, plugin.basket.total());
    }

    @Test
    public void onlyAnOpenBasketTakesInALogPickedUp() {
        for (boolean open : new boolean[] {true, false}) {
            plugin.basket.load("known,19669:3");
            inventory(open ? ItemID.FORESTRY_BASKET_OPEN : ItemID.FORESTRY_BASKET_CLOSED, 1, ItemID.KNIFE, 1);
            plugin.onGameTick(new GameTick());
            WorldPoint here = client.getLocalPlayer().getWorldLocation();
            net.runelite.api.MenuEntry take = mock(net.runelite.api.MenuEntry.class);
            when(take.getOption()).thenReturn("Take");
            when(take.getIdentifier()).thenReturn(ItemID.REDWOOD_LOGS);
            plugin.onMenuOptionClicked(new net.runelite.api.events.MenuOptionClicked(take));
            net.runelite.api.TileItem log = mock(net.runelite.api.TileItem.class);
            when(log.getId()).thenReturn(ItemID.REDWOOD_LOGS);
            net.runelite.api.Tile tile = mock(net.runelite.api.Tile.class);
            when(tile.getWorldLocation()).thenReturn(here);
            plugin.onItemDespawned(new net.runelite.api.events.ItemDespawned(tile, log));
            plugin.onGameTick(new GameTick());

            assertEquals(open ? 4 : 3, plugin.basket.total());
        }
    }

    /** Shortest Path adds the two together for a whistle that uses charges. */
    @Test
    public void everyWhistleHasToSaveTheSame() {
        for (int whistle : new int[] {
            ItemID.HG_QUETZALWHISTLE_BASIC, ItemID.HG_QUETZALWHISTLE_PERFECTED,
        }) {
            Map<String, Object> settings = ValeMasterPlugin.pathSettings(Map.of(whistle, 1));
            assertEquals(20, settings.get("costConsumableTeleportationItems"));
            assertEquals(0, settings.get("costQuetzalWhistle"));
        }
        assertEquals(
                20,
                ValeMasterPlugin.pathSettings(Map.of(ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE, 1))
                        .get("costQuetzalWhistle"));
    }

    @Test
    public void logsMakeWayForTheKnife() {
        int[] items = new int[56];
        for (int i = 0; i < 28; i++) {
            items[2 * i] = i == 0 ? ItemID.LOG_BASKET_CLOSED : i < 20 ? ItemID.LOBSTER : ItemID.REDWOOD_LOGS;
            items[2 * i + 1] = 1;
        }
        inventory(items);
        basketHolds("10 x Redwood logs");
        bank(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 500);
        tick();

        assertEquals(Planner.Action.BANK, plugin.step.action);
        assertTrue(plugin.junk.contains(ItemID.REDWOOD_LOGS));
        assertEquals("Bank other items to make room", panel.warning(plugin.step));
    }

    @Test
    public void spareLogsMakeWayForPremadeDecorations() {
        when(config.method()).thenReturn(ValeMasterConfig.Method.PREMADE);
        int[] items = new int[56];
        for (int i = 0; i < 28; i++) {
            items[2 * i] = i == 0 ? ItemID.LOG_BASKET_CLOSED : i == 1 ? ItemID.KNIFE : ItemID.YEW_LOGS;
            items[2 * i + 1] = 1;
        }
        inventory(items);
        basketHolds("28 x Yew logs");
        bank(ItemID.YEW_LOGS, 900, ItemID.UNSTRUNG_YEW_LONGBOW, 300);
        tick();

        assertEquals(Planner.Action.BANK, plugin.step.action);
        assertTrue(plugin.junk.contains(ItemID.YEW_LOGS));
        assertEquals("Bank other items to make room", panel.warning(plugin.step));
    }

    @Test
    public void theBankIsClosedBeforeEmptyingTheBasketIntoTheBag() {
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1, ItemID.OAK_LOGS, 1);
        basketHolds("28 x Oak logs");
        bank(ItemID.BONES, 1);
        tick();

        assertEquals(Planner.Action.EMPTY_BASKET, plugin.step.action);
        assertEquals("Close the bank", panel.headline(plugin.step));
        assertEquals("Then Empty your basket", panel.detail(plugin.step));
        assertTrue(plugin.useItems.isEmpty());

        when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
        tick();
        assertEquals("Empty your basket", panel.headline(plugin.step));
    }

    @Test
    public void theLastLogsInTheBasketStillDecideTheWood() {
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1);
        basketHolds("6 x Yew logs");
        bank(ItemID.UNSTRUNG_YEW_LONGBOW, 300, ItemID.OAK_LOGS, 23);
        tick();

        assertEquals(Tier.YEW, plugin.supplies.tier);
    }

    @Test
    public void theReasonForTheWoodFollowsWhatIsOwned() {
        inventory(ItemID.FORESTRY_BASKET_OPEN, 1, ItemID.KNIFE, 1);
        bank(ItemID.REDWOOD_LOGS, 729, ItemID.OAK_LOGS, 2488);
        tick();
        assertEquals("The best logs you own and can use.", plugin.reason);

        bank(ItemID.REDWOOD_LOGS, 3, ItemID.OAK_LOGS, 2488);
        tick();
        assertEquals("You have too few redwood supplies for 4 totems.", plugin.reason);

        when(config.logs()).thenReturn(ValeMasterConfig.LogChoice.OAK);
        tick();
        assertEquals("You picked oak in the Logs setting. Set it to Auto to use your best.", plugin.reason);
    }

    @Test
    public void theBankSwitchesToBetterLogsAndEmptiesTheOldOnes() {
        inventory(ItemID.FORESTRY_BASKET_OPEN, 1, ItemID.KNIFE, 1);
        basketHolds("28 x Oak logs");
        bank(ItemID.REDWOOD_LOGS, 729, ItemID.OAK_LOGS, 2488);
        tick();

        assertEquals(Tier.REDWOOD, plugin.supplies.tier);
        assertTrue(plugin.emptyWithButton());
        assertEquals("Empty your forestry basket", panel.headline(plugin.step));
        assertEquals("Click Empty containers", panel.detail(plugin.step));
        assertTrue(plugin.useItems.isEmpty());

        // Without the button it is done on the basket, where a forestry basket's option is called Empty or Fill.
        when(client.getVarbitValue(VarbitID.BANK_HIDEDEPOSITCONTAINERS)).thenReturn(1);
        tick();
        assertEquals("Right-click it, pick Empty or Fill", panel.detail(plugin.step));
        assertEquals(List.of("Empty", "Fill"), plugin.wantedOptions().get("Item " + ItemID.FORESTRY_BASKET_OPEN));
        net.runelite.api.MenuEntry fill = mock(net.runelite.api.MenuEntry.class);
        when(fill.getOption()).thenReturn("Fill");
        when(fill.getItemId()).thenReturn(ItemID.FORESTRY_BASKET_OPEN);
        plugin.onMenuOptionClicked(new net.runelite.api.events.MenuOptionClicked(fill));
        plugin.basket.message("You empty your basket into the bank.");
        tick();
        assertEquals(0, plugin.basket.total());

        // That Fill emptied it, so a deposit that follows did not go inside.
        plugin.onMenuOptionClicked(new net.runelite.api.events.MenuOptionClicked(fill));
        inventory(ItemID.FORESTRY_BASKET_OPEN, 1, ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 5);
        tick();
        inventory(ItemID.FORESTRY_BASKET_OPEN, 1, ItemID.KNIFE, 1);
        tick();
        assertEquals(0, plugin.basket.total());
        assertTrue(plugin.basket.known());
    }

    @Test
    public void otherLogsInTheBagAreBankedBeforeAnyGoInTheBasket() {
        inventory(ItemID.FORESTRY_BASKET_OPEN, 1, ItemID.KNIFE, 1, ItemID.OAK_LOGS, 1, ItemID.REDWOOD_LOGS, 1);
        bank(ItemID.REDWOOD_LOGS, 729, ItemID.OAK_LOGS, 2488);
        tick();

        assertEquals("Bank your other logs", panel.headline(plugin.step));
        assertTrue(plugin.junk.contains(ItemID.OAK_LOGS));
    }

    /** Emptied first, the logs would fill the same slots again and the decorations would never fit. */
    @Test
    public void withLittleRoomDecorationsAreTakenBeforeTheBasketIsEmptied() {
        when(client.getBoostedSkillLevel(Skill.FLETCHING)).thenReturn(43);
        int[] items = new int[40];
        java.util.Arrays.fill(items, 1);
        for (int i = 0; i < 20; i++) {
            items[2 * i] = i == 0 ? ItemID.KNIFE : i == 1 ? ItemID.LOG_BASKET_CLOSED : ItemID.HAMMER;
        }
        inventory(items);
        basketHolds("27 x Willow logs");
        bank(ItemID.UNSTRUNG_WILLOW_LONGBOW, 3);
        tick();
        when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
        tick();

        assertTrue(plugin.withdraw.toString(), plugin.withdraw.containsKey(ItemID.UNSTRUNG_WILLOW_LONGBOW));
        assertEquals(Planner.Action.BANK, plugin.step.action);
    }

    @Test
    public void awayFromTheBankCarriedLogsGetUsedUp() {
        bank(ItemID.REDWOOD_LOGS, 729);
        when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);
        inventory(ItemID.KNIFE, 1, ItemID.OAK_LOGS, 20);
        Player player = client.getLocalPlayer();
        when(player.getWorldLocation()).thenReturn(Site.FOUR.location);
        tick();

        assertEquals(Tier.OAK, plugin.supplies.tier);
    }

    /** The heading and every line have to fit in the two rows under the gear. */
    @Test
    public void everyReasonFitsUnderTheGear() {
        java.awt.Graphics2D graphics =
                new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB).createGraphics();
        java.awt.FontMetrics small =
                graphics.getFontMetrics(net.runelite.client.ui.FontManager.getRunescapeSmallFont());
        int heading = graphics.getFontMetrics(net.runelite.client.ui.FontManager.getRunescapeFont())
                .getAscent();
        String longest = "You picked redwood in the Logs setting. Set it to Auto to use your best.";
        int lines = BankOverlay.wrap(longest, small, BankOverlay.SPACE.width).size();
        assertTrue(lines + " lines", heading + lines * small.getHeight() <= BankOverlay.SPACE.height);
    }

    @Test
    public void carvingAnotherWoodIsNotAskedForOnceDone() {
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 1);
        standAt(Site.SEVEN.location);
        int varbit = Site.SEVEN.varbit;
        when(client.getVarbitValue(varbit)).thenReturn(3);
        when(client.getVarbitValue(varbit + 7)).thenReturn(1);
        when(client.getVarbitValue(varbit + 3)).thenReturn(11);
        when(client.getVarbitValue(varbit + 4)).thenReturn(12);
        tick();
        assertEquals("Pick Buffalo", panel.detail(plugin.step));

        when(client.getVarbitValue(varbit + 5)).thenReturn(10);
        tick();
        assertEquals(Planner.Action.BANK, plugin.step.action);
    }

    @Test
    public void runningOutOfSuppliesKeepsThePanelUp() {
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 9);
        standAt(Site.SEVEN.location);
        when(client.getVarbitValue(Site.SEVEN.varbit)).thenReturn(6);
        for (int section = 3; section <= 5; section++) {
            when(client.getVarbitValue(Site.SEVEN.varbit + section)).thenReturn(10);
        }
        tick();
        assertEquals(Planner.Action.FLETCH, plugin.step.action);

        inventory(ItemID.KNIFE, 1);
        tick();
        assertEquals(Planner.Action.FLETCH, plugin.step.action);
        assertEquals("Make 4 Redwood shields", panel.detail(plugin.step));

        tick();
        assertEquals(Planner.Action.BANK, plugin.step.action);
        assertNull(plugin.supplies);
    }

    @Test
    public void anotherWoodInTheBasketIsEmptiedIntoTheBankFirst() {
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1);
        tick();
        basketHolds("28 x Oak logs");
        when(config.logs()).thenReturn(ValeMasterConfig.LogChoice.MAPLE);
        bank(ItemID.MAPLE_LOGS, 500);

        tick();

        assertEquals(Planner.Action.EMPTY_BASKET, plugin.step.action);
        assertEquals("Click Empty containers", panel.detail(plugin.step));

        when(client.getVarbitValue(VarbitID.BANK_HIDEDEPOSITCONTAINERS)).thenReturn(1);
        tick();
        assertEquals("Right-click it, pick Empty", panel.detail(plugin.step));
    }

    @Test
    public void aFullInventoryAsksForRoom() {
        int[] junk = new int[54];
        for (int i = 0; i < junk.length; i += 2) {
            junk[i] = ItemID.BONES;
            junk[i + 1] = 1;
        }
        inventory(junk);
        bank(ItemID.MAPLE_LOGS, 500);

        tick();

        assertTrue(plugin.cramped);
        assertEquals("Bank other items to make room", panel.warning(plugin.step));
    }

    @Test
    public void awayFromTheBankOnlyPremadeAsksForItemsToo() {
        when(config.method()).thenReturn(ValeMasterConfig.Method.PREMADE);
        bank(ItemID.MAPLE_LOGS, 500, ItemID.MAPLE_SHIELD, 100);
        when(client.getWidget(InterfaceID.Bankmain.UNIVERSE)).thenReturn(null);

        tick();

        assertEquals("Get maple logs and premade items", panel.detail(plugin.step));
        assertEquals("Go to the bank", panel.headline(plugin.step));
    }

    @Test
    public void theFilterOpensEvenWithNothingToMakeATotemWith() {
        BankTagsPlugin bankTags = mock(BankTagsPlugin.class);
        when(pluginManager.getPlugins()).thenReturn(List.of(bankTags));
        when(pluginManager.isPluginEnabled(bankTags)).thenReturn(true);
        bank(ItemID.KNIFE, 1);

        plugin.onWidgetLoaded(loaded(InterfaceID.BANKMAIN));
        ArgumentCaptor<Runnable> later = ArgumentCaptor.forClass(Runnable.class);
        verify(clientThread).invokeLater(later.capture());
        later.getValue().run();

        assertNull(plugin.supplies);
        verify(layoutManager).saveLayout(any());
        verify(bankTagsService).openBankTag("valemaster", 0);
    }

    @Test
    public void collectingIsNotSuggestedWithNowhereToPutTheOfferings() {
        when(config.collectAt()).thenReturn(500);
        standAt(Site.SEVEN.location);
        when(client.getVarbitValue(Site.SEVEN.varbit + 11)).thenReturn(900);
        stocked(25, 0);
        tick();
        assertFalse(plugin.step.action == Planner.Action.COLLECT);

        stocked(24, 0);
        tick();
        assertEquals(Planner.Action.COLLECT, plugin.step.action);
    }

    @Test
    public void theVisitTimerOutlastsAnAreaLoadButNotLeavingTheValley() {
        when(client.getVarbitValue(Site.SEVEN.varbit + 10)).thenReturn(5);
        tick();
        when(client.getVarbitValue(Site.SEVEN.varbit + 10)).thenReturn(4);
        when(client.getTickCount()).thenReturn(10);
        tick();
        assertTrue(plugin.secondsLeft(Site.SEVEN) > 0);

        GameStateChanged loading = new GameStateChanged();
        loading.setGameState(GameState.LOADING);
        plugin.onGameStateChanged(loading);
        assertTrue(plugin.secondsLeft(Site.SEVEN) > 0);

        standAt(new WorldPoint(3200, 3200, 0));
        tick();
        when(client.getVarbitValue(Site.SEVEN.varbit + 10)).thenReturn(2);
        standAt(Site.SEVEN.location);
        tick();
        assertEquals(-1, plugin.secondsLeft(Site.SEVEN));
    }

    /** Seen in game: from the middle of a log balance the only way on it finds is the whistle. */
    @Test
    public void noRouteIsAskedForOnAShortcut() {
        when(config.directions()).thenReturn(ValeMasterConfig.Directions.SHORTEST_PATH);
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 25);
        standAt(new WorldPoint(1453, 3333, 0));
        when(client.getLocalPlayer().getPoseAnimation()).thenReturn(AnimationID.HUMAN_WALK_LOGBALANCE);
        tick();
        tick();
        tick();
        verify(eventBus, never()).post(any(PluginMessage.class));

        when(client.getLocalPlayer().getPoseAnimation()).thenReturn(AnimationID.HUMAN_RUNNING);
        tick();
        tick();
        verify(eventBus, atLeastOnce()).post(any(PluginMessage.class));
    }

    @Test
    public void fletchingIsNotPromptedOnAShortcut() {
        when(client.getTickCount()).thenReturn(100);
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 25);
        standAt(new WorldPoint(1430, 3345, 0));
        tick();
        standAt(new WorldPoint(1431, 3345, 0));
        tick();
        assertEquals(Planner.Cue.FLETCH_NOW, plugin.cue);

        when(client.getLocalPlayer().getPoseAnimation()).thenReturn(AnimationID.HUMAN_WALK_LOGBALANCE);
        standAt(new WorldPoint(1432, 3345, 0));
        tick();
        assertEquals(Planner.Cue.RUN, plugin.cue);

        when(client.getLocalPlayer().getPoseAnimation()).thenReturn(AnimationID.HUMAN_RUNNING);
        standAt(new WorldPoint(1433, 3345, 0));
        tick();
        assertEquals(Planner.Cue.FLETCH_NOW, plugin.cue);
    }

    @Test
    public void standingAtATotemItSaysHowManyCanStillBeFletched() {
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 25);
        standAt(Site.SEVEN.location);
        tick();

        assertEquals(Planner.Action.BUILD, plugin.step.action);
        assertEquals("Click the totem. " + plugin.step.making() + " more shields to fletch", panel.detail(plugin.step));
    }

    @Test
    public void decoratingCountsDownWhatTheTotemStillTakes() {
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 1, ItemID.REDWOOD_SHIELD, 4);
        standAt(Site.SEVEN.location);
        when(client.getVarbitValue(Site.SEVEN.varbit)).thenReturn(6);
        for (int section = 3; section <= 5; section++) {
            when(client.getVarbitValue(Site.SEVEN.varbit + section)).thenReturn(10);
        }
        when(client.getVarbitValue(Site.SEVEN.varbit + 6)).thenReturn(1);
        tick();

        assertEquals(Planner.Action.DECORATE, plugin.step.action);
        assertEquals("3 decorations left", panel.detail(plugin.step));
    }

    @Test
    public void itemNamesAreMadePlural() {
        assertEquals("Redwood hiking staves", PanelOverlay.plural("Redwood hiking staff", 2));
        assertEquals("Oak longbows (u)", PanelOverlay.plural("Oak longbow (u)", 2));
        assertEquals("Oak shield", PanelOverlay.plural("Oak shield", 1));
    }

    /** The knife, basket and a shield, with this many logs beside them. */
    private void decorating(int logs) {
        int[] items = new int[2 * (3 + logs)];
        int[] held = {ItemID.LOG_BASKET_CLOSED, ItemID.KNIFE, ItemID.REDWOOD_SHIELD};
        for (int i = 0; i < 3 + logs; i++) {
            items[2 * i] = i < 3 ? held[i] : ItemID.REDWOOD_LOGS;
            items[2 * i + 1] = 1;
        }
        inventory(items);
    }

    @Test
    public void theCountToFletchIncludesLogsStillInTheBasket() {
        decorating(3);
        basketHolds("20 x Redwood logs");
        standAt(Site.SEVEN.location);
        when(client.getVarbitValue(Site.SEVEN.varbit)).thenReturn(6);
        for (int section = 3; section <= 5; section++) {
            when(client.getVarbitValue(Site.SEVEN.varbit + section)).thenReturn(10);
        }
        when(client.getVarbitValue(Site.SEVEN.varbit + 6)).thenReturn(3);
        tick();
        assertEquals("1 decoration left. 8 more shields to fletch", panel.detail(plugin.step));

        decorating(23);
        basketHolds("0 x Redwood logs");
        tick();

        assertEquals("1 decoration left. 8 more shields to fletch", panel.detail(plugin.step));
    }

    @Test
    public void atAnUnfinishedTotemOnlyWhatItStillTakesIsAskedFor() {
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 25);
        standAt(Site.SEVEN.location);
        when(client.getVarbitValue(Site.SEVEN.varbit)).thenReturn(6);
        for (int section = 3; section <= 5; section++) {
            when(client.getVarbitValue(Site.SEVEN.varbit + section)).thenReturn(10);
        }
        when(client.getVarbitValue(Site.SEVEN.varbit + 6)).thenReturn(1);
        tick();

        assertEquals(Planner.Action.FLETCH, plugin.step.action);
        assertEquals("Make 3 Redwood shields", panel.detail(plugin.step));
    }

    @Test
    public void theRunShowsTheSameTotalAsTheBuild() {
        when(client.getTickCount()).thenReturn(100);
        inventory(
                ItemID.LOG_BASKET_CLOSED,
                1,
                ItemID.KNIFE,
                1,
                ItemID.REDWOOD_LOGS,
                1,
                ItemID.REDWOOD_LOGS,
                1,
                ItemID.REDWOOD_LOGS,
                1,
                ItemID.REDWOOD_SHIELD,
                4);
        basketHolds("20 x Redwood logs");
        standAt(new WorldPoint(1430, 3345, 0));
        tick();
        standAt(new WorldPoint(1431, 3345, 0));
        tick();

        assertEquals(Planner.Cue.FLETCH_NOW, plugin.cue);
        int total = plugin.step.making() + plugin.step.stored;
        assertTrue(plugin.step.stored > 0);
        assertEquals("Fletch now. Make " + total + " Redwood shields", panel.detail(plugin.step));
    }

    @Test
    public void waitingAtATotemShowsTheTotalIncludingTheBasket() {
        decorating(9);
        basketHolds("20 x Redwood logs");
        for (Site site : Site.values()) {
            when(client.getVarbitValue(site.varbit)).thenReturn(6);
            for (int section = 3; section <= 5; section++) {
                when(client.getVarbitValue(site.varbit + section)).thenReturn(10);
            }
            when(client.getVarbitValue(site.varbit + 6)).thenReturn(4);
        }
        standAt(Site.SEVEN.location);
        tick();

        assertEquals(Planner.Action.FLETCH, plugin.step.action);
        assertTrue(plugin.step.stored > 0);
        int total = plugin.step.making() + plugin.step.stored;
        assertEquals("Make " + total + " Redwood shields", panel.detail(plugin.step));
    }

    @Test
    public void aFullPileIsWarnedAbout() {
        inventory(ItemID.KNIFE, 1, ItemID.REDWOOD_LOGS, 25);
        standAt(Site.SEVEN.location);
        when(client.getVarbitValue(Site.SEVEN.varbit + 11)).thenReturn(15_000);
        when(config.collectAt()).thenReturn(0);
        tick();

        assertEquals("Offerings pile is full. Collect it to build here", panel.warning(plugin.step));
    }

    @Test
    public void goingToTheBankByWhistleSaysSo() {
        WorldPoint here = new WorldPoint(1346, 3319, 0);
        WorldPoint bank = new WorldPoint(1417, 3353, 0);
        standAt(here);
        tick();
        assertEquals("Open the bank", panel.warning(plugin.step));

        plugin.trailCompare.update(List.of(), bank, here);
        Object id = plugin.trailCompare.update(List.of(), bank, here).get(0).get("id");
        plugin.trailCompare.result(Map.of(
                "id", id,
                "path", List.of(here, bank),
                "transports", List.of(Map.of("origin", here, "destination", bank, "displayInfo", "Quetzal whistle"))));

        assertEquals("Whistle to Auburnvale", panel.detail(plugin.step));
        assertNull(panel.warning(plugin.step));
    }

    @Test
    public void theInfiniteWhistlesSignalIsColouredToo() {
        // its name ends in "(i)"
        inventory(ItemID.HG_QUETZALWHISTLE_PERFECTED_INFINITE, 1);
        WorldPoint here = new WorldPoint(1346, 3319, 0);
        WorldPoint bank = new WorldPoint(1417, 3353, 0);
        standAt(here);
        tick();
        plugin.trailCompare.update(List.of(), bank, here);
        Object id = plugin.trailCompare.update(List.of(), bank, here).get(0).get("id");
        plugin.trailCompare.result(Map.of(
                "id", id,
                "path", List.of(here, bank),
                "transports", List.of(Map.of("origin", here, "destination", bank, "displayInfo", "Quetzal whistle"))));
        plugin.updateUseItems();

        assertEquals(List.of("Signal"), plugin.wantedOptions().get("Perfected quetzal whistle(i)"));
    }

    private void standAt(WorldPoint point) {
        when(client.getLocalPlayer().getWorldLocation()).thenReturn(point);
    }

    private static WidgetLoaded loaded(int group) {
        WidgetLoaded event = new WidgetLoaded();
        event.setGroupId(group);
        return event;
    }
}
