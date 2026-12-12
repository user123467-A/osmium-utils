package myutils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.network.chat.Component;

/**
 * Every command from every feature, grouped by feature. Features list them through the
 * "myutils_commands" entrypoint: a {@code Supplier<Map<String, String>>} of
 * "Section|/command" to a short description. Each command has Chat (opens chat with it typed in) and Copy buttons.
 * Scroll with the mouse wheel; Esc goes back.
 */
public class CommandsScreen extends Screen {
	private static final int GOLD = 0xFFFFAA00;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int AQUA = 0xFF55FFFF;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int ROW = 13;
	private static final int BTN_W = 28;
	private static final int BTN_H = 11;
	private static final int BUTTON = 0xFF3A3A3A;
	private static final int BUTTON_HOVER = 0xFF5A5A5A;
	private static final int BORDER = 0xFF707070;
	private static final int GREEN = 0xFF55FF55;
	private static final int TOP = 26;

	/** One line: a heading (command null) or a command with its description. */
	public record Row(String heading, String command, String description) {
	}

	private final Screen parent;
	private final List<Row> rows = rows();
	private int scroll;
	/** Where each visible Chat / Copy button was drawn this frame: x, y, and the command. */
	private final List<Object[]> hits = new ArrayList<>();
	private String copied;
	private long copiedAt;

	public CommandsScreen(Screen parent) {
		super(Component.literal("Osmium Utils commands"));
		this.parent = parent;
	}

	/** Headings and commands in entrypoint order, the menu's own command first. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static List<Row> rows() {
		Map<String, List<String[]>> sections = new LinkedHashMap<>();
		sections.computeIfAbsent("Osmium Utils", k -> new ArrayList<>()).add(new String[] {"/osmium", "Open the Osmium Utils menu"});
		for (Supplier supplier : FabricLoader.getInstance().getEntrypoints("myutils_commands", Supplier.class)) {
			try {
				for (var e : ((Map<String, String>) supplier.get()).entrySet()) {
					String key = e.getKey();
					int bar = key.indexOf('|');
					String section = bar < 0 ? "Other" : key.substring(0, bar);
					sections.computeIfAbsent(section, k -> new ArrayList<>())
							.add(new String[] {key.substring(bar + 1), e.getValue()});
				}
			} catch (RuntimeException ex) {
				ex.printStackTrace();
			}
		}
		List<Row> out = new ArrayList<>();
		sections.forEach((section, cmds) -> {
			out.add(new Row(section, null, null));
			for (String[] c : cmds) {
				out.add(new Row(section, c[0], c[1]));
			}
		});
		return out;
	}

	public List<Row> shown() {
		return rows;
	}

	@Override
	protected void init() {
		addRenderableWidget(Button.builder(Component.literal("Back"), b -> onClose())
				.bounds(6, this.height - 24, 60, 18).build());
	}

	private int maxScroll() {
		int visible = (this.height - TOP - 30) / ROW;
		return Math.max(0, rows.size() + countHeadings() - visible);
	}

	private int countHeadings() {
		return (int) rows.stream().filter(r -> r.command() == null).count();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.round(scrollY * 3)));
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, "Osmium Utils commands", this.width / 2, 8, GOLD);
		int cmdWidth = 0;
		for (Row r : rows) {
			if (r.command() != null) {
				cmdWidth = Math.max(cmdWidth, this.font.width(r.command()));
			}
		}
		int descWidth = 0;
		for (Row r : rows) {
			if (r.command() != null) {
				descWidth = Math.max(descWidth, this.font.width(r.description()));
			}
		}
		int buttons = 2 * BTN_W + 2 + 8;
		int left = Math.max(6, (this.width - buttons - cmdWidth - 12 - descWidth) / 2);
		hits.clear();
		int bottom = this.height - 30;
		int line = 0;
		for (Row r : rows) {
			// A blank line before each heading but the first.
			int lines = r.command() == null && line > 0 ? 2 : 1;
			line += lines;
			int y = TOP + (line - 1 - scroll) * ROW;
			if (y < TOP || y + ROW > bottom) {
				continue;
			}
			if (r.command() == null) {
				g.text(this.font, r.heading(), left, y, GRAY, true);
			} else {
				int bx = left + 8;
				int by = y - 2;
				button(g, bx, by, "Chat", mouseX, mouseY, WHITE);
				hits.add(new Object[] {bx, by, r.command(), true});
				boolean justCopied = r.command().equals(copied) && System.currentTimeMillis() - copiedAt < 1500;
				button(g, bx + BTN_W + 2, by, justCopied ? "Done" : "Copy", mouseX, mouseY, justCopied ? GREEN : WHITE);
				hits.add(new Object[] {bx + BTN_W + 2, by, r.command(), false});
				int tx = bx + buttons - 8 + 6;
				g.text(this.font, r.command(), tx, y, AQUA, true);
				g.text(this.font, r.description(), tx + cmdWidth + 12, y, WHITE, true);
			}
		}
		if (scroll < maxScroll()) {
			g.centeredText(this.font, "scroll for more", this.width / 2, bottom + 2, GRAY);
		}
	}

	private void button(GuiGraphicsExtractor g, int x, int y, String text, int mouseX, int mouseY, int color) {
		boolean hover = mouseX >= x && mouseX < x + BTN_W && mouseY >= y && mouseY < y + BTN_H;
		g.fill(x, y, x + BTN_W, y + BTN_H, BORDER);
		g.fill(x + 1, y + 1, x + BTN_W - 1, y + BTN_H - 1, hover ? BUTTON_HOVER : BUTTON);
		g.centeredText(this.font, text, x + BTN_W / 2, y + 2, color);
	}

	/** What goes in chat: the command up to its first {@code <argument>}, so you type just the numbers. */
	public static String chatText(String command) {
		int arg = command.indexOf(" <");
		return arg < 0 ? command : command.substring(0, arg + 1);
	}

	/** Centre of the Chat (chat = true) or Copy button of a command, if it is on screen; else null. */
	public int[] buttonAt(String command, boolean chat) {
		for (Object[] h : hits) {
			if (h[2].equals(command) && (boolean) h[3] == chat) {
				return new int[] {(int) h[0] + BTN_W / 2, (int) h[1] + BTN_H / 2};
			}
		}
		return null;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
			for (Object[] h : hits) {
				int x = (int) h[0];
				int y = (int) h[1];
				if (event.x() >= x && event.x() < x + BTN_W && event.y() >= y && event.y() < y + BTN_H) {
					String text = chatText((String) h[2]);
					if ((boolean) h[3]) {
						// Opens chat with the command typed in; press Enter to run it.
						this.minecraft.gui.setScreen(new ChatScreen(text, false));
					} else {
						this.minecraft.keyboardHandler.setClipboard(text);
						copied = (String) h[2];
						copiedAt = System.currentTimeMillis();
					}
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void onClose() {
		this.minecraft.gui.setScreen(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
