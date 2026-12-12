package statshud.test;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import statshud.Locks;
import statshud.mixin.AbstractContainerScreenAccessor;

/**
 * Locks items with the real Lock button, then checks every rule against the
 * server's copy of the inventory:
 * - locked items move freely inside the inventory and stay locked,
 * - they can't be dropped (Q, clicking outside the window) or put into a chest
 *   (click, shift-click, drag, number keys),
 * - locks survive leaving and rejoining, and the item being gone for a while,
 * - Unlock works.
 */
public class LockTest implements FabricClientGameTest {
	private static final int SWORD = 0; // hotbar slot 1
	private static final int DIRT = 1; // hotbar slot 2, never locked
	private static final int APPLES = 9; // first main inventory slot

	@Override
	public void runTest(ClientGameTestContext context) {
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save = world.getWorldSave();
			context.waitTicks(40);
			world.getServer().runCommand("gamemode survival @p");
			world.getServer().runCommand("item replace entity @p hotbar.0 with diamond_sword[custom_name='Test Blade']");
			world.getServer().runCommand("item replace entity @p hotbar.1 with dirt 16");
			world.getServer().runCommand("item replace entity @p inventory.0 with golden_apple 5");
			world.getServer().runCommand("execute at @p run setblock ~2 ~ ~ chest");
			context.waitTicks(20);

			// ---- Lock the sword and the apples with the real buttons ----
			context.getInput().pressKey(InputConstants.KEY_E);
			context.waitForScreen(InventoryScreen.class);
			context.waitTicks(5);
			int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
			int[] lockButton = context.computeOnClient(mc -> {
				var s = (AbstractContainerScreenAccessor) mc.gui.screen();
				return new int[] {s.statshud$getLeftPos() + s.statshud$getImageWidth() - 68, s.statshud$getTopPos() - 10};
			});
			int[] unlockButton = {lockButton[0] + 46, lockButton[1]};
			mouseClick(context, scale, lockButton);
			mouseClick(context, scale, slotPos(context, SWORD));
			mouseClick(context, scale, slotPos(context, APPLES));
			mouseClick(context, scale, lockButton);
			check("Lock button locks the sword and apples",
					context.computeOnClient(mc -> Locks.isLocked(SWORD) && Locks.isLocked(APPLES)), "");
			context.takeScreenshot("locked-items");

			// ---- Moving inside the inventory is allowed, and the lock follows the item ----
			click(context, APPLES, 0, ContainerInput.PICKUP);
			click(context, 20, 0, ContainerInput.PICKUP);
			server(context, world, "apples can be moved to another inventory slot", 20, "minecraft:golden_apple", 5);
			check("the moved apples are still locked", context.computeOnClient(mc -> Locks.isLocked(20)), "");
			click(context, 20, 0, ContainerInput.QUICK_MOVE);
			server(context, world, "shift-click inside the inventory moves them to the hotbar", 2, "minecraft:golden_apple", 5);
			context.takeScreenshot("moved-locked-items");

			// ---- Dropping is blocked ----
			hover(context, scale, slotPos(context, 2));
			context.getInput().pressKey(InputConstants.KEY_Q);
			context.waitTicks(5);
			click(context, 2, 0, ContainerInput.PICKUP); // pick the apples up...
			clickId(context, AbstractContainerMenu.SLOT_CLICKED_OUTSIDE, 0, ContainerInput.PICKUP); // ...and click outside
			click(context, 2, 0, ContainerInput.PICKUP); // put them back
			server(context, world, "Q and clicking outside the window don't drop them", 2, "minecraft:golden_apple", 5);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);

			context.runOnClient(mc -> mc.player.getInventory().setSelectedSlot(SWORD));
			context.waitTicks(3);
			context.getInput().pressKey(InputConstants.KEY_Q);
			context.waitTicks(5);
			server(context, world, "Q in the world doesn't drop the held sword", SWORD, "minecraft:diamond_sword", 1);
			context.takeScreenshot("hotbar-locked");

			// F (swap to offhand) only moves it inside the inventory, so it's allowed.
			context.getInput().pressKey(InputConstants.KEY_F);
			context.waitTicks(5);
			server(context, world, "F moves the locked sword to the offhand", 40, "minecraft:diamond_sword", 1);
			context.getInput().pressKey(InputConstants.KEY_F);
			context.waitTicks(5);
			server(context, world, "F moves it back", SWORD, "minecraft:diamond_sword", 1);

			// ---- Putting into a chest is blocked ----
			world.getServer().runOnServer(server -> {
				var player = server.getPlayerList().getPlayers().get(0);
				BlockPos pos = player.blockPosition().offset(2, 0, 0);
				player.openMenu((MenuProvider) (ChestBlockEntity) player.level().getBlockEntity(pos));
			});
			context.waitForScreen(ContainerScreen.class);
			context.waitTicks(5);
			click(context, 2, 0, ContainerInput.QUICK_MOVE); // shift-click apples
			click(context, 2, 0, ContainerInput.PICKUP); // pick apples up...
			clickId(context, 0, 0, ContainerInput.PICKUP); // ...and click the first chest slot
			click(context, 2, 0, ContainerInput.PICKUP); // put them back
			clickId(context, 1, SWORD, ContainerInput.SWAP); // number key 1 over a chest slot
			click(context, DIRT, 0, ContainerInput.QUICK_MOVE); // control: unlocked dirt may go in
			context.takeScreenshot("chest-attempts");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(10);
			String chest = world.getServer().computeOnServer(server -> {
				var player = server.getPlayerList().getPlayers().get(0);
				var be = (ChestBlockEntity) player.level().getBlockEntity(player.blockPosition().offset(2, 0, 0));
				StringBuilder b = new StringBuilder();
				for (int i = 0; i < be.getContainerSize(); i++) {
					if (!be.getItem(i).isEmpty()) {
						b.append(BuiltInRegistries.ITEM.getKey(be.getItem(i).getItem())).append(" x").append(be.getItem(i).getCount())
								.append(";");
					}
				}
				return b.toString();
			});
			check("only the unlocked dirt went into the chest", chest.equals("minecraft:dirt x16;"), chest);
			server(context, world, "sword still in the inventory", SWORD, "minecraft:diamond_sword", 1);
			server(context, world, "apples still in the inventory", 2, "minecraft:golden_apple", 5);

			// The item being gone for a while (e.g. a lobby with a different inventory) must not unlock it.
			world.getServer().runCommand("clear @p golden_apple");
			context.waitTicks(140);
			world.getServer().runCommand("item replace entity @p hotbar.2 with golden_apple 5");
			context.waitTicks(10);
			check("apples are still locked after being gone for 7 seconds", context.computeOnClient(mc -> Locks.isLocked(2)), "");
		}

		// ---- Leave and rejoin ----
		try (TestSingleplayerContext world = save.open()) {
			context.waitTicks(60);
			check("after leaving and rejoining, the sword and apples are still locked",
					context.computeOnClient(mc -> Locks.isLocked(SWORD) && Locks.isLocked(2)), "");

			// ---- Unlock the apples with the real button, then they can be dropped ----
			context.getInput().pressKey(InputConstants.KEY_E);
			context.waitForScreen(InventoryScreen.class);
			context.waitTicks(5);
			int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
			int[] unlockButton = context.computeOnClient(mc -> {
				var s = (AbstractContainerScreenAccessor) mc.gui.screen();
				return new int[] {s.statshud$getLeftPos() + s.statshud$getImageWidth() - 22, s.statshud$getTopPos() - 10};
			});
			mouseClick(context, scale, unlockButton);
			mouseClick(context, scale, slotPos(context, 2));
			mouseClick(context, scale, unlockButton);
			click(context, 2, 0, ContainerInput.THROW);
			server(context, world, "unlocked apples can be dropped again", 2, "minecraft:golden_apple", 4);
			check("the sword is still locked", context.computeOnClient(mc -> Locks.isLocked(SWORD)), "");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
		}
	}

	// ---- helpers ----

	/** The slot id in the open menu for the player's inventory slot {@code index}. */
	private static int slotId(ClientGameTestContext context, int index) {
		return context.computeOnClient(mc -> {
			for (Slot slot : mc.player.containerMenu.slots) {
				if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == index) {
					return slot.index;
				}
			}
			throw new AssertionError("no slot for inventory index " + index);
		});
	}

	/** The same call the screen makes for a click on the player's inventory slot {@code index}. */
	private static void click(ClientGameTestContext context, int index, int button, ContainerInput input) {
		clickId(context, slotId(context, index), button, input);
	}

	private static void clickId(ClientGameTestContext context, int id, int button, ContainerInput input) {
		context.runOnClient(mc -> mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, id, button, input,
				mc.player));
		context.waitTicks(3);
	}

	private static int[] slotPos(ClientGameTestContext context, int index) {
		return context.computeOnClient(mc -> {
			var screen = (AbstractContainerScreenAccessor) mc.gui.screen();
			for (Slot slot : mc.player.containerMenu.slots) {
				if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == index) {
					return new int[] {screen.statshud$getLeftPos() + slot.x + 8, screen.statshud$getTopPos() + slot.y + 8};
				}
			}
			throw new AssertionError("no slot " + index);
		});
	}

	private static void hover(ClientGameTestContext context, int scale, int[] pos) {
		context.getInput().setCursorPos(pos[0] * scale, pos[1] * scale);
		context.waitTicks(2);
	}

	private static void mouseClick(ClientGameTestContext context, int scale, int[] pos) {
		hover(context, scale, pos);
		context.getInput().pressMouse(0);
		context.waitTicks(3);
	}

	/** Checks the server's copy of the inventory, so client-only tricks don't count. */
	private static void server(ClientGameTestContext context, TestSingleplayerContext world, String what, int index,
			String item, int count) {
		context.waitTicks(3);
		String actual = world.getServer().computeOnServer(server -> {
			var stack = server.getPlayerList().getPlayers().get(0).getInventory().getItem(index);
			return BuiltInRegistries.ITEM.getKey(stack.getItem()) + " x" + stack.getCount();
		});
		check(what, actual.equals(item + " x" + count), "expected " + item + " x" + count + ", server has " + actual);
	}

	private static void check(String what, boolean ok, String detail) {
		if (!ok) {
			throw new AssertionError("FAILED: " + what + (detail.isEmpty() ? "" : " - " + detail));
		}
		System.out.println("[LockTest] PASS: " + what);
	}
}
