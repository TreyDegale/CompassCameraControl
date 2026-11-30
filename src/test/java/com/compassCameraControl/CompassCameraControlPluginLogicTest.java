package com.compassCameraControl;

import java.awt.event.KeyEvent;
import java.util.function.Consumer;
import net.runelite.api.Client;
import net.runelite.api.HashTable;
import net.runelite.api.KeyCode;
import net.runelite.api.Menu;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.Player;
import net.runelite.api.SoundEffectID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.WidgetNode;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.WidgetClosed;
import net.runelite.api.events.WidgetLoaded;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.client.config.Keybind;
import net.runelite.client.input.KeyListener;
import net.runelite.client.input.KeyManager;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the plugin's camera logic. The RuneLite client is mocked with a
 * small fake camera (current yaw + yaw target), and behaviour is exercised only
 * through the plugin's public entry points: compass menu entries, the compass
 * click handler, the registered key listener and the widget events.
 */
@RunWith(MockitoJUnitRunner.Silent.class)
public class CompassCameraControlPluginLogicTest
{
	private static final int N = 0;
	private static final int W = 4096;
	private static final int S = 8192;
	private static final int E = 12288;

	@Mock
	private Client client;

	// Real default config values unless a test overrides them
	@Mock(answer = Answers.CALLS_REAL_METHODS)
	private CompassCameraControlConfig config;

	@Mock
	private KeyManager keyManager;

	@InjectMocks
	private CompassCameraControlPlugin plugin;

	private int currentYaw;
	private int yawTarget;
	private KeyListener keyListener;

	@Before
	public void setUp() throws Exception
	{
		when(client.getCameraYaw()).thenAnswer(i -> currentYaw);
		when(client.getCameraYawTarget()).thenAnswer(i -> yawTarget);
		doAnswer(i ->
		{
			yawTarget = i.getArgument(0);
			return null;
		}).when(client).setCameraYawTarget(anyInt());

		plugin.startUp();
		ArgumentCaptor<KeyListener> captor = ArgumentCaptor.forClass(KeyListener.class);
		verify(keyManager).registerKeyListener(captor.capture());
		keyListener = captor.getValue();
	}

	// ---------------------------------------------------------------- helpers

	/** Camera is at rest at the given yaw. */
	private void cameraAt(int yaw)
	{
		currentYaw = yaw;
		yawTarget = yaw;
	}

	/** Camera finishes rotating to its target. */
	private void settle()
	{
		currentYaw = yawTarget;
	}

	private void compassClick(String option)
	{
		MenuEntry entry = mock(MenuEntry.class);
		when(entry.getOption()).thenReturn(option);
		plugin.onCompassAction(entry);
	}

	private void cycleClick()
	{
		compassClick("Cycle Cardinal");
		settle();
	}

	private void holdShift(boolean held)
	{
		when(client.isKeyPressed(KeyCode.KC_SHIFT)).thenReturn(held);
	}

	private void holdCtrl(boolean held)
	{
		when(client.isKeyPressed(KeyCode.KC_CONTROL)).thenReturn(held);
	}

	/** Fires "Look North" being added to the menu; returns the plugin's entry, or null if none was added. */
	private MenuEntry lookNorthAdded()
	{
		Menu menu = mock(Menu.class);
		MenuEntry created = mock(MenuEntry.class, Answers.RETURNS_SELF);
		lenient().when(client.getMenu()).thenReturn(menu);
		lenient().when(menu.createMenuEntry(anyInt())).thenReturn(created);

		MenuEntry lookNorth = mock(MenuEntry.class);
		when(lookNorth.getOption()).thenReturn("Look North");
		plugin.onMenuEntryAdded(new MenuEntryAdded(lookNorth));

		try
		{
			verify(menu).createMenuEntry(-1);
		}
		catch (AssertionError notCreated)
		{
			return null;
		}
		return created;
	}

	private String addedOption()
	{
		MenuEntry created = lookNorthAdded();
		assertNotNull("expected a compass menu entry to be added", created);
		ArgumentCaptor<String> option = ArgumentCaptor.forClass(String.class);
		verify(created).setOption(option.capture());
		return option.getValue();
	}

	private Keybind bindKey(int keyCode)
	{
		return new Keybind(keyCode, 0);
	}

	private KeyEvent press(int keyCode)
	{
		KeyEvent event = mock(KeyEvent.class);
		when(event.getID()).thenReturn(KeyEvent.KEY_PRESSED);
		when(event.getKeyCode()).thenReturn(keyCode);
		when(event.getExtendedKeyCode()).thenReturn(keyCode);
		when(event.getModifiersEx()).thenReturn(0);
		keyListener.keyPressed(event);
		return event;
	}

	private void cycleOrder(String order)
	{
		doReturn(order).when(config).cycleOrder();
	}

	/** Makes the chatbox look normal (visible, no dialogue options) for interface-suppression tests. */
	private void chatboxVisible()
	{
		Widget visible = mock(Widget.class);
		when(visible.isSelfHidden()).thenReturn(false);
		when(client.getWidget(InterfaceID.Chatbox.MES_LAYER_HIDE)).thenReturn(visible);
		when(client.getWidget(InterfaceID.Chatbox.CHATDISPLAY)).thenReturn(visible);
	}

	// ------------------------------------------------- cycle (compass click)

	@Test
	public void cycleFollowsDefaultOrderNorthSouthEastWest()
	{
		cameraAt(N);
		cycleClick();
		assertEquals(S, yawTarget);
		cycleClick();
		assertEquals(E, yawTarget);
		cycleClick();
		assertEquals(W, yawTarget);
		cycleClick();
		assertEquals(N, yawTarget);
	}

	@Test
	public void cycleFromOffCardinalSnapsToClosestInsteadOfNorth()
	{
		// Between South and West, closer to West
		cameraAt(5000);
		cycleClick();
		assertEquals(W, yawTarget);

		// The cycle then continues from West
		cycleClick();
		assertEquals(N, yawTarget);
	}

	@Test
	public void cycleFromOffCardinalCloserToSouthSnapsSouth()
	{
		cameraAt(7000);
		cycleClick();
		assertEquals(S, yawTarget);
		cycleClick();
		assertEquals(E, yawTarget);
	}

	@Test
	public void cycleSnapWrapsAroundNorth()
	{
		// Just short of a full turn is closest to North, not East
		cameraAt(16000);
		cycleClick();
		assertEquals(N, yawTarget);
	}

	@Test
	public void reverseCycleFromOffCardinalAlsoSnapsToClosest()
	{
		doReturn(ShiftMode.ONSHIFT_REVERSE).when(config).shiftClickMode();
		holdShift(true);
		// Closer to South; previously a reverse cycle restarted at the last direction (West)
		cameraAt(7000);
		compassClick("Reverse Cycle");
		assertEquals(S, yawTarget);
	}

	@Test
	public void reverseCycleGoesBackwardsThroughOrder()
	{
		doReturn(ShiftMode.ONSHIFT_REVERSE).when(config).shiftClickMode();
		holdShift(true);
		cameraAt(N);
		compassClick("Reverse Cycle");
		assertEquals(W, yawTarget);
		settle();
		compassClick("Reverse Cycle");
		assertEquals(E, yawTarget);
	}

	@Test
	public void ctrlReverseModifierReversesCycle()
	{
		doReturn(CtrlClickMode.ONCONTROL_REVERSE).when(config).ctrlClickMode();
		holdCtrl(true);
		cameraAt(S);
		compassClick("Cycle Cardinal");
		assertEquals(N, yawTarget);
	}

	@Test
	public void compassClickPlaysSound()
	{
		cameraAt(N);
		compassClick("Cycle Cardinal");
		verify(client).playSoundEffect(SoundEffectID.UI_BOOP);
	}

	// ------------------------------------------------------------ cycle order

	@Test
	public void customCycleOrderIsFollowed()
	{
		cycleOrder("N,S");
		cameraAt(N);
		cycleClick();
		assertEquals(S, yawTarget);
		cycleClick();
		assertEquals(N, yawTarget);
	}

	@Test
	public void customCycleOrderSnapsOnlyToAllowedDirections()
	{
		cycleOrder("N,S");
		// Closest cardinal overall is West, but only North/South are allowed
		cameraAt(4000);
		cycleClick();
		assertEquals(N, yawTarget);

		cameraAt(9000);
		cycleClick();
		assertEquals(S, yawTarget);
	}

	@Test
	public void cycleOrderIsCaseInsensitiveAndIgnoresDuplicatesAndJunk()
	{
		// Parses to E, W, S
		cycleOrder("e - w, x, s, e");
		cameraAt(E);
		cycleClick();
		assertEquals(W, yawTarget);
		cycleClick();
		assertEquals(S, yawTarget);
		cycleClick();
		assertEquals(E, yawTarget);
	}

	@Test
	public void invalidCycleOrderFallsBackToDefault()
	{
		cycleOrder("xyz");
		cameraAt(N);
		cycleClick();
		assertEquals(S, yawTarget);
	}

	@Test
	public void singleDirectionCycleOrderStaysOnThatDirection()
	{
		cycleOrder("E");
		cameraAt(E);
		cycleClick();
		assertEquals(E, yawTarget);
	}

	// ----------------------------------------------------------- snap modes

	@Test
	public void snapCardinalSnapsToClosestOfAllFour()
	{
		cameraAt(11000);
		compassClick("Snap Cardinal");
		assertEquals(E, yawTarget);

		cameraAt(2000);
		compassClick("Snap Cardinal");
		assertEquals(N, yawTarget);
	}

	@Test
	public void snapCardinalIgnoresCustomCycleOrder()
	{
		cycleOrder("N,S");
		cameraAt(4000);
		compassClick("Snap Cardinal");
		assertEquals(W, yawTarget);
	}

	@Test
	public void snapFacingMatchesPlayerOrientation()
	{
		Player player = mock(Player.class);
		when(client.getLocalPlayer()).thenReturn(player);

		// Player orientation (0-2047): 0 = south, 512 = west, 1024 = north, 1536 = east
		int[][] cases = { {0, S}, {512, W}, {1024, N}, {1536, E} };
		for (int[] c : cases)
		{
			when(player.getOrientation()).thenReturn(c[0]);
			cameraAt(N);
			compassClick("Snap Facing");
			assertEquals("orientation " + c[0], c[1], yawTarget);
		}
	}

	@Test
	public void snapFacingDoesNothingWithoutPlayer()
	{
		when(client.getLocalPlayer()).thenReturn(null);
		cameraAt(N);
		compassClick("Snap Facing");
		verify(client, never()).setCameraYawTarget(anyInt());
	}

	// -------------------------------------------------------- snap then cycle

	@Test
	public void snapThenCycleFirstClickSnapsToClosestAllowed()
	{
		cycleOrder("N,S");
		cameraAt(9000);
		compassClick("Snap Then Cycle");
		assertEquals(S, yawTarget);
	}

	@Test
	public void snapThenCycleFirstClickOnCardinalDoesNotCycle()
	{
		// No recent click, so even on an allowed direction the click only re-snaps
		cameraAt(S);
		compassClick("Snap Then Cycle");
		assertEquals(S, yawTarget);
	}

	@Test
	public void snapThenCycleQuickSecondClickCycles()
	{
		cameraAt(9000);
		compassClick("Snap Then Cycle");
		assertEquals(S, yawTarget);
		settle();
		compassClick("Snap Then Cycle");
		assertEquals(E, yawTarget);
	}

	@Test
	public void snapThenReverseCycleQuickSecondClickCyclesBackwards()
	{
		doReturn(ShiftMode.ONSHIFT_REVERSE).when(config).shiftClickMode();
		holdShift(true);
		cameraAt(9000);
		compassClick("Snap Then Reverse Cycle");
		assertEquals(S, yawTarget);
		settle();
		compassClick("Snap Then Reverse Cycle");
		assertEquals(N, yawTarget);
	}

	// ------------------------------------------------- compass menu entries

	@Test
	public void menuEntryUsesModeOption()
	{
		assertEquals("Cycle Cardinal", addedOption());

		doReturn(ControlMode.SNAP_TO_CLOSEST).when(config).controlMode();
		assertEquals("Snap Cardinal", addedOption());

		doReturn(ControlMode.SNAP_TO_FACING).when(config).controlMode();
		assertEquals("Snap Facing", addedOption());

		doReturn(ControlMode.SNAP_THEN_CYCLE).when(config).controlMode();
		assertEquals("Snap Then Cycle", addedOption());
	}

	@Test
	public void menuEntryIsHighPriorityAndWiredToCompassAction()
	{
		MenuEntry created = lookNorthAdded();
		assertNotNull(created);
		verify(created).setType(MenuAction.RUNELITE_HIGH_PRIORITY);

		@SuppressWarnings("unchecked")
		ArgumentCaptor<Consumer<MenuEntry>> onClick = ArgumentCaptor.forClass(Consumer.class);
		verify(created).onClick(onClick.capture());

		// Clicking the entry runs the cycle
		when(created.getOption()).thenReturn("Cycle Cardinal");
		cameraAt(N);
		onClick.getValue().accept(created);
		assertEquals(S, yawTarget);
	}

	@Test
	public void menuEntryShowsReverseOptionsWhileReverseModifierHeld()
	{
		doReturn(ShiftMode.ONSHIFT_REVERSE).when(config).shiftClickMode();
		holdShift(true);
		assertEquals("Reverse Cycle", addedOption());

		doReturn(ControlMode.SNAP_THEN_CYCLE).when(config).controlMode();
		assertEquals("Snap Then Reverse Cycle", addedOption());
	}

	@Test
	public void otherMenuEntriesAreIgnored()
	{
		MenuEntry other = mock(MenuEntry.class);
		when(other.getOption()).thenReturn("Walk here");
		plugin.onMenuEntryAdded(new MenuEntryAdded(other));
		verify(client, never()).getMenu();
	}

	@Test
	public void onShiftRequiresShift()
	{
		doReturn(ShiftMode.ONSHIFT).when(config).shiftClickMode();
		holdShift(false);
		assertEquals(null, lookNorthAdded());
		holdShift(true);
		assertNotNull(lookNorthAdded());
	}

	@Test
	public void offShiftBlocksWhileShiftHeld()
	{
		doReturn(ShiftMode.OFFSHIFT).when(config).shiftClickMode();
		holdShift(true);
		assertEquals(null, lookNorthAdded());
		holdShift(false);
		assertNotNull(lookNorthAdded());
	}

	@Test
	public void onCtrlRequiresCtrl()
	{
		doReturn(CtrlClickMode.ONCONTROL).when(config).ctrlClickMode();
		holdCtrl(false);
		assertEquals(null, lookNorthAdded());
		holdCtrl(true);
		assertNotNull(lookNorthAdded());
	}

	@Test
	public void offCtrlBlocksWhileCtrlHeld()
	{
		doReturn(CtrlClickMode.OFFCONTROL).when(config).ctrlClickMode();
		holdCtrl(true);
		assertEquals(null, lookNorthAdded());
		holdCtrl(false);
		assertNotNull(lookNorthAdded());
	}

	@Test
	public void shiftAndCtrlConditionsMustBothBeMet()
	{
		doReturn(ShiftMode.ONSHIFT).when(config).shiftClickMode();
		doReturn(CtrlClickMode.ONCONTROL).when(config).ctrlClickMode();
		holdShift(true);
		holdCtrl(false);
		assertEquals(null, lookNorthAdded());
		holdCtrl(true);
		assertNotNull(lookNorthAdded());
	}

	// ------------------------------------------------------------ keybindings

	@Test
	public void unboundKeysDoNothingAndAreNotConsumed()
	{
		cameraAt(N);
		KeyEvent event = press(KeyEvent.VK_F1);
		verify(client, never()).setCameraYawTarget(anyInt());
		verify(event, never()).consume();
	}

	@Test
	public void lookDirectionKeysSetCameraAndConsumeKey()
	{
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookNorthKey();
		doReturn(bindKey(KeyEvent.VK_2)).when(config).lookSouthKey();
		doReturn(bindKey(KeyEvent.VK_3)).when(config).lookEastKey();
		doReturn(bindKey(KeyEvent.VK_4)).when(config).lookWestKey();
		cameraAt(5000);

		verify(press(KeyEvent.VK_2)).consume();
		assertEquals(S, yawTarget);
		press(KeyEvent.VK_3);
		assertEquals(E, yawTarget);
		press(KeyEvent.VK_4);
		assertEquals(W, yawTarget);
		press(KeyEvent.VK_1);
		assertEquals(N, yawTarget);
	}

	@Test
	public void cycleKeysCycleAndSnapFromOffCardinal()
	{
		doReturn(bindKey(KeyEvent.VK_C)).when(config).cycleCardinalKey();
		doReturn(bindKey(KeyEvent.VK_R)).when(config).reverseCycleKey();

		cameraAt(N);
		press(KeyEvent.VK_C);
		assertEquals(S, yawTarget);

		cameraAt(N);
		press(KeyEvent.VK_R);
		assertEquals(W, yawTarget);

		cameraAt(5000);
		press(KeyEvent.VK_C);
		assertEquals(W, yawTarget);
	}

	@Test
	public void snapKeys()
	{
		doReturn(bindKey(KeyEvent.VK_S)).when(config).snapCloseKey();
		doReturn(bindKey(KeyEvent.VK_F)).when(config).snapFacingKey();
		Player player = mock(Player.class);
		when(client.getLocalPlayer()).thenReturn(player);
		when(player.getOrientation()).thenReturn(1536);

		cameraAt(11000);
		press(KeyEvent.VK_S);
		assertEquals(E, yawTarget);

		cameraAt(N);
		press(KeyEvent.VK_F);
		assertEquals(E, yawTarget);
	}

	@Test
	public void snapThenCycleKeys()
	{
		doReturn(bindKey(KeyEvent.VK_T)).when(config).snapThenCycleKey();
		doReturn(bindKey(KeyEvent.VK_Y)).when(config).snapThenReverseCycleKey();

		cameraAt(9000);
		press(KeyEvent.VK_T);
		assertEquals(S, yawTarget);
		settle();
		press(KeyEvent.VK_T);
		assertEquals(E, yawTarget);
		settle();
		press(KeyEvent.VK_Y);
		assertEquals(S, yawTarget);
	}

	@Test
	public void rotateKeysUseConfiguredDegrees()
	{
		doReturn(bindKey(KeyEvent.VK_RIGHT)).when(config).rotateClockwiseKey();
		doReturn(bindKey(KeyEvent.VK_LEFT)).when(config).rotateCounterclockwiseKey();

		// Default 90 degrees
		cameraAt(N);
		press(KeyEvent.VK_RIGHT);
		assertEquals(4096, yawTarget);

		cameraAt(N);
		press(KeyEvent.VK_LEFT);
		assertEquals(12288, yawTarget);

		doReturn(45).when(config).rotateDegree();
		cameraAt(1000);
		press(KeyEvent.VK_RIGHT);
		assertEquals(3048, yawTarget);
	}

	@Test
	public void rotationWrapsIntoCameraRange()
	{
		doReturn(bindKey(KeyEvent.VK_RIGHT)).when(config).rotateClockwiseKey();
		doReturn(bindKey(KeyEvent.VK_LEFT)).when(config).rotateCounterclockwiseKey();

		cameraAt(15000);
		press(KeyEvent.VK_RIGHT);
		assertEquals((15000 + 4096) - 16384, yawTarget);

		cameraAt(1000);
		press(KeyEvent.VK_LEFT);
		assertEquals(1000 - 4096 + 16384, yawTarget);
	}

	@Test
	public void rotate180AlwaysUsesHalfTurn()
	{
		doReturn(bindKey(KeyEvent.VK_B)).when(config).rotateFlipKey();
		doReturn(30).when(config).rotateDegree();

		cameraAt(1000);
		press(KeyEvent.VK_B);
		assertEquals(1000 + 8192, yawTarget);
	}

	@Test
	public void rotateAfterSnapSnapsBeforeRotating()
	{
		doReturn(bindKey(KeyEvent.VK_RIGHT)).when(config).rotateClockwiseKey();
		doReturn(true).when(config).rotateAfterSnap();

		cameraAt(1000);
		press(KeyEvent.VK_RIGHT);
		assertEquals(N + 4096, yawTarget);
	}

	// --------------------------------------------------- keybind suppression

	@Test
	public void chatSuppressionOffByDefault()
	{
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		when(client.getVarcStrValue(VarClientID.CHATINPUT)).thenReturn("typing");
		cameraAt(N);
		press(KeyEvent.VK_1);
		assertEquals(S, yawTarget);
	}

	@Test
	public void chatSuppressionBlocksKeysWhileTyping()
	{
		doReturn(true).when(config).deprioritizeInChat();
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		when(client.getVarcStrValue(VarClientID.CHATINPUT)).thenReturn("typing");
		cameraAt(N);

		KeyEvent event = press(KeyEvent.VK_1);
		verify(client, never()).setCameraYawTarget(anyInt());
		verify(event, never()).consume();
	}

	@Test
	public void chatSuppressionBlocksKeysWhileChatInputModeActive()
	{
		doReturn(true).when(config).deprioritizeInChat();
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		when(client.getVarcIntValue(VarClientID.MESLAYERMODE)).thenReturn(7);
		cameraAt(N);

		press(KeyEvent.VK_1);
		verify(client, never()).setCameraYawTarget(anyInt());
	}

	@Test
	public void chatSuppressionBlocksKeysWhileChatCaretShown()
	{
		doReturn(true).when(config).deprioritizeInChat();
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		Widget input = mock(Widget.class);
		when(input.isSelfHidden()).thenReturn(false);
		when(input.getText()).thenReturn("Player: *");
		when(client.getWidget(InterfaceID.Chatbox.INPUT)).thenReturn(input);
		cameraAt(N);

		press(KeyEvent.VK_1);
		verify(client, never()).setCameraYawTarget(anyInt());
	}

	@Test
	public void chatSuppressionAllowsKeysWhenChatIdle()
	{
		doReturn(true).when(config).deprioritizeInChat();
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		cameraAt(N);

		press(KeyEvent.VK_1);
		assertEquals(S, yawTarget);
	}

	@Test
	public void interfaceSuppressionAllowsKeysWhenNothingOpen()
	{
		doReturn(true).when(config).deprioritizeInInterfaces();
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		chatboxVisible();
		cameraAt(N);

		press(KeyEvent.VK_1);
		assertEquals(S, yawTarget);
	}

	@Test
	public void interfaceSuppressionBlocksKeysWhileInputFieldFocused()
	{
		doReturn(true).when(config).deprioritizeInInterfaces();
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		chatboxVisible();
		when(client.getFocusedInputFieldWidget()).thenReturn(mock(Widget.class));
		cameraAt(N);

		press(KeyEvent.VK_1);
		verify(client, never()).setCameraYawTarget(anyInt());
	}

	@Test
	public void interfaceSuppressionBlocksKeysWhileDialogueOptionsShown()
	{
		doReturn(true).when(config).deprioritizeInInterfaces();
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		chatboxVisible();
		Widget options = mock(Widget.class);
		when(options.isSelfHidden()).thenReturn(false);
		when(client.getWidget(InterfaceID.Chatmenu.OPTIONS)).thenReturn(options);
		cameraAt(N);

		press(KeyEvent.VK_1);
		verify(client, never()).setCameraYawTarget(anyInt());
	}

	@Test
	public void interfaceSuppressionTracksTopLevelInterfaceOpenAndClose()
	{
		doReturn(true).when(config).deprioritizeInInterfaces();
		doReturn(bindKey(KeyEvent.VK_1)).when(config).lookSouthKey();
		chatboxVisible();

		@SuppressWarnings("unchecked")
		HashTable<WidgetNode> table = mock(HashTable.class);
		when(client.getComponentTable()).thenReturn(table);
		WidgetNode bank = mock(WidgetNode.class);
		when(bank.getId()).thenReturn(12);
		when(table.get(anyLong())).thenReturn(null);
		when(table.get(InterfaceID.Toplevel.MAINMODAL)).thenReturn(bank);

		// Interface opens: keys blocked
		plugin.onWidgetLoaded(new WidgetLoaded());
		cameraAt(N);
		press(KeyEvent.VK_1);
		verify(client, never()).setCameraYawTarget(anyInt());

		// The only open interface is unloaded: keys work again
		plugin.onWidgetClosed(new WidgetClosed(12, 0, true));
		press(KeyEvent.VK_1);
		assertEquals(S, yawTarget);
	}

	// ------------------------------------------ quick clicks while rotating

	/** Camera has turned part of the way towards its target, but not arrived yet. */
	private void midRotation(int yaw)
	{
		currentYaw = yaw;
	}

	@Test
	public void quickCycleClicksWhileRotatingKeepAdvancing()
	{
		cameraAt(N);
		compassClick("Cycle Cardinal");
		assertEquals(S, yawTarget);

		// Clicked again before the camera reaches South
		midRotation(3000);
		compassClick("Cycle Cardinal");
		assertEquals(E, yawTarget);

		midRotation(10000);
		compassClick("Cycle Cardinal");
		assertEquals(W, yawTarget);

		midRotation(11000);
		compassClick("Cycle Cardinal");
		assertEquals(N, yawTarget);
	}

	@Test
	public void quickReverseCycleClicksWhileRotatingKeepAdvancing()
	{
		doReturn(ShiftMode.ONSHIFT_REVERSE).when(config).shiftClickMode();
		holdShift(true);
		cameraAt(N);
		compassClick("Reverse Cycle");
		assertEquals(W, yawTarget);

		midRotation(2000);
		compassClick("Reverse Cycle");
		assertEquals(E, yawTarget);
	}

	@Test
	public void quickClickAfterOffCardinalSnapContinuesCycle()
	{
		cameraAt(5000);
		compassClick("Cycle Cardinal");
		assertEquals(W, yawTarget);

		// Still turning towards West
		midRotation(4500);
		compassClick("Cycle Cardinal");
		assertEquals(N, yawTarget);
	}

	@Test
	public void quickSnapThenCycleClicksWhileRotatingKeepAdvancing()
	{
		cameraAt(9000);
		compassClick("Snap Then Cycle");
		assertEquals(S, yawTarget);

		// Snap is still turning to South, quick click cycles on
		midRotation(8700);
		compassClick("Snap Then Cycle");
		assertEquals(E, yawTarget);

		midRotation(9500);
		compassClick("Snap Then Cycle");
		assertEquals(W, yawTarget);
	}

	@Test
	public void quickCycleKeyPressesWhileRotatingKeepAdvancing()
	{
		doReturn(bindKey(KeyEvent.VK_C)).when(config).cycleCardinalKey();
		cameraAt(N);
		press(KeyEvent.VK_C);
		midRotation(3000);
		press(KeyEvent.VK_C);
		assertEquals(E, yawTarget);
	}

	@Test
	public void cycleUsesYawTargetWrappedIntoCameraRange()
	{
		// Defensive: a target reported outside 0-16383 is treated as the same direction
		currentYaw = S;
		yawTarget = S + 16384;
		compassClick("Cycle Cardinal");
		assertEquals(E, yawTarget);
	}

	// ---------------------------------------------------------------- lifecycle

	@Test
	public void shutDownUnregistersKeyListener() throws Exception
	{
		plugin.shutDown();
		verify(keyManager).unregisterKeyListener(keyListener);
	}
}
