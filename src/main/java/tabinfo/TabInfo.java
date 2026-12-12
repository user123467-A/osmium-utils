package tabinfo;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/**
 * Tab Info: shows the player-list (tab) entry of the player you are looking at
 * above their head: the server's tab name (ranks etc.), the tab scoreboard
 * score, game mode and ping. No need to hold Tab.
 *
 * Standalone feature: its own entrypoint, key, and lang file under the
 * "tabinfo" namespace. It imports nothing from the rest of the mod, so the
 * package can be moved into its own mod as is.
 */
public class TabInfo implements ClientModInitializer {
	public static final String ID = "tabinfo";
	private static final double RANGE = 32.0;

	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int GREEN = 0xFF55FF55;
	private static final int YELLOW = 0xFFFFFF55;
	private static final int GOLD = 0xFFFFAA00;
	private static final int RED = 0xFFFF5555;

	private static boolean enabled = true;
	private static Player target;
	private static Player forcedTarget;
	private static List<Line> lines = List.of();

	/** The kinds of piece in a tab entry. Each is picked on or off in the screen (key U); scores are picked per objective. */
	public enum Part {
		RANK("Before name (rank)"), NAME("Name"), AFTER("After name"), SCORE("Tab score"), MODE("Game mode"), PING("Ping");

		public final String title;

		Part(String title) {
			this.title = title;
		}
	}

	/** One row of text above the head; text may contain § formatting codes. */
	public record Line(String text, int color) {
	}

	/**
	 * One piece of a tab entry. key is what the on/off pick is saved under: the
	 * part's name, or "SCORE:<objective>" so each server/world's tab score is
	 * picked on its own and stays picked when you come back to it.
	 */
	public record Piece(Part part, String key, String text, int color) {
		Piece(Part part, String text, int color) {
			this(part, part.name(), text, color);
		}
	}

	/** A kind of piece that can be picked in the screen's top row: its save key and a label. */
	public record Pick(String key, String title) {
	}

	/** Save key for the tab score of one scoreboard objective. */
	public static String scoreKey(Objective objective) {
		return Part.SCORE.name() + ":" + objective.getName();
	}

	/** What can be picked right now: the name parts, the tab score showing in this world (if any), game mode and ping. */
	public static List<Pick> picks(Scoreboard scoreboard) {
		List<Pick> out = new ArrayList<>();
		for (Part part : Part.values()) {
			if (part != Part.SCORE) {
				out.add(new Pick(part.name(), part.title));
				continue;
			}
			Objective objective = scoreboard.getDisplayObjective(DisplaySlot.LIST);
			if (objective != null) {
				out.add(new Pick(scoreKey(objective), "Score: " + objective.getDisplayName().getString()));
			}
		}
		return out;
	}

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyCategory.get();
		KeyMapping toggleKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.tabinfo.toggle", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));
		KeyMapping screenKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.tabinfo.screen", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));
		TabInfoConfig.load();

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (toggleKey.consumeClick()) {
				enabled = !enabled;
			}
			while (screenKey.consumeClick()) {
				if (mc.gui.screen() == null) {
					mc.gui.setScreen(new TabInfoScreen());
				}
			}
		});

		LevelExtractionEvents.END_EXTRACTION.register(context -> {
			Minecraft mc = Minecraft.getInstance();
			update(mc);
			draw(mc, context.deltaTracker().getGameTimeDeltaPartialTick(false));
		});
	}

	public static boolean enabled() {
		return enabled;
	}

	public static void setEnabled(boolean value) {
		enabled = value;
	}

	/** The player whose tab info is shown, or null. */
	public static Player target() {
		return target;
	}

	/** The rows currently shown, top first. */
	public static List<Line> lines() {
		return lines;
	}

	/** For tests: show this player (e.g. yourself in third person) instead of the one you look at. Null to clear. */
	public static void forceTarget(Player player) {
		forcedTarget = player;
	}

	/** Re-picks the target and rebuilds the rows; called every frame. */
	public static void update(Minecraft mc) {
		target = null;
		lines = List.of();
		LocalPlayer player = mc.player;
		ClientPacketListener connection = mc.getConnection();
		if (!enabled || player == null || mc.level == null || connection == null) {
			return;
		}
		Player picked = forcedTarget != null ? forcedTarget : pick(player);
		if (picked == null) {
			return;
		}
		PlayerInfo info = connection.getPlayerInfo(picked.getUUID());
		if (info == null) {
			return; // NPCs that are not in the tab list
		}
		List<Line> shown = lines(info, mc.level.getScoreboard(), TabInfoConfig::shows);
		if (shown.isEmpty()) {
			return;
		}
		target = picked;
		lines = shown;
	}

	/** The player in the middle of the screen, up to 32 blocks away, not behind blocks. */
	private static Player pick(LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		HitResult block = player.level().clip(new ClipContext(eye, eye.add(look.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double max = block.getType() == HitResult.Type.MISS ? RANGE : block.getLocation().distanceTo(eye);
		Vec3 end = eye.add(look.scale(max));
		AABB box = player.getBoundingBox().expandTowards(look.scale(max)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box,
				e -> e instanceof Player p && p != player && p.isAlive(), max * max);
		return hit != null && hit.getEntity() instanceof Player p ? p : null;
	}

	/** The rows above the head, top first, using only the pieces whose key show() accepts. Rank, name and after-name share a row. */
	public static List<Line> lines(PlayerInfo info, Scoreboard scoreboard, Predicate<String> show) {
		List<Line> out = new ArrayList<>();
		StringBuilder nameRow = new StringBuilder();
		for (Piece piece : pieces(info, scoreboard)) {
			if (!show.test(piece.key())) {
				continue;
			}
			switch (piece.part()) {
				case RANK, NAME, AFTER -> {
					if (!nameRow.isEmpty()) {
						nameRow.append("§r ");
					}
					nameRow.append(piece.text());
				}
				default -> out.add(new Line(piece.text(), piece.color()));
			}
		}
		if (!nameRow.isEmpty()) {
			out.addFirst(new Line(nameRow.toString(), WHITE));
		}
		return out;
	}

	/**
	 * Every piece of one tab entry. The tab name (or, without one, the name with its
	 * team prefix/suffix, as the tab list shows it) is split around the player's
	 * own name, so ranks before it and tags after it can be picked on their own.
	 */
	public static List<Piece> pieces(PlayerInfo info, Scoreboard scoreboard) {
		List<Piece> out = new ArrayList<>();
		String playerName = info.getProfile().name();
		Component tabName = info.getTabListDisplayName();
		if (tabName == null) {
			tabName = PlayerTeam.formatNameForTeam(info.getTeam(), Component.literal(playerName));
		}
		String plain = tabName.getString();
		int at = plain.toLowerCase(Locale.ROOT).indexOf(playerName.toLowerCase(Locale.ROOT));
		if (at < 0) {
			addPiece(out, Part.RANK, tabName, plain, 0, plain.length());
		} else {
			addPiece(out, Part.RANK, tabName, plain, 0, at);
			addPiece(out, Part.NAME, tabName, plain, at, at + playerName.length());
			addPiece(out, Part.AFTER, tabName, plain, at + playerName.length(), plain.length());
		}
		Objective objective = scoreboard.getDisplayObjective(DisplaySlot.LIST);
		if (objective != null) {
			ReadOnlyScoreInfo score = scoreboard.getPlayerScoreInfo(ScoreHolder.fromGameProfile(info.getProfile()), objective);
			if (score != null) {
				String value;
				if (objective.getRenderType() == ObjectiveCriteria.RenderType.HEARTS) {
					value = "§c\u2764 " + score.value();
				} else {
					NumberFormat format = objective.numberFormatOrDefault(StyledFormat.PLAYER_LIST_DEFAULT);
					value = Legacy.of(score.formatValue(format));
				}
				out.add(new Piece(Part.SCORE, scoreKey(objective), Legacy.of(objective.getDisplayName()) + "§r§7: " + value, GRAY));
			}
		}
		GameType mode = info.getGameMode();
		if (mode != null && mode != GameType.SURVIVAL) {
			out.add(new Piece(Part.MODE, mode.getLongDisplayName().getString(), GRAY));
		}
		out.add(pingPiece(info.getLatency()));
		return out;
	}

	/** Adds the characters from..to of the tab name as a piece, without the spaces around them. */
	private static void addPiece(List<Piece> out, Part part, Component tabName, String plain, int from, int to) {
		while (from < to && Character.isWhitespace(plain.charAt(from))) {
			from++;
		}
		while (to > from && Character.isWhitespace(plain.charAt(to - 1))) {
			to--;
		}
		if (from < to) {
			out.add(new Piece(part, Legacy.of(tabName, from, to), WHITE));
		}
	}

	/** Same buckets as the bars in the vanilla tab list. */
	static Piece pingPiece(int latency) {
		if (latency < 0) {
			return new Piece(Part.PING, "Ping ?", GRAY);
		}
		int color = latency < 150 ? GREEN : latency < 300 ? YELLOW : latency < 600 ? GOLD : RED;
		return new Piece(Part.PING, "Ping " + latency + "ms", color);
	}

	/** Removes § codes. */
	static final class ChatFormattingCodes {
		private ChatFormattingCodes() {
		}

		static String strip(String text) {
			return text.replaceAll("§.", "");
		}
	}

	private static void draw(Minecraft mc, float partialTick) {
		if (target == null || lines.isEmpty() || mc.player == null) {
			return;
		}
		Vec3 pos = target.getPosition(partialTick);
		double distance = mc.player.getEyePosition(partialTick).distanceTo(pos);
		float scale = (float) (TextGizmo.Style.DEFAULT_SCALE * Math.max(1.0, distance / 6.0));
		double rowHeight = 0.24 * scale / TextGizmo.Style.DEFAULT_SCALE;
		double y = target.getBbHeight() + (target.shouldShowName() ? 0.5 : 0.25) * scale / TextGizmo.Style.DEFAULT_SCALE;
		// Sit on top of the damage preview's rows if that feature is installed and showing this player.
		y += OtherOverlays.rowsAbove(target) * rowHeight;

		try (var collection = mc.levelRenderer.collectPerFrameRenderThreadGizmos()) {
			for (int i = lines.size() - 1; i >= 0; i--) {
				Line line = lines.get(i);
				Gizmos.billboardText(line.text(), pos.add(0, y, 0), TextGizmo.Style.forColorAndCentered(line.color()).withScale(scale))
						.setAlwaysOnTop();
				y += rowHeight;
			}
		}
	}

	/** Turns a chat component into a string with § codes, which the text gizmo renders. */
	static final class Legacy {
		private Legacy() {
		}

		static String of(Component component) {
			return of(component, 0, Integer.MAX_VALUE);
		}

		/** Only the characters from..to of the component's plain text, with their styles. */
		static String of(Component component, int from, int to) {
			StringBuilder sb = new StringBuilder();
			int[] pos = { 0 };
			component.visit((style, whole) -> {
				int start = pos[0];
				pos[0] += whole.length();
				int a = Math.max(from, start) - start;
				int b = Math.min(to, pos[0]) - start;
				if (a >= b) {
					return java.util.Optional.empty();
				}
				String text = whole.substring(a, b);
				sb.append("§r");
				if (style.getColor() != null) {
					sb.append('§').append(nearest(style.getColor().getValue()));
				}
				if (style.isObfuscated()) sb.append("§k");
				if (style.isBold()) sb.append("§l");
				if (style.isStrikethrough()) sb.append("§m");
				if (style.isUnderlined()) sb.append("§n");
				if (style.isItalic()) sb.append("§o");
				sb.append(text);
				return java.util.Optional.empty();
			}, net.minecraft.network.chat.Style.EMPTY);
			return sb.toString();
		}

		private static final int[] COLORS = { 0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
				0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF };
		private static final String CODES = "0123456789abcdef";

		/** Code of the closest of the 16 legacy colors to an RGB value (hex colors can't be written with § codes). */
		static char nearest(int rgb) {
			int best = 15;
			long bestDist = Long.MAX_VALUE;
			for (int i = 0; i < COLORS.length; i++) {
				int c = COLORS[i];
				long dr = ((c >> 16) & 255) - ((rgb >> 16) & 255);
				long dg = ((c >> 8) & 255) - ((rgb >> 8) & 255);
				long db = (c & 255) - (rgb & 255);
				long dist = dr * dr + dg * dg + db * db;
				if (dist < bestDist) {
					bestDist = dist;
					best = i;
				}
			}
			return CODES.charAt(best);
		}
	}

	/**
	 * Optional, reflection-only link to the Damage Preview feature so the two stacks
	 * don't draw on top of each other. If that class isn't present it does nothing,
	 * so this package still works on its own.
	 */
	static final class OtherOverlays {
		private static boolean looked;
		private static MethodHandle dpTarget;
		private static MethodHandle dpResult;
		private static MethodHandle dpLines;

		private OtherOverlays() {
		}

		/**
		 * DamagePreview.lines(Result), or lines(Result, Settings) with Settings.get()
		 * filled in, whichever that version of the feature has.
		 */
		private static MethodHandle linesHandle(Class<?> dp, Class<?> result) throws ReflectiveOperationException {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			for (java.lang.reflect.Method m : dp.getMethods()) {
				if (!m.getName().equals("lines") || !java.lang.reflect.Modifier.isStatic(m.getModifiers())
						|| m.getParameterCount() == 0 || m.getParameterTypes()[0] != result) {
					continue;
				}
				MethodHandle h = lookup.unreflect(m);
				if (m.getParameterCount() == 1) {
					return h;
				}
				if (m.getParameterCount() == 2) {
					Class<?> settings = m.getParameterTypes()[1];
					MethodHandle get = lookup.findStatic(settings, "get", MethodType.methodType(settings));
					return MethodHandles.foldArguments(MethodHandles.permuteArguments(h, MethodType.methodType(h.type().returnType(), settings, result), 1, 0), get);
				}
			}
			throw new NoSuchMethodException("lines");
		}

		static int rowsAbove(Player player) {
			if (!looked) {
				looked = true;
				try {
					Class<?> dp = Class.forName("damagepreview.DamagePreview");
					Class<?> result = Class.forName("damagepreview.DamageCalc$Result");
					MethodHandles.Lookup lookup = MethodHandles.publicLookup();
					dpTarget = lookup.findStatic(dp, "target", MethodType.methodType(net.minecraft.world.entity.LivingEntity.class));
					dpResult = lookup.findStatic(dp, "result", MethodType.methodType(result));
					dpLines = linesHandle(dp, result);
				} catch (ReflectiveOperationException | LinkageError e) {
					dpTarget = null;
				}
			}
			if (dpTarget == null) {
				return 0;
			}
			try {
				if (dpTarget.invoke() != player) {
					return 0;
				}
				Object result = dpResult.invoke();
				return result == null ? 0 : ((List<?>) dpLines.invoke(result)).size();
			} catch (Throwable e) {
				return 0;
			}
		}
	}
}
