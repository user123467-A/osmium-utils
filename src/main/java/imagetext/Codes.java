package imagetext;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * Book editor text: "&" codes like chat formatting codes. &0-&f colors, &#RRGGBB any color,
 * &l bold, &o italic, &n underline, &m strikethrough, &k scrambled, &r back to plain.
 * A color resets bold/italic/etc. like in vanilla. "&&" is a plain "&".
 */
public final class Codes {
	public static final String HELP = "&0-&f color  &#RRGGBB any color  &l bold  &o italic  &n underline  &m strike  &k magic  &r reset";

	private Codes() {
	}

	public static MutableComponent parse(String text) {
		MutableComponent out = Component.empty();
		Style style = Style.EMPTY;
		StringBuilder buf = new StringBuilder();
		int i = 0;
		while (i < text.length()) {
			char c = text.charAt(i);
			if (c == '&' && i + 1 < text.length()) {
				char code = Character.toLowerCase(text.charAt(i + 1));
				if (code == '&') {
					buf.append('&');
					i += 2;
					continue;
				}
				if (code == '#' && i + 8 <= text.length() && text.substring(i + 2, i + 8).matches("[0-9a-fA-F]{6}")) {
					flush(out, buf, style);
					style = Style.EMPTY.withColor(TextColor.fromRgb(Integer.parseInt(text.substring(i + 2, i + 8), 16)));
					i += 8;
					continue;
				}
				ChatFormatting f = ChatFormatting.getByCode(code);
				if (f != null) {
					flush(out, buf, style);
					if (f == ChatFormatting.RESET) {
						style = Style.EMPTY;
					} else if (f.ordinal() <= ChatFormatting.WHITE.ordinal()) { // the 16 colors come first
						style = Style.EMPTY.withColor(f);
					} else {
						style = style.applyFormat(f);
					}
					i += 2;
					continue;
				}
			}
			buf.append(c);
			i++;
		}
		flush(out, buf, style);
		return out;
	}

	private static void flush(MutableComponent out, StringBuilder buf, Style style) {
		if (buf.length() > 0) {
			out.append(Component.literal(buf.toString()).withStyle(style));
			buf.setLength(0);
		}
	}

	/** The text with every code taken out. */
	public static String plain(String text) {
		return parse(text).getString();
	}
}
