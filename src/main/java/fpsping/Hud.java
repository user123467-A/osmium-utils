package fpsping;

import java.util.function.Supplier;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Where this feature's HUD box sits and how big it is, and the screen that moves it.
 * Each HUD feature keeps its own copy of this class, so it can stand alone.
 */
public final class Hud {
	public static final float MIN_SCALE = 0.5f;
	public static final float MAX_SCALE = 3f;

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

	/** Drag the box to move it; scroll or the buttons resize it. */
	public static class MoveScreen extends Screen {
		private final Screen parent;
		private final Pos pos;
		private final Spot spot;
		private final Supplier<Content> preview;
		private final Runnable save;
		private boolean dragging;
		private double grabX;
		private double grabY;

		public MoveScreen(String title, Screen parent, Pos pos, Spot spot, Supplier<Content> preview, Runnable save) {
			super(Component.literal(title));
			this.parent = parent;
			this.pos = pos;
			this.spot = spot;
			this.preview = preview;
			this.save = save;
		}

		@Override
		protected void init() {
			int y = this.height - 28;
			int x = this.width / 2 - 130;
			addRenderableWidget(Button.builder(Component.literal("Smaller"), b -> resize(-0.1f)).bounds(x, y, 60, 20).build());
			addRenderableWidget(Button.builder(Component.literal("Bigger"), b -> resize(0.1f)).bounds(x + 66, y, 60, 20).build());
			addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
				pos.reset();
				save.run();
			}).bounds(x + 132, y, 60, 20).build());
			addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 198, y, 60, 20).build());
		}

		/** Changes the size by this much (0.1 = 10%), keeping it in range. */
		public void resize(float by) {
			pos.scale = Math.max(MIN_SCALE, Math.min(MAX_SCALE, Math.round((pos.scale + by) * 10f) / 10f));
			save.run();
		}

		private int[] box() {
			Content c = preview.get();
			int[] at = place(pos, spot, this.width, this.height, c.width(), c.height());
			return new int[] {at[0], at[1], Math.round(c.width() * pos.scale), Math.round(c.height() * pos.scale)};
		}

		@Override
		public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
			g.fill(0, 0, this.width, this.height, 0x60000000);
			g.centeredText(this.font, getTitle().getString() + ": drag to move, scroll to resize", this.width / 2, 8, 0xFFFFAA00);
			g.centeredText(this.font, "Size " + Math.round(pos.scale * 100) + "%", this.width / 2, 20, 0xFFAAAAAA);
			Hud.draw(g, pos, spot, preview.get());
			int[] b = box();
			boolean over = mouseX >= b[0] && mouseX < b[0] + b[2] && mouseY >= b[1] && mouseY < b[1] + b[3];
			g.outline(b[0] - 1, b[1] - 1, b[2] + 2, b[3] + 2, dragging || over ? 0xFFFFFF55 : 0xFFAAAAAA);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			if (super.mouseClicked(event, doubleClick)) {
				return true;
			}
			int[] b = box();
			if (event.x() >= b[0] && event.x() < b[0] + b[2] && event.y() >= b[1] && event.y() < b[1] + b[3]) {
				dragging = true;
				grabX = event.x() - b[0];
				grabY = event.y() - b[1];
				return true;
			}
			return false;
		}

		@Override
		public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
			if (!dragging) {
				return super.mouseDragged(event, dx, dy);
			}
			moveTo(event.x() - grabX, event.y() - grabY);
			return true;
		}

		/** Puts the box's top-left at this spot (snapping to the screen edges). */
		public void moveTo(double left, double top) {
			int[] b = box();
			int freeX = Math.max(1, this.width - b[2]);
			int freeY = Math.max(1, this.height - b[3]);
			pos.moved = true;
			pos.x = snap((float) (left / freeX), 4f / freeX);
			pos.y = snap((float) (top / freeY), 4f / freeY);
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
				save.run();
				return true;
			}
			return super.mouseReleased(event);
		}

		@Override
		public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
			if (scrollY != 0) {
				resize(scrollY > 0 ? 0.1f : -0.1f);
			}
			return true;
		}

		@Override
		public void onClose() {
			save.run();
			this.minecraft.gui.setScreen(parent);
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}
	}
}
