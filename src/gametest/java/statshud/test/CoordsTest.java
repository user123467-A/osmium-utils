package statshud.test;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import coords.Coords;
import coords.Settings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Coordinates against the server's position: negative spots, decimals, each direction, the Nether, hidden by reducedDebugInfo, its key. */
public class CoordsTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		TestKeys.bind(context);
		context.runOnClient(mc -> Settings.set(new Settings()));
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(40);
			run(world, "gamemode spectator @p");
			context.getInput().pressKey(InputConstants.KEY_PERIOD);
			context.waitTicks(3);
			if (!context.computeOnClient(mc -> Coords.enabled())) {
				throw new AssertionError("FAILED: its key did not turn Coordinates on");
			}
			run(world, "tp @p -100.5 120 35.25 180 0");
			context.waitTicks(10);
			expect(context, "XYZ: -101 120 35", "North (-Z)");
			run(world, "tp @p -100.5 120 35.25 90 0");
			context.waitTicks(10);
			expect(context, "XYZ: -101 120 35", "West (-X)");
			context.runOnClient(mc -> {
				Settings.get().decimals = true;
				Settings.get().otherDimension = true;
			});
			run(world, "tp @p -80.5 120 40.0 0 0");
			context.waitTicks(10);
			expect(context, "XYZ: -80.5 120.0 40.0", "South (+Z)", "Nether: -10.1 120.0 5.0");
			context.takeScreenshot("coordinates");
			context.runOnClient(mc -> Settings.get().decimals = false);
			run(world, "execute in minecraft:the_nether run tp @p -10.5 120 5.5 270 0");
			context.waitTicks(100);
			expect(context, "XYZ: -11 120 5", "East (+X)", "Overworld: -84 120 44");
			run(world, "gamerule minecraft:reduced_debug_info true");
			context.waitTicks(10);
			expect(context);
			run(world, "gamerule minecraft:reduced_debug_info false");
			context.getInput().pressKey(InputConstants.KEY_PERIOD);
			context.waitTicks(3);
			if (context.computeOnClient(mc -> Coords.enabled())) {
				throw new AssertionError("FAILED: its key did not turn Coordinates off");
			}
			System.out.println("[CoordsTest] PASS");
		}
		context.runOnClient(mc -> {
			Settings.set(new Settings());
			Settings.get().save();
		});
	}

	private static void run(TestSingleplayerContext world, String command) {
		world.getServer().runCommand(command);
	}

	private static void expect(ClientGameTestContext context, String... want) {
		List<String> shown = context.computeOnClient(mc -> Coords.lines(mc).stream().map(Coords.Line::text).toList());
		System.out.println("[CoordsTest] " + shown);
		if (!shown.equals(List.of(want))) {
			throw new AssertionError("FAILED: Coordinates show " + shown + ", wanted " + List.of(want));
		}
	}
}
