package statshud.test;

import com.mojang.blaze3d.platform.InputConstants;

import freelook.FreeLook;
import freelook.Settings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;

/**
 * Free Look, turning with the call the game makes for mouse movement: the camera turns, the player doesn't (on the client or the server) and keeps
 * walking straight; letting go puts the old view back. Also toggle mode, the OFF switch and F5 during it.
 */
public class FreeLookTest implements FabricClientGameTest {
	private static final int KEY = InputConstants.KEY_LALT;

	@Override
	public void runTest(ClientGameTestContext context) {
		TestKeys.bind(context);
		context.runOnClient(mc -> Settings.set(new Settings()));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			world.getServer().runCommand("gamemode creative @p");
			world.getServer().runCommand("fill -5 150 -5 5 150 30 minecraft:stone");
			world.getServer().runCommand("tp @p 0.5 151 0.5 0 0");
			context.waitTicks(20);

			context.getInput().holdKey(KEY);
			context.waitTicks(3);
			check(context, true, CameraType.THIRD_PERSON_BACK, "holding the key");
			context.runOnClient(mc -> mc.player.turn(600, 150));
			context.waitTicks(5);
			float[] a = angles(context, world);
			System.out.println("[FreeLookTest] camera " + a[0] + "/" + a[1] + ", player " + a[2] + "/" + a[3] + ", server " + a[4] + "/" + a[5]);
			if (Math.abs(a[0]) < 20 || Math.abs(a[1]) < 5 || a[2] != 0 || a[3] != 0 || a[4] != 0 || a[5] != 0) {
				throw new AssertionError("FAILED: the mouse should turn only the camera");
			}
			context.takeScreenshot("free-look");
			context.getInput().holdKeyFor(InputConstants.KEY_W, 20);
			context.waitTicks(10);
			double[] at = world.getServer().computeOnServer(s -> {
				ServerPlayer p = s.getPlayerList().getPlayers().get(0);
				return new double[] {p.getX(), p.getZ()};
			});
			if (Math.abs(at[0] - 0.5) > 0.05 || at[1] < 2) {
				throw new AssertionError("FAILED: walking went to " + at[0] + ", " + at[1] + " instead of straight ahead");
			}
			context.getInput().releaseKey(KEY);
			context.waitTicks(3);
			check(context, false, CameraType.FIRST_PERSON, "letting go");
			a = angles(context, world);
			if (a[0] != 0 || a[1] != 0) {
				throw new AssertionError("FAILED: the camera did not come back: " + a[0] + "/" + a[1]);
			}
			context.runOnClient(mc -> mc.player.turn(100, 0));
			context.waitTicks(3);
			if (angles(context, world)[2] == 0) {
				throw new AssertionError("FAILED: the mouse no longer turns the player afterwards");
			}
			System.out.println("[FreeLookTest] PASS: hold");

			context.runOnClient(mc -> Settings.get().toggle = true);
			context.getInput().pressKey(KEY);
			context.waitTicks(5);
			check(context, true, CameraType.THIRD_PERSON_BACK, "toggling on");
			context.getInput().pressKey(InputConstants.KEY_F5);
			context.waitTicks(3);
			context.getInput().pressKey(KEY);
			context.waitTicks(3);
			check(context, false, CameraType.THIRD_PERSON_FRONT, "toggling off after F5");
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
			System.out.println("[FreeLookTest] PASS: toggle");

			context.runOnClient(mc -> Settings.get().enabled = false);
			context.getInput().pressKey(KEY);
			context.waitTicks(3);
			check(context, false, CameraType.FIRST_PERSON, "the key while it's OFF");
			System.out.println("[FreeLookTest] PASS: OFF");
		}
		context.runOnClient(mc -> {
			Settings.set(new Settings());
			Settings.get().save();
		});
	}

	private static void check(ClientGameTestContext context, boolean active, CameraType view, String when) {
		CameraType now = context.computeOnClient(mc -> mc.options.getCameraType());
		if (context.computeOnClient(mc -> FreeLook.active()) != active || now != view) {
			throw new AssertionError("FAILED: after " + when + ": active " + !active + " or view " + now + ", wanted " + active + " and " + view);
		}
	}

	/** Yaw and pitch of the camera, of the player here, and of the player on the server. */
	private static float[] angles(ClientGameTestContext context, TestSingleplayerContext world) {
		float[] server = world.getServer().computeOnServer(s -> {
			ServerPlayer p = s.getPlayerList().getPlayers().get(0);
			return new float[] {p.getYRot(), p.getXRot()};
		});
		return context.computeOnClient(mc -> {
			var camera = mc.gameRenderer.mainCamera();
			return new float[] {camera.yRot(), camera.xRot(), mc.player.getYRot(), mc.player.getXRot(), server[0], server[1]};
		});
	}
}
