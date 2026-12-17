package freelook;

import osmiumutils.common.KeyCategory;

import platform.Platform;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/**
 * Free Look: while its key is held the view goes behind you (like F5) and the mouse turns only the camera. You keep
 * facing, walking and aiming the way you were, and nothing about it is sent to the server.
 */
public class FreeLook {
	private static KeyMapping key;
	private static boolean active;
	private static float yaw;
	private static float pitch;
	private static CameraType before;

	public void onInitializeClient() {
		key = Platform.key(new KeyMapping("key.freelook.look", InputConstants.Type.KEYBOARD,
				InputConstants.UNKNOWN.getValue(), KeyCategory.get(), 1));
		Platform.onTick(FreeLook::tick);
	}

	private static void tick(Minecraft mc) {
		boolean flip = false;
		while (key.consumeClick()) {
			flip = !flip;
		}
		boolean want = Settings.get().toggle ? active != flip : key.isDown();
		// Not while dead or spectating someone: that view isn't yours to turn.
		if (!enabled() || mc.player == null || !mc.player.isAlive() || mc.getCameraEntity() != mc.player) {
			want = false;
		}
		if (want && !active) {
			start(mc);
		} else if (!want && active) {
			stop(mc);
		}
	}

	private static void start(Minecraft mc) {
		yaw = mc.player.getYRot();
		pitch = mc.player.getXRot();
		before = mc.options.getCameraType();
		mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		active = true;
	}

	private static void stop(Minecraft mc) {
		active = false;
		// Someone who pressed F5 meanwhile keeps the view they picked.
		if (mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
			mc.options.setCameraType(before);
		}
	}

	public static boolean enabled() {
		return Settings.get().enabled;
	}

	public static void setEnabled(boolean on) {
		Settings.get().enabled = on;
		Settings.get().save();
	}

	/** Whether you're looking around right now. */
	public static boolean active() {
		return active;
	}

	public static float yaw() {
		return yaw;
	}

	public static float pitch() {
		return pitch;
	}

	/** Mouse movement, the same amounts the game would turn the player by. */
	public static void turn(double x, double y) {
		yaw += (float) x * 0.15f;
		pitch = Math.max(-90, Math.min(90, pitch + (float) y * 0.15f));
	}

	/** The key it's bound to, as Controls shows it. */
	static String keyName() {
		return key.getTranslatedKeyMessage().getString();
	}
}
