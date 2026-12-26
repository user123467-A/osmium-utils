package saturation;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * A food's hunger and saturation as two rows of icons for its tooltip. The icons are characters of this
 * feature's own font (assets/saturation/font/icons.json), whose drumsticks are the game's own textures, so they
 * follow your resource pack.
 */
public final class FoodTooltip {
	private static final char EMPTY = '';
	private static final char FULL = '';
	private static final char HALF = '';
	/** The small saturation drumstick with 1 quarter filled; the next three characters have 2, 3 and 4. */
	private static final char SATURATION = '';
	/** From the gold drumsticks to the white ones, which take any color. */
	private static final int WHITE = 4;
	/** Moves what follows by -16 to +16 pixels: this character is 0. */
	private static final char MOVE = '';
	/** More icons than this are written as one icon and a number. */
	private static final int MOST = 10;

	private FoodTooltip() {
	}

	public static List<Component> rows(int hunger, float saturation) {
		List<Component> out = new java.util.ArrayList<>();
		if (hunger > 0) {
			int bars = (hunger + 1) / 2;
			StringBuilder icons = new StringBuilder();
			for (int bar = (bars > MOST ? 1 : bars) - 1; bar >= 0; bar--) {
				// The empty drumstick is the dark outline; the filling goes on top of it.
				boolean half = bars <= MOST && bar * 2 + 1 == hunger;
				put(icons, EMPTY, 0);
				put(icons, half ? HALF : FULL, 9);
			}
			out.add(row(icons, bars > MOST ? hunger / 2f : 0, 0xFFFFFF));
		}
		if (saturation > 0) {
			int bars = (int) Math.ceil(saturation / 2);
			boolean gold = Saturation.gold();
			StringBuilder icons = new StringBuilder();
			for (int bar = (bars > MOST ? 1 : bars) - 1; bar >= 0; bar--) {
				int level = bars > MOST ? 4 : Saturation.outlineLevel(saturation, bar);
				put(icons, (char) (SATURATION + level - 1 + (gold ? 0 : WHITE)), 8);
			}
			out.add(row(icons, bars > MOST ? saturation / 2 : 0, gold ? 0xFFFFFF : Settings.get().color & 0xFFFFFF));
		}
		return out;
	}

	/** Adds an icon, then moves so the next one starts {@code advance} pixels after this one did. */
	private static void put(StringBuilder to, char icon, int advance) {
		Font font = Minecraft.getInstance().font;
		to.append(icon);
		int move = advance - font.width(Component.literal(String.valueOf(icon)).withStyle(style(0xFFFFFF)));
		to.append((char) (MOVE + Math.max(-16, Math.min(16, move))));
	}

	private static Component row(CharSequence icons, float times, int color) {
		MutableComponent row = Component.literal(icons.toString()).withStyle(style(color));
		if (times > 0) {
			String number = times == (int) times ? String.valueOf((int) times) : String.format(java.util.Locale.ROOT, "%.1f", times);
			return Component.empty().append(row).append(Component.literal(" x" + number).withStyle(net.minecraft.ChatFormatting.GRAY));
		}
		return row;
	}

	private static Style style(int color) {
		Identifier font = Identifier.fromNamespaceAndPath(Saturation.ID, "icons");
		Style style = Style.EMPTY.withColor(color).withItalic(false);
		//? if >=1.21.9 {
		style = style.withFont(new net.minecraft.network.chat.FontDescription.Resource(font));
		//?} else {
		/*style = style.withFont(font);
		*///?}
		//? if >=1.21.4 {
		style = style.withShadowColor(0);
		//?}
		return style;
	}
}
