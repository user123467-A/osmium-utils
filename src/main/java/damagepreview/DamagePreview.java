package damagepreview;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Damage Preview: shows above the mob or player you are looking at how much
 * damage your next hit will do, for a normal hit, a crit and your current swing
 * charge, after their armor and protection.
 *
 * Key O turns it on/off, N (or /damagepreview) opens the settings screen.
 *
 * Standalone feature: its own entrypoint, keys, settings file and lang file under the
 * "damagepreview" namespace. It uses nothing from the rest of the mod, so the
 * package can be moved into its own mod as is.
 */
public class DamagePreview implements ClientModInitializer {
	public static final String ID = "damagepreview";
	private static final double RANGE = 32.0;

	private static final int WHITE = 0xFFFFFFFF;
	private static final int GOLD = 0xFFFFAA00;
	private static final int AQUA = 0xFF55FFFF;
	private static final int GREEN = 0xFF55FF55;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int RED = 0xFFFF5555;

	private static LivingEntity target;
	private static DamageCalc.Result result;
	/** True while the target is in view; false while it is only lingering. */
	private static boolean inView;
	private static long lastSeenMillis;
	private static boolean openSettings;

	public record Line(String text, int color) {
	}

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyCategory.get();
		KeyMapping toggleKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.damagepreview.toggle", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));
		KeyMapping settingsKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.damagepreview.settings", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (toggleKey.consumeClick()) {
				Settings st = Settings.get();
				st.enabled = !st.enabled;
				st.save();
			}
			while (settingsKey.consumeClick()) {
				openSettings = true;
			}
			// The chat box is still closing when a command runs, so open on the tick after.
			if (openSettings && mc.player != null && mc.gui.screen() == null) {
				openSettings = false;
				mc.gui.setScreen(new SettingsScreen(null));
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
				dispatcher.register(ClientCommands.literal(ID).executes(c -> {
					openSettings = true;
					return 1;
				})));

		LevelExtractionEvents.END_EXTRACTION.register(context -> {
			Minecraft mc = Minecraft.getInstance();
			update(mc);
			draw(mc, context.deltaTracker().getGameTimeDeltaPartialTick(false));
		});
	}

	public static boolean enabled() {
		return Settings.get().enabled;
	}

	public static void setEnabled(boolean value) {
		Settings.get().enabled = value;
	}

	/** Whether the current target is in view (false while it is only lingering). */
	public static boolean inView() {
		return inView;
	}

	/** The entity the preview is showing, or null. */
	public static LivingEntity target() {
		return target;
	}

	/** The numbers currently shown, or null. */
	public static DamageCalc.Result result() {
		return result;
	}

	/** Re-picks the target and recomputes; called every frame. */
	public static void update(Minecraft mc) {
		LocalPlayer player = mc.player;
		Settings st = Settings.get();
		if (!st.enabled || player == null || mc.level == null || player.isSpectator()) {
			target = null;
			result = null;
			return;
		}
		long now = System.currentTimeMillis();
		LivingEntity picked = pick(player, st);
		if (picked != null) {
			target = picked;
			inView = true;
			lastSeenMillis = now;
		} else {
			inView = false;
			// Keep the last one up for a moment after looking away, while it is still around.
			if (target != null && (now - lastSeenMillis > st.lingerSeconds * 1000 || !valid(player, target, st)
					|| target.distanceTo(player) > RANGE)) {
				target = null;
			}
		}
		result = target == null ? null : DamageCalc.compute(player, target);
	}

	private static boolean valid(LocalPlayer player, Entity e, Settings st) {
		if (!(e instanceof LivingEntity living) || e == player || !living.isAlive() || e.isRemoved() || e.isSpectator()
				|| !e.isPickable()) {
			return false;
		}
		return switch (st.targets) {
			case ALL -> true;
			case PLAYERS -> e instanceof Player;
			case MOBS -> !(e instanceof Player);
		};
	}

	/**
	 * The entity under the crosshair if there is one; otherwise the one closest to
	 * the middle of the screen within the aim angle, that you can see, up to 32
	 * blocks away. The current target is kept while it stays in the angle so the
	 * text doesn't jump between people standing close together.
	 */
	private static LivingEntity pick(LocalPlayer player, Settings st) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(RANGE));
		HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double max = block.getType() == HitResult.Type.MISS ? RANGE : block.getLocation().distanceTo(eye);
		Vec3 blockEnd = eye.add(look.scale(max));
		AABB ray = player.getBoundingBox().expandTowards(look.scale(max)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, blockEnd, ray, e -> valid(player, e, st), max * max);
		if (hit != null && hit.getEntity() instanceof LivingEntity living) {
			return living;
		}
		if (st.aim.degrees <= 0) {
			return null;
		}

		double cos = Math.cos(Math.toRadians(st.aim.degrees));
		LivingEntity best = null;
		double bestAngle = Double.MAX_VALUE;
		for (Entity e : player.level().getEntities(player, player.getBoundingBox().inflate(RANGE), e -> valid(player, e, st))) {
			double angle = angleTo(eye, look, e);
			if (angle < cos || e.distanceTo(player) > RANGE || !player.hasLineOfSight(e)) {
				continue;
			}
			// Bigger is closer to the crosshair. Small bonus for the current target to stop flicker.
			double score = angle + (e == target ? 0.02 : 0);
			if (best == null || score > bestAngle) {
				best = (LivingEntity) e;
				bestAngle = score;
			}
		}
		return best;
	}

	/** Cosine of the angle between where you look and the nearest point of the entity's body. */
	private static double angleTo(Vec3 eye, Vec3 look, Entity e) {
		AABB box = e.getBoundingBox();
		// Point on the body closest to the line of sight, so big mobs and close players count by their edge.
		double t = Math.max(0, box.getCenter().subtract(eye).dot(look));
		Vec3 along = eye.add(look.scale(t));
		Vec3 nearest = new Vec3(
				Math.clamp(along.x, box.minX, box.maxX),
				Math.clamp(along.y, box.minY, box.maxY),
				Math.clamp(along.z, box.minZ, box.maxZ));
		Vec3 to = nearest.subtract(eye);
		double len = to.length();
		return len < 1e-6 ? 1.0 : to.dot(look) / len;
	}

	/** The lines shown above the target with the current settings, top line first. */
	public static List<Line> lines(DamageCalc.Result r) {
		return lines(r, Settings.get());
	}

	/**
	 * The lines shown above the target, top line first. Hit and crit go at the
	 * bottom, closest to the head, so they stay on screen at sword range.
	 */
	public static List<Line> lines(DamageCalc.Result r, Settings st) {
		List<Line> lines = new ArrayList<>();
		if (st.showHp) {
			lines.add(new Line("HP " + fmt(r.health()), GRAY));
		}
		if (st.showShield && r.blocked()) {
			lines.add(new Line("Shield up - hit blocked", RED));
		}
		if (r.charge() < 0.999F) {
			if (st.showNow) {
				lines.add(new Line("Now " + fmt(r.now()) + " (" + Math.round(r.charge() * 100) + "% charged)", AQUA));
			}
		} else if (st.showCritReady && r.nowIsCrit()) {
			lines.add(new Line("Crit ready", GREEN));
		}
		if (st.showCrit) {
			lines.add(new Line("Crit " + fmt(r.crit()) + hits(r, r.crit(), st), GOLD));
		}
		if (st.showHit) {
			lines.add(new Line("Hit " + fmt(r.normal()) + hits(r, r.normal(), st), WHITE));
		}
		return lines;
	}

	private static String hits(DamageCalc.Result r, double damage, Settings st) {
		int hits = r.hitsToKill(damage);
		if (hits < 0 || !st.showHitsToKill) {
			return "";
		}
		String text = hits == 1 ? "  KILL" : "  " + hits + " hits";
		if (r.isPlayer() && st.showRegen) {
			// Players can heal from saturation between hits; we can't see their food, so show the worst case.
			int regen = r.hitsToKillWithRegen(damage);
			if (regen > DamageCalc.MAX_HITS) {
				text += " (they out-heal you)";
			} else if (regen > hits) {
				text += " (up to " + regen + " if they regen)";
			}
		}
		return text;
	}

	private static String fmt(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}

	private static void draw(Minecraft mc, float partialTick) {
		if (target == null || result == null || mc.player == null) {
			return;
		}
		Vec3 pos = target.getPosition(partialTick);
		double distance = mc.player.getEyePosition(partialTick).distanceTo(pos);
		// Grow with distance so it stays readable, like a name tag would not.
		float scale = (float) (TextGizmo.Style.DEFAULT_SCALE * Settings.get().size.scale * Math.max(1.0, distance / 6.0));
		double rowHeight = 0.24 * scale / TextGizmo.Style.DEFAULT_SCALE;
		if (target.isRemoved()) {
			return;
		}
		double y = target.getBbHeight() + (target.shouldShowName() ? 0.5 : 0.25) * scale / TextGizmo.Style.DEFAULT_SCALE;

		List<Line> lines = lines(result);
		try (var collection = mc.levelRenderer.collectPerFrameRenderThreadGizmos()) {
			for (int i = lines.size() - 1; i >= 0; i--) {
				Line line = lines.get(i);
				// Dimmed while it only lingers after you looked away.
				int color = inView ? line.color() : ARGB.multiplyAlpha(line.color(), 0.55f);
				Gizmos.billboardText(line.text(), pos.add(0, y, 0), TextGizmo.Style.forColorAndCentered(color).withScale(scale))
						.setAlwaysOnTop();
				y += rowHeight;
			}
		}
	}
}
