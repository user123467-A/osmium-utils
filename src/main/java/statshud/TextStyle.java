package statshud;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * How a piece of text looks: colour (a named colour or any #RRGGBB), an optional
 * gradient to a second colour, bold / italic / underlined / strikethrough /
 * obfuscated, and font. Turns into the text-component SNBT that commands use,
 * and into a real Component for the live preview.
 */
public final class TextStyle {
	/** The 16 named colours and what they look like. */
	public static final String[] NAMED = {"white", "gray", "dark_gray", "black", "red", "dark_red", "gold", "yellow",
			"green", "dark_green", "aqua", "dark_aqua", "blue", "dark_blue", "light_purple", "dark_purple"};
	public static final int[] NAMED_RGB = {0xFFFFFF, 0xAAAAAA, 0x555555, 0x000000, 0xFF5555, 0xAA0000, 0xFFAA00, 0xFFFF55,
			0x55FF55, 0x00AA00, 0x55FFFF, 0x00AAAA, 0x5555FF, 0x0000AA, 0xFF55FF, 0xAA00AA};

	public static final String[] FONTS = {"minecraft:default", "minecraft:uniform", "minecraft:alt", "minecraft:illageralt"};
	public static final String[] FONT_NAMES = {"Normal", "Uniform (smooth)", "Enchanting table", "Illager runes"};

	/** "white", another named colour, or "#RRGGBB". */
	public String color;
	public boolean gradient;
	public String color2 = "aqua";
	public boolean bold;
	public boolean italic;
	public boolean underlined;
	public boolean strikethrough;
	public boolean obfuscated;
	public int font;

	public TextStyle(String color) {
		this.color = color;
	}

	public void copyFrom(TextStyle other) {
		color = other.color;
		gradient = other.gradient;
		color2 = other.color2;
		bold = other.bold;
		italic = other.italic;
		underlined = other.underlined;
		strikethrough = other.strikethrough;
		obfuscated = other.obfuscated;
		font = other.font;
	}

	/** RGB of a named colour or "#RRGGBB"; white if it can't be read. */
	public static int rgb(String color) {
		for (int i = 0; i < NAMED.length; i++) {
			if (NAMED[i].equals(color)) {
				return NAMED_RGB[i];
			}
		}
		if (isHex(color)) {
			return Integer.parseInt(color.substring(1), 16);
		}
		return 0xFFFFFF;
	}

	public static boolean isHex(String color) {
		return color != null && color.matches("#[0-9a-fA-F]{6}");
	}

	/** Colour of character {@code i} out of {@code count}. */
	private String colorAt(int i, int count) {
		if (!gradient || count <= 1) {
			return color;
		}
		int a = rgb(color);
		int b = rgb(color2);
		double t = (double) i / (count - 1);
		int r = (int) Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
		int g = (int) Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
		int bl = (int) Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
		return String.format(Locale.ROOT, "#%02X%02X%02X", r, g, bl);
	}

	// ---- command output ----

	/**
	 * The text as SNBT, e.g. {text:"Bob",color:"red",bold:true,italic:false}. Italic is
	 * always written out because item names and lore are italic unless told otherwise.
	 * A gradient becomes one coloured piece per character.
	 */
	public String snbt(String text) {
		StringBuilder flags = new StringBuilder();
		if (bold) {
			flags.append(",bold:true");
		}
		flags.append(",italic:").append(italic);
		if (underlined) {
			flags.append(",underlined:true");
		}
		if (strikethrough) {
			flags.append(",strikethrough:true");
		}
		if (obfuscated) {
			flags.append(",obfuscated:true");
		}
		if (font != 0) {
			flags.append(",font:").append(quote(FONTS[font]));
		}

		int[] chars = text.codePoints().toArray();
		if (!gradient || chars.length <= 1) {
			return "{text:" + quote(text) + colorTag(color) + flags + "}";
		}
		// Gradient: the style flags go on an empty parent so every character inherits them.
		StringBuilder extra = new StringBuilder();
		for (int i = 0; i < chars.length; i++) {
			if (i > 0) {
				extra.append(',');
			}
			extra.append("{text:").append(quote(new String(chars, i, 1))).append(colorTag(colorAt(i, chars.length))).append('}');
		}
		return "{text:\"\"" + flags + ",extra:[" + extra + "]}";
	}

	private static String colorTag(String color) {
		return color.equals("white") ? "" : ",color:" + quote(color);
	}

	static String quote(String value) {
		return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}

	// ---- preview ----

	/** The same text as a real component, to show exactly how it will look. */
	public Component preview(String text) {
		Style style = Style.EMPTY.withBold(bold).withItalic(italic).withUnderlined(underlined)
				.withStrikethrough(strikethrough).withObfuscated(obfuscated);
		if (font != 0) {
			style = style.withFont(new FontDescription.Resource(Identifier.parse(FONTS[font])));
		}
		int[] chars = text.codePoints().toArray();
		if (!gradient || chars.length <= 1) {
			return Component.literal(text).withStyle(style.withColor(rgb(color)));
		}
		MutableComponent out = Component.literal("").withStyle(style);
		for (int i = 0; i < chars.length; i++) {
			int rgb = rgb(colorAt(i, chars.length));
			out.append(Component.literal(new String(chars, i, 1)).withStyle(s -> s.withColor(rgb)));
		}
		return out;
	}

	/** Short description for the button, e.g. "red, bold, Enchanting table". */
	public String summary() {
		StringBuilder s = new StringBuilder(gradient ? color + " → " + color2 : color);
		if (bold) {
			s.append(", bold");
		}
		if (italic) {
			s.append(", italic");
		}
		if (underlined) {
			s.append(", underlined");
		}
		if (strikethrough) {
			s.append(", strike");
		}
		if (obfuscated) {
			s.append(", magic");
		}
		if (font != 0) {
			s.append(", ").append(FONT_NAMES[font]);
		}
		return s.toString().replace('_', ' ');
	}
}
