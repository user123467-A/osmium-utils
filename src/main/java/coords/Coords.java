package coords;

import osmiumutils.common.Hud;
import osmiumutils.common.KeyCategory;

import platform.Platform;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

/** Coordinates: where you are and which way you face, in a box you can move. */
public class Coords {
	private static final int PAD = 2;
	private static final int GAP = 8;

	/** One piece of the box. */
	public record Line(String text, int color) {
	}

	public void onInitializeClient() {
		KeyMapping toggle = Platform.key(new KeyMapping("key.coords.toggle", InputConstants.Type.KEYBOARD,
				InputConstants.UNKNOWN.getValue(), KeyCategory.get(), 1));
		Platform.onTick(mc -> {
			while (toggle.consumeClick()) {
				setEnabled(!enabled());
			}
		});
		Hud.add("Coordinates", Coords::enabled, () -> Settings.get().hud, Coords::spot, Coords::preview, () -> Settings.get().save());
		Platform.hud(Identifier.fromNamespaceAndPath("osmiumutils", "coords"), (g, delta) -> {
			Minecraft mc = Minecraft.getInstance();
			// F3 shows the same numbers in the same corner.
			if (!enabled() || mc.player == null || mc.gui.hud.isHidden() || mc.debugEntries.isOverlayVisible()
					|| Hud.editing()) {
				return;
			}
			Hud.draw(g, Settings.get().hud, Coords::spot, content(lines(mc)));
		});
	}

	public static boolean enabled() {
		return Settings.get().enabled;
	}

	public static void setEnabled(boolean on) {
		Settings.get().enabled = on;
		Settings.get().save();
	}

	/** Default spot: top-left corner, under FPS & Ping. */
	static int[] spot(int sw, int sh, int w, int h) {
		return new int[] {2, 14};
	}

	/** What the box shows right now; nothing where the server hides coordinates (the reducedDebugInfo game rule). */
	public static List<Line> lines(Minecraft mc) {
		List<Line> out = new ArrayList<>();
		if (mc.player == null || mc.level == null || mc.showOnlyReducedInfo()) {
			return out;
		}
		Settings s = Settings.get();
		double x = mc.player.getX();
		double y = mc.player.getY();
		double z = mc.player.getZ();
		out.add(new Line("XYZ: " + position(x, y, z), s.positionColor));
		if (s.direction) {
			out.add(new Line(direction(mc), s.directionColor));
		}
		if (s.otherDimension) {
			if (mc.level.dimension() == Level.OVERWORLD) {
				out.add(new Line("Nether: " + position(x / 8, y, z / 8), s.otherColor));
			} else if (mc.level.dimension() == Level.NETHER) {
				out.add(new Line("Overworld: " + position(x * 8, y, z * 8), s.otherColor));
			}
		}
		return out;
	}

	private static String position(double x, double y, double z) {
		if (Settings.get().decimals) {
			return String.format(Locale.ROOT, "%.1f %.1f %.1f", x, y, z);
		}
		return (int) Math.floor(x) + " " + (int) Math.floor(y) + " " + (int) Math.floor(z);
	}

	/** "North (-Z)". */
	private static String direction(Minecraft mc) {
		return switch (mc.player.getDirection()) {
			case NORTH -> "North (-Z)";
			case SOUTH -> "South (+Z)";
			case WEST -> "West (-X)";
			default -> "East (+X)";
		};
	}

	static Hud.Content preview() {
		List<Line> now = lines(Minecraft.getInstance());
		return content(now.isEmpty() ? List.of(new Line("XYZ: 120 64 -35", Settings.get().positionColor)) : now);
	}

	static Hud.Content content(List<Line> lines) {
		Settings s = Settings.get();
		Font font = Minecraft.getInstance().font;
		boolean row = s.layout == Settings.Layout.ROW;
		int sum = 0;
		int widest = 0;
		for (Line l : lines) {
			sum += font.width(l.text()) + GAP;
			widest = Math.max(widest, font.width(l.text()));
		}
		int width = lines.isEmpty() ? 0 : (row ? sum - GAP : widest) + PAD * 2;
		int height = (row ? 9 : lines.size() * 10 - 1) + PAD * 2 - 1;
		return new Hud.Content() {
			@Override
			public int width() {
				return width;
			}

			@Override
			public int height() {
				return height;
			}

			@Override
			public void draw(GuiGraphicsExtractor g) {
				if (s.background) {
					g.fill(0, 0, width, height, 0x90000000);
				}
				int x = PAD;
				int y = PAD;
				for (Line l : lines) {
					g.text(font, l.text(), x, y, l.color(), true);
					if (row) {
						x += font.width(l.text()) + GAP;
					} else {
						y += 10;
					}
				}
			}
		};
	}
}
