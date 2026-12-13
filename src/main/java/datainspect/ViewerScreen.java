package datainspect;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Scrollable, colored view of an entity's or item's whole SNBT, with copy buttons. */
public class ViewerScreen extends Screen {
	private static final int GOLD = 0xFFFFAA00;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int TOP = 24;
	private static final int ROW = 10;

	private final Screen parent;
	private final String name;
	private final String snbt;
	private final ItemStack stack;
	private boolean multiLine = true;
	private List<Snbt.Line> lines = List.of();
	private int scroll;

	public ViewerScreen(Screen parent, String name, String snbt, ItemStack stack) {
		super(Component.literal("Data: " + name));
		this.parent = parent;
		this.name = name;
		this.snbt = snbt == null ? "{}" : snbt;
		this.stack = stack;
	}

	@Override
	protected void init() {
		int chars = Math.max(20, (this.width - 24) / Math.max(1, this.font.width("0")));
		lines = Snbt.format(snbt, new Snbt.Layout(multiLine, Math.max(1, Settings.get().indent), chars, 0, 0));
		scroll = Math.min(scroll, maxScroll());

		int bw = 96;
		int count = stack != null ? 4 : 3;
		int x = this.width / 2 - (count * (bw + 4) - 4) / 2;
		int y = this.height - 26;
		addRenderableWidget(Button.builder(Component.literal("Copy SNBT"), b -> copy("SNBT", snbt)).bounds(x, y, bw, 20).build());
		x += bw + 4;
		if (stack != null) {
			addRenderableWidget(Button.builder(Component.literal("Copy /give"), b -> copy("/give command", DataInspect.giveCommand(stack)))
					.bounds(x, y, bw, 20).build());
			x += bw + 4;
		}
		addRenderableWidget(Button.builder(Component.literal(multiLine ? "Single line" : "Multi-line"), b -> {
			multiLine = !multiLine;
			scroll = 0;
			rebuildWidgets();
		}).bounds(x, y, bw, 20).build());
		x += bw + 4;
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x, y, bw, 20).build());
	}

	private void copy(String label, String text) {
		if (text == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		mc.keyboardHandler.setClipboard(text);
		DataInspect.feedback(mc, label, text);
	}

	private int visibleRows() {
		return Math.max(1, (this.height - 32 - TOP) / ROW);
	}

	private int maxScroll() {
		return Math.max(0, lines.size() - visibleRows());
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(scrollY) * 3));
		return true;
	}

	/** Rows shown in the viewer (tests). */
	public List<Snbt.Line> lines() {
		return lines;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		Settings s = Settings.get();
		g.text(this.font, "Data: " + name, 10, 8, GOLD, true);
		String info = snbt.length() + " characters, " + lines.size() + " lines" + (maxScroll() > 0 ? "  (scroll)" : "");
		g.text(this.font, info, this.width - 10 - this.font.width(info), 8, GRAY, true);
		g.fill(8, TOP - 3, this.width - 8, this.height - 30, 0x90000000);
		int y = TOP;
		int end = Math.min(lines.size(), scroll + visibleRows());
		for (int i = scroll; i < end; i++) {
			int x = 12;
			for (Snbt.Seg seg : lines.get(i).segs()) {
				g.text(this.font, seg.text(), x, y, 0xFF000000 | s.color(seg.kind()), false);
				x += this.font.width(seg.text());
			}
			y += ROW;
		}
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
