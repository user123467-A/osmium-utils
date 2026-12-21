package statshud.test;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import datainspect.DataInspect;
import datainspect.Settings;
import datainspect.Snbt;
import datainspect.ViewerScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import statshud.mixin.AbstractContainerScreenAccessor;

/**
 * Data Inspector: the item's data shows in its tooltip with Shift (a hint without), Ctrl+Shift+C
 * on the hovered slot copies it, and the copied /give command really makes the same item on the
 * server. Then the entity overlay, lock and viewer on a named zombie.
 */
public class DataInspectTest implements FabricClientGameTest {
	private static final String GIVE = "give @p minecraft:paper[custom_name={text:\"Secret Note\",color:\"gold\"},"
			+ "lore=[{text:\"line one\",italic:false}],enchantment_glint_override=true,custom_data={foo:7,bar:\"hello\"}] 5";

	@Override
	public void runTest(ClientGameTestContext context) {
		TestKeys.bind(context);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			context.waitTicks(40);
			server.runCommand("gamemode survival @p");
			server.runCommand("time set noon");
			server.runCommand("tp @p 0.5 -60 0.5 0 0");
			server.runCommand("clear @p");
			server.runCommand(GIVE);
			context.waitTicks(10);
			context.runOnClient(mc -> {
				Settings s = new Settings();
				Settings.set(s);
			});

			// 1. The data as SNBT, and as a /give command.
			String snbt = context.computeOnClient(mc -> DataInspect.itemSnbt(mc.player.getMainHandItem(), Settings.Show.FULL));
			System.out.println("[DataInspectTest] SNBT: " + snbt);
			for (String want : new String[] { "minecraft:paper", "Secret Note", "foo:7", "hello", "count:5" }) {
				check("SNBT has " + want, snbt != null && snbt.contains(want), String.valueOf(snbt));
			}
			String give = context.computeOnClient(mc -> DataInspect.giveCommand(mc.player.getMainHandItem()));
			System.out.println("[DataInspectTest] give: " + give);
			check("give command", give != null && give.startsWith("/give @s minecraft:paper[") && give.endsWith(" 5"), give);

			// The /give command recreates the exact item on the server (into slot 1).
			server.runCommand("item replace entity @p hotbar.0 with air");
			server.runCommand(give.substring(1).replace("@s", "@p"));
			context.waitTicks(5);
			server.runCommand(GIVE);
			context.waitTicks(5);
			boolean same = server.computeOnServer(s -> {
				var inv = s.getPlayerList().getPlayers().get(0).getInventory();
				ItemStack a = inv.getItem(0);
				ItemStack b = inv.getItem(1);
				System.out.println("[DataInspectTest] server slots: " + a + " / " + b);
				// Both gives stack into one slot if identical: 10 papers in slot 0.
				return a.getCount() == 10 && b.isEmpty();
			});
			check("/give command makes the same item (stacks with the original)", same, "");
			server.runCommand("clear @p");
			server.runCommand(GIVE);
			context.waitTicks(5);
			System.out.println("[DataInspectTest] PASS: SNBT and /give command; the command makes an identical item");

			// 2. Tooltip: hint without Shift, data rows with Shift.
			int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
			context.getInput().pressKey(InputConstants.KEY_E);
			context.waitTicks(5);
			List<String> plain = tooltip(context);
			check("hint without Shift", plain.stream().anyMatch(l -> l.contains("Shift: item data")), plain.toString());
			check("no data without Shift", plain.stream().noneMatch(l -> l.contains("foo")), plain.toString());
			int[] pos = slotPos(context, 0);
			context.getInput().setCursorPos(pos[0] * scale, pos[1] * scale);
			context.getInput().holdKey(InputConstants.KEY_LSHIFT);
			context.waitTicks(3);
			List<String> shifted = tooltip(context);
			System.out.println("[DataInspectTest] tooltip with Shift: " + shifted);
			check("data with Shift", shifted.stream().anyMatch(l -> l.contains("foo: 7}")), shifted.toString());
			context.takeScreenshot("data-inspect-tooltip");

			// 3. Ctrl+Shift+C on the hovered slot copies the SNBT.
			context.runOnClient(mc -> mc.keyboardHandler.setClipboard(""));
			context.getInput().holdKey(InputConstants.KEY_LCONTROL);
			context.waitTicks(2);
			context.getInput().holdKey(InputConstants.KEY_C);
			context.waitTicks(3);
			context.takeScreenshot("data-inspect-copied");
			context.getInput().releaseKey(InputConstants.KEY_C);
			context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
			context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
			context.waitTicks(2);
			String clip = context.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
			check("Ctrl+Shift+C copies the hovered item's SNBT", snbt.equals(clip), clip);

			// Copy as /give.
			context.runOnClient(mc -> Settings.get().copyAs = Settings.CopyAs.GIVE);
			context.getInput().holdKey(InputConstants.KEY_LSHIFT);
			context.getInput().holdKey(InputConstants.KEY_LCONTROL);
			context.waitTicks(2);
			context.getInput().holdKey(InputConstants.KEY_C);
			context.waitTicks(3);
			context.getInput().releaseKey(InputConstants.KEY_C);
			context.getInput().releaseKey(InputConstants.KEY_LCONTROL);
			context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
			context.waitTicks(2);
			clip = context.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
			check("Ctrl+Shift+C copies a /give command when set", give.equals(clip), clip);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			System.out.println("[DataInspectTest] PASS: tooltip rows and Ctrl+Shift+C copy");

			// 4. Layout: single line is one row; the limit cuts long data with a note.
			boolean layouts = context.computeOnClient(mc -> {
				List<Snbt.Line> one = Snbt.format(snbt, new Snbt.Layout(false, 2, 0, 0, 0));
				List<Snbt.Line> cut = Snbt.format(snbt, new Snbt.Layout(true, 2, 20, 3, 0));
				return one.size() == 1 && one.get(0).text().equals(snbt) && cut.size() == 4
						&& cut.get(3).segs().get(0).kind() == Snbt.Kind.NOTE && cut.stream().allMatch(l -> l.text().length() <= 60);
			});
			check("single line / limits", layouts, "");

			// 5. Entities: overlay on the zombie you look at, lock, viewer.
			// Fire resistance: in the noon sun it would sometimes catch fire and lose health before the check.
			server.runCommand("summon zombie 0.5 -60 3.5 {NoAI:1b,Silent:1b,PersistenceRequired:1b,CustomName:\"Bob\","
					+ "active_effects:[{id:\"minecraft:fire_resistance\",duration:-1,show_particles:0b}]}");
			server.runCommand("tp @p 0.5 -60 0.5 0 0");
			context.waitTicks(10);
			context.getInput().pressKey(InputConstants.KEY_V); // overlay on
			context.waitTicks(10);
			check("V turns the overlay on", context.computeOnClient(mc -> Settings.get().entityOverlay), "");
			String overlay = context.computeOnClient(mc -> DataInspect.overlayTitle() + "\n"
					+ String.join("\n", DataInspect.overlay().stream().map(Snbt.Line::text).toList()));
			System.out.println("[DataInspectTest] overlay:\n" + overlay);
			check("overlay shows the zombie", overlay.startsWith("Bob (minecraft:zombie)") && overlay.contains("Health: 20.0f"), overlay);
			context.takeScreenshot("data-inspect-overlay");

			context.getInput().pressKey(InputConstants.KEY_Z); // lock
			context.waitTicks(2);
			check("Z locks the zombie", context.computeOnClient(mc -> DataInspect.locked() != null), "");
			server.runCommand("tp @p 0.5 -60 0.5 180 0");
			context.waitTicks(10);
			String lockedOverlay = context.computeOnClient(mc -> mc.crosshairPickEntity == null
					? DataInspect.overlayTitle() : "still looking at it");
			check("locked entity stays in the overlay", lockedOverlay.startsWith("[Locked] Bob"), lockedOverlay);

			context.getInput().pressKey(InputConstants.KEY_X); // viewer
			context.waitTicks(3);
			int rows = context.computeOnClient(mc -> mc.gui.screen() instanceof ViewerScreen v && v.getTitle().getString().contains("Bob")
					? v.lines().size() : -1);
			check("viewer lists the entity data", rows > 5, "rows " + rows);
			context.takeScreenshot("data-inspect-viewer");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			context.getInput().pressKey(InputConstants.KEY_Z); // unlock
			context.getInput().pressKey(InputConstants.KEY_V); // overlay off
			context.waitTicks(2);
			check("Z unlocks, V turns the overlay off",
					context.computeOnClient(mc -> DataInspect.locked() == null && !Settings.get().entityOverlay), "");
			server.runCommand("kill @e[type=zombie]");
			System.out.println("[DataInspectTest] PASS: entity overlay, lock and viewer");
		}
		TestKeys.unbind(context);
	}

	private static List<String> tooltip(ClientGameTestContext context) {
		return context.computeOnClient(mc -> mc.player.getMainHandItem()
				.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL)
				.stream().map(Component::getString).toList());
	}

	private static int[] slotPos(ClientGameTestContext context, int index) {
		return context.computeOnClient(mc -> {
			var screen = (AbstractContainerScreenAccessor) mc.gui.screen();
			for (Slot slot : mc.player.containerMenu.slots) {
				if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == index) {
					return new int[] { screen.statshud$getLeftPos() + slot.x + 8, screen.statshud$getTopPos() + slot.y + 8 };
				}
			}
			throw new AssertionError("no slot " + index);
		});
	}

	private static void check(String what, boolean ok, String detail) {
		if (!ok) {
			throw new AssertionError("FAILED: " + what + (detail.isEmpty() ? "" : " - " + detail));
		}
	}
}
