package osmiumutils.common;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Where a feature's HUD box sits and how big it is, and the screen that moves it: one box from the feature's settings, or every
 * box on the HUD at once (the menu's Edit HUD button).
 */
public final class Hud {
	public static final float MIN_SCALE = 0.5f;
	public static final float MAX_SCALE = 3f;
	/**
	 * Every box, from both Osmium Utils and Osmium PvP Utils, so either mod's Edit HUD screen shows them all. Each is a map of JDK
	 * types (see {@link #share}), since the two mods can't use each other's classes. Kept in the system properties like
	 * {@code KeyCategory}.
	 */
	private static final String BOXES = "osmium.hud.boxes";

	private Hud() {
	}

	/** Something drawn on the HUD: its unscaled size, and drawing it with its top-left at 0,0. */
	public interface Content {
		int width();

		int height();

		void draw(GuiGraphicsExtractor g);
	}

	/** The feature's own spot for the box until it is moved: top-left, given the screen and the (scaled) box size. */
	public interface Spot {
		int[] at(int screenW, int screenH, int w, int h);
	}

	/** Saved position: fractions of the free space, so the box stays on screen at any window size. */
	public static final class Pos {
		public boolean moved;
		public float x;
		public float y;
		public float scale = 1f;

		public void reset() {
			moved = false;
			x = 0;
			y = 0;
			scale = 1f;
		}
	}

	/** Top-left of the box on screen. */
	public static int[] place(Pos p, Spot spot, int sw, int sh, int w, int h) {
		int bw = Math.round(w * p.scale);
		int bh = Math.round(h * p.scale);
		if (!p.moved) {
			int[] at = spot.at(sw, sh, bw, bh);
			return new int[] {clamp(at[0], 0, Math.max(0, sw - bw)), clamp(at[1], 0, Math.max(0, sh - bh))};
		}
		return new int[] {Math.round(p.x * Math.max(0, sw - bw)), Math.round(p.y * Math.max(0, sh - bh))};
	}

	public static void draw(GuiGraphicsExtractor g, Pos p, Spot spot, Content c) {
		int w = c.width();
		int h = c.height();
		if (w <= 0 || h <= 0) {
			return;
		}
		int[] at = place(p, spot, g.guiWidth(), g.guiHeight(), w, h);
		g.pose().pushMatrix();
		g.pose().translate(at[0], at[1]);
		g.pose().scale(p.scale, p.scale);
		c.draw(g);
		g.pose().popMatrix();
	}

	private static int clamp(int v, int min, int max) {
		return Math.max(min, Math.min(max, v));
	}

	/** True while either mod's move screen is open: the boxes are drawn by the screen then, not by the HUD. */
	public static boolean editing() {
		Screen s = Minecraft.getInstance().gui.screen();
		return s != null && s.getClass().getName().endsWith(".common.Hud$MoveScreen");
	}

	/** Lists a feature's box for the Edit HUD screen; shown there while {@code on} is true. */
	public static void add(String name, BooleanSupplier on, Supplier<Pos> pos, Spot spot, Supplier<Content> preview, Runnable save) {
		boxes().add(share(name, on, pos, spot, preview, save));
	}

	@SuppressWarnings("unchecked")
	private static synchronized List<Map<String, Object>> boxes() {
		return (List<Map<String, Object>>) System.getProperties().computeIfAbsent(BOXES, k -> new ArrayList<Map<String, Object>>());
	}

	/** A box as JDK types (plus the game's own drawing class), which the other mod can read too. */
	private static Map<String, Object> share(String name, BooleanSupplier on, Supplier<Pos> pos, Spot spot, Supplier<Content> preview,
			Runnable save) {
		Map<String, Object> m = new HashMap<>();
		m.put("name", name);
		m.put("on", on);
		m.put("get", (Supplier<float[]>) () -> {
			Pos p = pos.get();
			return new float[] {p.moved ? 1 : 0, p.x, p.y, p.scale};
		});
		m.put("set", (Consumer<float[]>) v -> {
			Pos p = pos.get();
			p.moved = v[0] != 0;
			p.x = v[1];
			p.y = v[2];
			p.scale = v[3];
		});
		m.put("spot", (Function<int[], int[]>) a -> spot.at(a[0], a[1], a[2], a[3]));
		m.put("size", (Supplier<int[]>) () -> {
			Content c = preview.get();
			return new int[] {c.width(), c.height()};
		});
		m.put("draw", (Consumer<GuiGraphicsExtractor>) g -> preview.get().draw(g));
		m.put("save", save);
		return m;
	}

	/** One box on the move screen, read from its shared map; changes go back through it. */
	private static final class Box {
		final String name;
		final BooleanSupplier on;
		final Pos pos = new Pos();
		final Spot spot;
		final Content preview;
		private final Consumer<float[]> set;
		private final Runnable save;

		@SuppressWarnings("unchecked")
		Box(Map<String, Object> m) {
			name = (String) m.get("name");
			on = (BooleanSupplier) m.get("on");
			float[] v = ((Supplier<float[]>) m.get("get")).get();
			pos.moved = v[0] != 0;
			pos.x = v[1];
			pos.y = v[2];
			pos.scale = v[3];
			Function<int[], int[]> at = (Function<int[], int[]>) m.get("spot");
			spot = (sw, sh, w, h) -> at.apply(new int[] {sw, sh, w, h});
			Supplier<int[]> size = (Supplier<int[]>) m.get("size");
			Consumer<GuiGraphicsExtractor> draw = (Consumer<GuiGraphicsExtractor>) m.get("draw");
			preview = new Content() {
				@Override
				public int width() {
					return size.get()[0];
				}

				@Override
				public int height() {
					return size.get()[1];
				}

				@Override
				public void draw(GuiGraphicsExtractor g) {
					draw.accept(g);
				}
			};
			set = (Consumer<float[]>) m.get("set");
			save = (Runnable) m.get("save");
		}

		void save() {
			set.accept(new float[] {pos.moved ? 1 : 0, pos.x, pos.y, pos.scale});
			save.run();
		}
	}

	/** Drag a box to move it; scroll over it or use the buttons to resize it. */
	public static class MoveScreen extends Screen {
		private final Screen parent;
		private final List<Box> boxes = new ArrayList<>();
		/** True for the one feature's screen, false for Edit HUD. */
		private final boolean single;
		private Box selected;
		private boolean dragging;
		private double grabX;
		private double grabY;

		/** Moves one box, from that feature's settings. */
		public MoveScreen(String title, Screen parent, Pos pos, Spot spot, Supplier<Content> preview, Runnable save) {
			super(Component.literal(title));
			this.parent = parent;
			this.single = true;
			Box b = new Box(share(title, () -> true, () -> pos, spot, preview, save));
			boxes.add(b);
			selected = b;
		}

		/** Edit HUD: every box that is turned on. */
		public MoveScreen(Screen parent) {
			super(Component.literal("Edit HUD"));
			this.parent = parent;
			this.single = false;
			synchronized (Hud.class) {
				for (Map<String, Object> m : boxes()) {
					Box b = new Box(m);
					if (b.on.getAsBoolean()) {
						boxes.add(b);
					}
				}
			}
		}

		@Override
		protected void init() {
			int y = this.height - 28;
			int x = this.width / 2 - 130;
			addRenderableWidget(Button.builder(Component.literal("Smaller"), b -> resize(-0.1f)).bounds(x, y, 60, 20).build());
			addRenderableWidget(Button.builder(Component.literal("Bigger"), b -> resize(0.1f)).bounds(x + 66, y, 60, 20).build());
			addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
				if (selected != null) {
					selected.pos.reset();
					selected.save();
				}
			}).bounds(x + 132, y, 60, 20).build());
			addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 198, y, 60, 20).build());
		}

		/** Changes the selected box's size by this much (0.1 = 10%), keeping it in range. */
		public void resize(float by) {
			if (selected != null) {
				resize(selected, by);
			}
		}

		private static void resize(Box b, float by) {
			b.pos.scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, Math.round((b.pos.scale + by) * 10f) / 10f));
			b.save();
		}

		/** Names of the boxes on this screen, in drawing order. */
		public List<String> names() {
			return boxes.stream().map(b -> b.name).toList();
		}

		/** Picks the box with this name for the buttons, as a click on it would. */
		public void select(String name) {
			boxes.stream().filter(b -> b.name.equals(name)).findFirst().ifPresent(b -> selected = b);
		}

		private int[] rect(Box b) {
			int w = b.preview.width();
			int h = b.preview.height();
			int[] at = place(b.pos, b.spot, this.width, this.height, w, h);
			return new int[] {at[0], at[1], Math.round(w * b.pos.scale), Math.round(h * b.pos.scale)};
		}

		/** The top box under this point (the last one drawn), or null. */
		private Box at(double x, double y) {
			for (int i = boxes.size() - 1; i >= 0; i--) {
				int[] r = rect(boxes.get(i));
				if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) {
					return boxes.get(i);
				}
			}
			return null;
		}

		@Override
		public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			g.fill(0, 0, this.width, this.height, 0x60000000);
			if (single) {
				g.centeredText(this.font, getTitle().getString() + ": drag to move, scroll to resize", this.width / 2, 8, 0xFFFFAA00);
			} else {
				g.centeredText(this.font, boxes.isEmpty() ? "Nothing on your HUD: turn a box on in the menu first"
						: "Drag any box to move it, scroll over one to resize it", this.width / 2, 8, 0xFFFFAA00);
			}
			if (selected != null) {
				String size = "Size " + Math.round(selected.pos.scale * 100) + "%";
				g.centeredText(this.font, single ? size : selected.name + ": " + size, this.width / 2, 20, 0xFFAAAAAA);
			}
			Box over = dragging ? selected : at(mouseX, mouseY);
			for (Box b : boxes) {
				Hud.draw(g, b.pos, b.spot, b.preview);
				int[] r = rect(b);
				int color = b == over ? 0xFFFFFF55 : b == selected && !single ? 0xFFFFFFFF : 0xFFAAAAAA;
				g.outline(r[0] - 1, r[1] - 1, r[2] + 2, r[3] + 2, color);
			}
			if (over != null && !single) {
				int[] r = rect(over);
				int ty = r[1] >= 12 ? r[1] - 10 : r[1] + r[3] + 2;
				g.text(this.font, over.name, r[0], ty, 0xFFFFFF55);
			}
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			if (super.mouseClicked(event, doubleClick)) {
				return true;
			}
			Box b = at(event.x(), event.y());
			if (b == null) {
				return false;
			}
			selected = b;
			// Drawn last from now on, so the one being moved stays on top.
			boxes.remove(b);
			boxes.add(b);
			int[] r = rect(b);
			dragging = true;
			grabX = event.x() - r[0];
			grabY = event.y() - r[1];
			return true;
		}

		@Override
		public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
			if (!dragging) {
				return super.mouseDragged(event, dx, dy);
			}
			moveTo(event.x() - grabX, event.y() - grabY);
			return true;
		}

		/** Puts the selected box's top-left at this spot (snapping to the screen edges). */
		public void moveTo(double left, double top) {
			if (selected == null) {
				return;
			}
			int[] r = rect(selected);
			int freeX = Math.max(1, this.width - r[2]);
			int freeY = Math.max(1, this.height - r[3]);
			selected.pos.moved = true;
			selected.pos.x = snap((float) (left / freeX), 4f / freeX);
			selected.pos.y = snap((float) (top / freeY), 4f / freeY);
		}

		private static float snap(float f, float edge) {
			if (f < edge) {
				return 0;
			}
			if (f > 1 - edge) {
				return 1;
			}
			return f;
		}

		@Override
		public boolean mouseReleased(MouseButtonEvent event) {
			if (dragging) {
				dragging = false;
				selected.save();
				return true;
			}
			return super.mouseReleased(event);
		}

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
			if (scrollY != 0) {
				Box b = single ? selected : at(mouseX, mouseY);
				if (b != null) {
					selected = b;
					resize(b, scrollY > 0 ? 0.1f : -0.1f);
				}
			}
			return true;
		}

		@Override
		public void onClose() {
			boxes.forEach(Box::save);
			this.minecraft.gui.setScreen(parent);
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}
}
