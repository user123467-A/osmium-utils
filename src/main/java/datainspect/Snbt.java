package datainspect;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Splits SNBT text (as Tag.toString() writes it) into colored pieces and lays it out on one
 * line or indented over many. Works on the text only, so it is the same on every game version.
 */
public final class Snbt {
	public enum Kind {
		KEY, STRING, NUMBER, BOOL, PUNCT, ID, PLAIN, NOTE
	}

	/** A run of text of one kind. */
	public record Seg(String text, Kind kind) {
	}

	/** One output row: its pieces, left to right. */
	public record Line(List<Seg> segs) {
		public String text() {
			StringBuilder sb = new StringBuilder();
			for (Seg s : segs) {
				sb.append(s.text());
			}
			return sb.toString();
		}
	}

	/** How to lay it out. maxWidth/maxLines/maxChars of 0 mean no limit. */
	public record Layout(boolean multiLine, int indent, int maxWidth, int maxLines, int maxChars) {
	}

	private static final Pattern NUMBER = Pattern.compile("[-+]?(\\d+\\.?\\d*|\\.\\d+)([eE][-+]?\\d+)?[bBsSlLfFdD]?");
	private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
	/** Containers whose one-line form is at most this long stay on one line in multi-line mode. */
	private static final int INLINE = 34;

	private Snbt() {
	}

	/** Splits SNBT text into tokens (whitespace outside strings is dropped). */
	public static List<Seg> tokens(String snbt) {
		List<Seg> out = new ArrayList<>();
		List<Character> open = new ArrayList<>(); // '{' or '['
		int i = 0;
		int n = snbt.length();
		while (i < n) {
			char c = snbt.charAt(i);
			if (Character.isWhitespace(c)) {
				i++;
				continue;
			}
			if ("{}[],:;".indexOf(c) >= 0) {
				if (c == '{' || c == '[') {
					open.add(c);
				} else if ((c == '}' || c == ']') && !open.isEmpty()) {
					open.removeLast();
				}
				out.add(new Seg(String.valueOf(c), Kind.PUNCT));
				i++;
				continue;
			}
			int start = i;
			Kind kind;
			if (c == '"' || c == '\'') {
				i++;
				while (i < n && snbt.charAt(i) != c) {
					i += snbt.charAt(i) == '\\' ? 2 : 1;
				}
				i = Math.min(n, i + 1);
				String inner = snbt.substring(start + 1, Math.max(start + 1, i - 1));
				kind = ID.matcher(inner).matches() ? Kind.ID : Kind.STRING;
			} else {
				while (i < n && "{}[],:;\"'".indexOf(snbt.charAt(i)) < 0 && !Character.isWhitespace(snbt.charAt(i))) {
					i++;
				}
				String word = snbt.substring(start, i);
				kind = NUMBER.matcher(word).matches() ? Kind.NUMBER
						: word.equals("true") || word.equals("false") ? Kind.BOOL : Kind.PLAIN;
			}
			if (!open.isEmpty() && open.getLast() == '{' && nextChar(snbt, i) == ':') {
				kind = Kind.KEY;
			}
			out.add(new Seg(snbt.substring(start, i), kind));
		}
		return out;
	}

	private static char nextChar(String s, int i) {
		while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
			i++;
		}
		return i < s.length() ? s.charAt(i) : 0;
	}

	/** Lays the SNBT out as rows, applying the limits; a gray note says what was cut. */
	public static List<Line> format(String snbt, Layout layout) {
		List<Seg> tokens = tokens(snbt);
		List<List<Seg>> rows = new ArrayList<>();
		List<Seg> row = new ArrayList<>();
		rows.add(row);
		int depth = 0;
		for (int t = 0; t < tokens.size(); t++) {
			Seg tok = tokens.get(t);
			String s = tok.text();
			if (tok.kind() == Kind.PUNCT && (s.equals("{") || s.equals("["))) {
				int close = matching(tokens, t);
				if (!layout.multiLine() || length(tokens, t, close) <= INLINE) {
					for (int k = t; k <= close; k++) {
						row.add(spaced(tokens.get(k), layout.multiLine()));
					}
					t = close;
					continue;
				}
				row.add(tok);
				// Typed arrays: keep "I;" on the opening row.
				if (t + 2 < tokens.size() && tokens.get(t + 2).text().equals(";")) {
					row.add(tokens.get(++t));
					row.add(tokens.get(++t));
				}
				depth++;
				row = newRow(rows, depth, layout.indent());
				continue;
			}
			if (layout.multiLine() && tok.kind() == Kind.PUNCT && (s.equals("}") || s.equals("]"))) {
				depth = Math.max(0, depth - 1);
				if (!onlyIndent(row)) {
					row = newRow(rows, depth, layout.indent());
				} else {
					row.clear();
					indent(row, depth, layout.indent());
				}
				row.add(tok);
				continue;
			}
			if (layout.multiLine() && s.equals(",") && tok.kind() == Kind.PUNCT) {
				row.add(tok);
				row = newRow(rows, depth, layout.indent());
				continue;
			}
			row.add(spaced(tok, layout.multiLine()));
		}
		List<Line> lines = new ArrayList<>();
		for (List<Seg> r : rows) {
			if (!onlyIndent(r)) {
				lines.addAll(wrap(r, layout.maxWidth()));
			}
		}
		return limit(lines, layout);
	}

	/** ":" and "," get a space after them in multi-line mode, for readability. */
	private static Seg spaced(Seg tok, boolean multiLine) {
		if (multiLine && tok.kind() == Kind.PUNCT && (tok.text().equals(":") || tok.text().equals(","))) {
			return new Seg(tok.text() + " ", Kind.PUNCT);
		}
		return tok;
	}

	private static List<Seg> newRow(List<List<Seg>> rows, int depth, int indent) {
		List<Seg> row = new ArrayList<>();
		indent(row, depth, indent);
		rows.add(row);
		return row;
	}

	private static void indent(List<Seg> row, int depth, int indent) {
		if (depth * indent > 0) {
			row.add(new Seg(" ".repeat(depth * indent), Kind.PLAIN));
		}
	}

	private static boolean onlyIndent(List<Seg> row) {
		for (Seg s : row) {
			if (!s.text().isBlank()) {
				return false;
			}
		}
		return true;
	}

	private static int matching(List<Seg> tokens, int open) {
		int depth = 0;
		for (int k = open; k < tokens.size(); k++) {
			Seg s = tokens.get(k);
			if (s.kind() != Kind.PUNCT) {
				continue;
			}
			if (s.text().equals("{") || s.text().equals("[")) {
				depth++;
			} else if (s.text().equals("}") || s.text().equals("]")) {
				if (--depth == 0) {
					return k;
				}
			}
		}
		return tokens.size() - 1;
	}

	private static int length(List<Seg> tokens, int from, int to) {
		int len = 0;
		for (int k = from; k <= to; k++) {
			String t = tokens.get(k).text();
			len += t.length() + (t.equals(":") || t.equals(",") ? 1 : 0);
		}
		return len;
	}

	/** Splits a row longer than maxWidth characters; continuation rows keep the row's indent plus two. */
	private static List<Line> wrap(List<Seg> row, int maxWidth) {
		List<Line> out = new ArrayList<>();
		int lead = 0;
		if (!row.isEmpty() && row.getFirst().text().isBlank()) {
			lead = row.getFirst().text().length();
		}
		String pad = " ".repeat(Math.min(lead + 2, Math.max(0, maxWidth / 2)));
		List<Seg> cur = new ArrayList<>();
		int width = 0;
		boolean content = false; // anything but indent on the current row
		for (Seg seg : row) {
			String text = seg.text();
			while (maxWidth > 0 && width + text.length() > maxWidth) {
				boolean fitsNextRow = text.length() <= maxWidth - pad.length();
				if (content && fitsNextRow) {
					// Move the whole piece to the next row rather than cutting it.
				} else {
					int room = Math.max(1, maxWidth - width);
					cur.add(new Seg(text.substring(0, Math.min(room, text.length())), seg.kind()));
					text = text.substring(Math.min(room, text.length()));
				}
				out.add(new Line(cur));
				cur = new ArrayList<>();
				cur.add(new Seg(pad, Kind.PLAIN));
				width = pad.length();
				content = false;
			}
			if (!text.isEmpty()) {
				cur.add(new Seg(text, seg.kind()));
				width += text.length();
				content |= !text.isBlank();
			}
		}
		if (!cur.isEmpty()) {
			out.add(new Line(cur));
		}
		return out;
	}

	private static List<Line> limit(List<Line> lines, Layout layout) {
		List<Line> out = new ArrayList<>();
		int chars = 0;
		int total = 0;
		for (Line l : lines) {
			total += l.text().length();
		}
		for (Line l : lines) {
			if (layout.maxLines() > 0 && out.size() >= layout.maxLines()) {
				out.add(note("... " + (lines.size() - out.size()) + " more lines (copy to see all)"));
				return out;
			}
			int len = l.text().length();
			if (layout.maxChars() > 0 && chars + len > layout.maxChars()) {
				out.add(note("... " + (total - chars) + " more characters (copy to see all)"));
				return out;
			}
			chars += len;
			out.add(l);
		}
		return out;
	}

	private static Line note(String text) {
		return new Line(List.of(new Seg(text, Kind.NOTE)));
	}
}
