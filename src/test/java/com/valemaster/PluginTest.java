package com.valemaster;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.google.inject.Guice;
import java.util.List;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GameTick;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.game.ItemManager;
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
    private static final Map<Integer, String> NAMES =
            Map.of(ItemID.LOG_BASKET_CLOSED, "Log basket", ItemID.KNIFE, "Knife");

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
        when(config.shortestPath()).thenReturn(false);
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
    }

    @Test
    public void theBasketIsLeftAloneWhenEverythingFitsInTheBag() {
        when(config.method()).thenReturn(ValeMasterConfig.Method.PREMADE);
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1, ItemID.HG_QUETZALWHISTLE_PERFECTED, 1);
        basketHolds("0 x Maple logs");
        bank(ItemID.MAPLE_LOGS, 500, ItemID.MAPLE_SHIELD, 20);

        tick();

        assertEquals(Planner.Action.BANK, plugin.step.action);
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
    public void anotherWoodInTheBasketIsEmptiedIntoTheBankFirst() {
        inventory(ItemID.LOG_BASKET_CLOSED, 1, ItemID.KNIFE, 1);
        tick();
        basketHolds("28 x Oak logs");
        when(config.logs()).thenReturn(ValeMasterConfig.LogChoice.MAPLE);
        bank(ItemID.MAPLE_LOGS, 500);

        tick();

        assertEquals(Planner.Action.EMPTY_BASKET, plugin.step.action);
        assertEquals("It holds another wood", panel.detail(plugin.step));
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

    private static WidgetLoaded loaded(int group) {
        WidgetLoaded event = new WidgetLoaded();
        event.setGroupId(group);
        return event;
    }
}
