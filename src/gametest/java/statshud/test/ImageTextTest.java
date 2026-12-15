package statshud.test;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import com.mojang.blaze3d.platform.InputConstants;

import imagetext.BookEditorScreen;
import imagetext.Codes;
import imagetext.ImageText;
import imagetext.ImageTextScreen;
import imagetext.Pixels;
import imagetext.Settings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;
import statshud.mixin.AbstractContainerScreenAccessor;

/**
 * Image Text: a test picture dropped on the screen becomes a paper whose lore draws it (checked on
 * the server: row count, colors), the copied /give command makes the same item, book mode makes a
 * written book, and the book editor's & codes turn into colored/bold text in the server's book.
 */
public class ImageTextTest implements FabricClientGameTest {
	private static final int RED = 0xFF0000;
	private static final int BLUE = 0x0000FF;

	@Override
	public void runTest(ClientGameTestContext context) {
		TestKeys.bind(context);
		Path picture = picture();
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			context.waitTicks(40);
			server.runCommand("gamemode creative @p");
			server.runCommand("clear @p");
			server.runCommand("tp @p 0.5 -60 0.5 0 0");
			context.runOnClient(mc -> {
				Settings fresh = new Settings();
				fresh.fit = false; // the exact grid checks below; Fit is checked on its own further down
				Settings.set(fresh);
			});
			context.runOnClient(mc -> {
				for (String ch : Settings.PIXELS) {
					System.out.println("[ImageTextTest] width of '" + ch + "': " + mc.font.width(ch) + ", spaces for it: "
							+ java.util.Arrays.toString(Pixels.spaces(mc.font.width(ch))));
				}
			});

			// 1. P opens the screen; dropping the picture on it loads it.
			context.getInput().pressKey(InputConstants.KEY_P);
			context.waitTicks(5);
			check("P opens Image Text", context.computeOnClient(mc -> mc.gui.screen() instanceof ImageTextScreen), "");
			context.runOnClient(mc -> mc.gui.screen().onFilesDrop(List.of(picture)));
			context.waitTicks(3);
			Pixels.Grid grid = context.computeOnClient(mc -> ((ImageTextScreen) mc.gui.screen()).grid());
			check("picture loaded", grid != null && grid.cols() == 48, String.valueOf(grid));
			System.out.println("[ImageTextTest] grid " + grid.cols() + "x" + grid.rows() + ", advance " + grid.advance());
			check("top-left corner is see-through", grid.colors()[0][0] == Pixels.CLEAR, "");
			check("left half red", grid.colors()[grid.rows() - 1][0] == RED, Integer.toHexString(grid.colors()[grid.rows() - 1][0]));
			check("right half blue", grid.colors()[grid.rows() - 1][grid.cols() - 1] == BLUE, "");
			context.takeScreenshot("image-text-screen");

			// 1b. The width can be typed (the picture is made again a moment after typing stops) or stepped with + / -.
			typeInto(context, "Width", "30");
			context.waitTicks(8);
			int typed = context.computeOnClient(mc -> ((ImageTextScreen) mc.gui.screen()).grid().cols());
			check("typed width 30", typed == 30, "cols " + typed);
			clickButton(context, "+");
			int stepped = context.computeOnClient(mc -> ((ImageTextScreen) mc.gui.screen()).grid().cols());
			check("+ makes it 31", stepped == 31, "cols " + stepped);
			typeInto(context, "Width", "48");
			context.waitTicks(8);
			check("back to 48", context.computeOnClient(mc -> ((ImageTextScreen) mc.gui.screen()).grid().cols()) == 48, "");
			System.out.println("[ImageTextTest] PASS: width typed in the box and stepped with +");

			// 1c. Any item: the picture goes on a diamond sword; an unknown id keeps the last good one.
			typeInto(context, "Item", "diamond_sword");
			context.waitTicks(8);
			check("item is a diamond sword", context.computeOnClient(mc -> Settings.get().item.equals("diamond_sword")
					&& ((ImageTextScreen) mc.gui.screen()).result().is(Items.DIAMOND_SWORD)), context.computeOnClient(mc -> Settings.get().item));
			typeInto(context, "Item", "not_an_item");
			context.waitTicks(8);
			check("an unknown id keeps a real item", context.computeOnClient(mc -> !((ImageTextScreen) mc.gui.screen()).result().isEmpty()
					&& ImageText.item(Settings.get().item) != null), context.computeOnClient(mc -> Settings.get().item));
			typeInto(context, "Item", "diamond_sword");
			context.waitTicks(8);
			System.out.println("[ImageTextTest] PASS: the picture goes on the item typed in the Item box");

			// 2. Give to me (creative): the server has the paper with one lore line per row.
			clickButton(context, "Give to me");
			context.waitTicks(10);
			int rows = grid.rows();
			String serverCheck = server.computeOnServer(s -> {
				ItemStack stack = s.getPlayerList().getPlayers().get(0).getInventory().getItem(0);
				if (!stack.is(Items.DIAMOND_SWORD)) {
					return "slot 0 holds " + stack;
				}
				ItemLore lore = stack.get(DataComponents.LORE);
				if (lore == null || lore.lines().size() != rows) {
					return "lore lines " + (lore == null ? "none" : lore.lines().size()) + ", wanted " + rows;
				}
				Component last = lore.lines().get(rows - 1);
				List<Component> parts = last.getSiblings();
				TextColor first = parts.get(0).getStyle().getColor();
				TextColor end = parts.get(parts.size() - 1).getStyle().getColor();
				if (first == null || first.getValue() != RED || end == null || end.getValue() != BLUE) {
					return "last row colors " + first + " .. " + end;
				}
				if (!stack.getHoverName().getString().equals("Picture")) {
					return "name " + stack.getHoverName().getString();
				}
				return "ok";
			});
			check("server has the picture paper", serverCheck.equals("ok"), serverCheck);
			System.out.println("[ImageTextTest] PASS: Give puts the item with " + rows + " colored lore rows in the inventory");

			// 3. Copy /give: the command makes the identical item (it stacks with the given one).
			context.runOnClient(mc -> mc.keyboardHandler.setClipboard(""));
			clickButton(context, "Copy /give");
			String command = context.computeOnClient(mc -> mc.keyboardHandler.getClipboard());
			check("copied a /give command", command.startsWith("/give @s minecraft:diamond_sword["), command.substring(0, Math.min(80, command.length())));
			System.out.println("[ImageTextTest] command length " + command.length());
			server.runCommand(command.substring(1).replace("@s", "@p"));
			context.waitTicks(5);
			// Swords don't stack, so the copy lands in the next slot: it must be the identical item.
			boolean copied = server.computeOnServer(s -> {
				var inv = s.getPlayerList().getPlayers().get(0).getInventory();
				return ItemStack.isSameItemSameComponents(inv.getItem(0), inv.getItem(1));
			});
			check("/give command makes the same item", copied, "");
			System.out.println("[ImageTextTest] PASS: the copied /give command makes the identical item");

			// 3b. Fit: a too-wide picture is made small enough that its tooltip fits this screen.
			clickButton(context, "Fit: OFF");
			typeInto(context, "Width", "200");
			context.waitTicks(8);
			int[] fit = context.computeOnClient(mc -> {
				Pixels.Grid g = ((ImageTextScreen) mc.gui.screen()).grid();
				return new int[] { g.cols(), g.rows(), Pixels.fitCols(g.advance()), Pixels.fitRows() };
			});
			check("Fit keeps it on screen", fit[0] <= fit[2] && fit[1] <= fit[3] && fit[0] < 200,
					fit[0] + "x" + fit[1] + " for room " + fit[2] + "x" + fit[3]);
			System.out.println("[ImageTextTest] PASS: Fit made " + fit[0] + "x" + fit[1] + " (room " + fit[2] + "x" + fit[3] + ")");
			// Fit off and 200 wide: much bigger than the screen; given in slot 3 for the Shrink screenshot below.
			clickButton(context, "Fit: ON");
			context.waitTicks(3);
			clickButton(context, "Give to me");
			context.waitTicks(10);
			typeInto(context, "Width", "48");
			context.waitTicks(8);

			// 4. The real tooltip, hovered in the inventory.
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			server.runCommand("gamemode survival @p");
			context.waitTicks(5);
			context.getInput().pressKey(InputConstants.KEY_E);
			context.waitTicks(5);
			int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
			int[] pos = slotPos(context, 0);
			context.getInput().setCursorPos(pos[0] * scale, 4 * scale);
			context.waitTicks(1);
			context.getInput().setCursorPos(pos[0] * scale, pos[1] * scale);
			context.waitTicks(3);
			context.takeScreenshot("image-text-tooltip");
			// The 200-wide picture: Shrink scales its tooltip down to fit the screen.
			int[] big = slotPos(context, 2);
			context.getInput().setCursorPos(big[0] * scale, big[1] * scale);
			context.waitTicks(3);
			context.takeScreenshot("image-text-tooltip-shrunk");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			server.runCommand("gamemode creative @p");
			server.runCommand("clear @p");
			context.waitTicks(5);

			// 5. Book mode: a written book whose page draws the picture.
			context.getInput().pressKey(InputConstants.KEY_P);
			context.waitTicks(5);
			clickButton(context, "Put it in: Item tooltip");
			check("switched to book", context.computeOnClient(mc -> Settings.get().mode == Settings.Mode.BOOK), "");
			Pixels.Grid book = context.computeOnClient(mc -> ((ImageTextScreen) mc.gui.screen()).grid());
			System.out.println("[ImageTextTest] book grid " + book.cols() + "x" + book.rows());
			check("book picture fits a page", book.cols() * book.advance() <= Pixels.PAGE_WIDTH && book.rows() <= Pixels.PAGE_LINES, "");
			context.takeScreenshot("image-text-book-screen");
			clickButton(context, "Give to me");
			context.waitTicks(10);
			String bookCheck = server.computeOnServer(s -> {
				ItemStack stack = s.getPlayerList().getPlayers().get(0).getInventory().getItem(0);
				WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
				if (content == null) {
					return "no book: " + stack;
				}
				String page = content.pages().get(0).raw().getString();
				long lines = page.chars().filter(c -> c == '\n').count() + 1;
				return content.pages().size() == 1 && lines == book.rows() && page.contains(book.pixel()) ? "ok"
						: "pages " + content.pages().size() + ", lines " + lines;
			});
			check("server has the picture book", bookCheck.equals("ok"), bookCheck);
			context.runOnClient(mc -> mc.gui.setScreen(new BookViewScreen(BookViewScreen.BookAccess.fromItem(mc.player.getInventory().getItem(0)))));
			context.waitTicks(5);
			context.takeScreenshot("image-text-book");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			System.out.println("[ImageTextTest] PASS: book mode makes a written book with the picture");

			// 6. "Edit in book editor" adds the picture as & code text that reads back the same.
			context.getInput().pressKey(InputConstants.KEY_P);
			context.waitTicks(5);
			clickButton(context, "Edit in book editor");
			check("book editor opened", context.computeOnClient(mc -> mc.gui.screen() instanceof BookEditorScreen), "");
			boolean same = context.computeOnClient(mc -> {
				String codes = Settings.get().bookPagesText.get(0);
				return Codes.parse(codes).getString().equals(Pixels.bookPages(book).get(0).getString());
			});
			check("editor page matches the picture", same, "");
			context.takeScreenshot("image-text-editor-picture");

			// 7. Book editor: typed & codes become colored and bold text in the book.
			clickButton(context, "Clear book");
			int[] box = context.computeOnClient(mc -> {
				for (var w : mc.gui.screen().children()) {
					if (w instanceof net.minecraft.client.gui.components.MultiLineEditBox m) {
						return new int[] { m.getX() + 10, m.getY() + 10 };
					}
				}
				throw new AssertionError("no page box");
			});
			context.getInput().setCursorPos(box[0] * scale, box[1] * scale);
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			context.waitTicks(2);
			context.getInput().typeChars("&cHello &lWorld");
			context.waitTicks(3);
			check("typed into the page", context.computeOnClient(mc -> Settings.get().bookPagesText.get(0).equals("&cHello &lWorld")),
					context.computeOnClient(mc -> Settings.get().bookPagesText.get(0)));
			context.takeScreenshot("book-editor");
			server.runCommand("clear @p");
			context.waitTicks(3);
			clickButton(context, "Give to me");
			context.waitTicks(10);
			String editorCheck = server.computeOnServer(s -> {
				ItemStack stack = s.getPlayerList().getPlayers().get(0).getInventory().getItem(0);
				WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
				if (content == null) {
					return "no book: " + stack;
				}
				Component page = content.pages().get(0).raw();
				List<Component> parts = page.getSiblings();
				if (!page.getString().equals("Hello World") || parts.size() != 2) {
					return "page " + page;
				}
				var red = parts.get(0).getStyle();
				var bold = parts.get(1).getStyle();
				return red.getColor() != null && red.getColor().getValue() == 0xFF5555 && !red.isBold()
						&& bold.isBold() && bold.getColor().getValue() == 0xFF5555 && content.title().raw().equals("Picture") ? "ok" : "styles " + page;
			});
			check("book editor book on the server", editorCheck.equals("ok"), editorCheck);
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(3);
			System.out.println("[ImageTextTest] PASS: book editor codes make colored/bold text");

			// 8. The commands open the screens.
			context.runOnClient(mc -> mc.gui.setScreen(null));
			for (String cmd : new String[] { "/imagetext", "/bookeditor" }) {
				context.runOnClient(mc -> mc.gui.setScreen(new ChatScreen(cmd, false)));
				context.waitTicks(3);
				context.getInput().pressKey(InputConstants.KEY_RETURN);
				context.waitTicks(5);
				Class<?> want = cmd.equals("/imagetext") ? ImageTextScreen.class : BookEditorScreen.class;
				check(cmd + " opens its screen", context.computeOnClient(mc -> want.isInstance(mc.gui.screen())), "");
				context.getInput().pressKey(InputConstants.KEY_ESCAPE);
				context.waitTicks(3);
			}
			System.out.println("[ImageTextTest] PASS: /imagetext and /bookeditor");
		}
		TestKeys.unbind(context);
	}

	/** 64x48: red left half, blue right half, a see-through square top left. */
	private static Path picture() {
		try {
			BufferedImage img = new BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB);
			for (int y = 0; y < 48; y++) {
				for (int x = 0; x < 64; x++) {
					img.setRGB(x, y, x < 12 && y < 12 ? 0 : x < 32 ? 0xFF000000 | RED : 0xFF000000 | BLUE);
				}
			}
			Path file = Files.createTempFile("imagetext-test", ".png");
			ImageIO.write(img, "png", file.toFile());
			return file;
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	/** Clicks the text box with this label, empties it and types the text. */
	private static void typeInto(ClientGameTestContext context, String label, String text) {
		int[] at = context.computeOnClient(mc -> {
			for (var w : mc.gui.screen().children()) {
				if (w instanceof net.minecraft.client.gui.components.EditBox b && b.getMessage().getString().equals(label)) {
					return new int[] { b.getX() + 4, b.getY() + b.getHeight() / 2, mc.getWindow().getGuiScale() };
				}
			}
			throw new AssertionError("FAILED: no text box '" + label + "' on " + mc.gui.screen());
		});
		context.getInput().setCursorPos(at[0] * at[2], at[1] * at[2]);
		context.waitTicks(1);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(1);
		context.getInput().pressKey(InputConstants.KEY_END);
		for (int i = 0; i < 40; i++) {
			context.getInput().pressKey(InputConstants.KEY_BACKSPACE);
		}
		context.getInput().typeChars(text);
		context.waitTicks(1);
	}

	private static void clickButton(ClientGameTestContext context, String label) {
		int[] at = context.computeOnClient(mc -> {
			for (var w : mc.gui.screen().children()) {
				if (w instanceof AbstractWidget b && b.getMessage().getString().equals(label)) {
					return new int[] { b.getX() + b.getWidth() / 2, b.getY() + b.getHeight() / 2, mc.getWindow().getGuiScale() };
				}
			}
			throw new AssertionError("FAILED: no button '" + label + "' on " + mc.gui.screen());
		});
		context.getInput().setCursorPos(at[0] * at[2], at[1] * at[2]);
		context.waitTicks(1);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(3);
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
