package statshud.test;

import java.util.EnumSet;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.ScoreHolder;
import tabinfo.TabInfo;
import tabinfo.TabInfoConfig;
import tabinfo.TabInfoScreen;

/**
 * Sets up what a server plugin would: a custom tab name with a rank, a tab-list
 * scoreboard objective and a ping, sent from the server over the real packet.
 * Checks the client got them and that Tab Info shows them, that it ignores
 * non-players, and that the toggle hides it. Screenshot shows it above the
 * player in third person.
 */
public class TabInfoTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		TestKeys.bind(context);
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			var server = world.getServer();
			context.waitTicks(40);
			server.runCommand("gamemode creative @p");
			server.runCommand("time set noon");
			server.runCommand("tp @p 0.5 -60 0.5 0 0");
			server.runCommand("scoreboard objectives add kills dummy {\"text\":\"Kills\",\"color\":\"red\"}");
			server.runCommand("scoreboard objectives setdisplay list kills");
			server.runCommand("scoreboard players set @p kills 7");

			// Fresh install: nothing picked yet.
			context.runOnClient(mc -> TabInfoConfig.reset());
			// What a rank plugin sends: tab name "[Owner] <name> [Guild]" and a ping.
			String name = context.computeOnClient(mc -> mc.player.getGameProfile().name());
			server.runOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().get(0);
				Component tabName = Component.literal("[Owner] ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
						.append(Component.literal(name).withStyle(ChatFormatting.WHITE))
						.append(Component.literal(" [Guild]").withColor(0x40E0E0));
				player.connection.send(playerInfoPacket(s, player, 187, tabName));
			});
			context.waitTicks(10);

			int serverScore = server.computeOnServer(s -> {
				ServerPlayer player = s.getPlayerList().getPlayers().get(0);
				var objective = s.getScoreboard().getObjective("kills");
				return s.getScoreboard().getPlayerScoreInfo(ScoreHolder.fromGameProfile(player.getGameProfile()), objective).value();
			});
			if (serverScore != 7) {
				throw new AssertionError("FAILED: server score is " + serverScore);
			}

			// 1. Nothing is picked yet, so nothing shows: new things start off.
			List<String> texts = shown(context);
			if (!texts.isEmpty()) {
				throw new AssertionError("FAILED: unpicked pieces shown: " + texts);
			}
			System.out.println("[TabInfoTest] PASS: new pieces start hidden");

			// 2. Open the picker (U) and turn pieces on, in the player list and the top row.
			openScreen(context);
			boolean markedNew = context.computeOnClient(mc -> TabInfoConfig.isNew("RANK") && TabInfoConfig.isNew("SCORE:kills"));
			if (!markedNew) {
				throw new AssertionError("FAILED: first-time pieces not marked new");
			}
			context.takeScreenshot("tab-info-screen-new");
			clickPiece(context, "RANK", false);
			clickPiece(context, "AFTER", false);
			clickPiece(context, "SCORE:kills", false);
			clickPiece(context, "PING", false);
			clickPiece(context, "MODE", true);
			context.takeScreenshot("tab-info-screen");
			closeScreen(context);
			texts = shown(context);
			System.out.println("[TabInfoTest] lines: " + texts);
			String joined = String.join(" | ", texts).replaceAll("§.", "");
			for (String want : new String[] { "[Owner] [Guild]", "Kills: 7", "Creative", "Ping 187ms" }) {
				if (!joined.contains(want)) {
					throw new AssertionError("FAILED: missing '" + want + "' in " + joined);
				}
			}
			if (joined.contains(name) || !texts.get(0).contains("§6§l[Owner]") || !texts.get(texts.size() - 1).startsWith("Ping")) {
				throw new AssertionError("FAILED: name shown though not picked, or rank colors / order wrong: " + texts);
			}
			if (context.computeOnClient(mc -> TabInfoConfig.isNew("RANK"))) {
				throw new AssertionError("FAILED: still marked new after closing the screen");
			}
			System.out.println("[TabInfoTest] PASS: picked pieces show on everyone");

			// 3. "Another world" with a different tab score: it's new, so it starts hidden; the Kills pick is kept.
			server.runCommand("scoreboard objectives add coins dummy \"Coins\"");
			server.runCommand("scoreboard players set @p coins 120");
			server.runCommand("scoreboard objectives setdisplay list coins");
			context.waitTicks(5);
			joined = String.join(" | ", shown(context)).replaceAll("§.", "");
			if (joined.contains("Coins") || joined.contains("Kills")) {
				throw new AssertionError("FAILED: new Coins score should start hidden: " + joined);
			}
			openScreen(context);
			if (!context.computeOnClient(mc -> TabInfoConfig.isNew("SCORE:coins"))) {
				throw new AssertionError("FAILED: Coins not marked new");
			}
			context.takeScreenshot("tab-info-screen-other-world");
			closeScreen(context);
			// Back to the first world's tab score: still on, nothing to click again.
			server.runCommand("scoreboard objectives setdisplay list kills");
			context.waitTicks(5);
			joined = String.join(" | ", shown(context)).replaceAll("§.", "");
			if (!joined.contains("Kills: 7")) {
				throw new AssertionError("FAILED: Kills pick lost after switching back: " + joined);
			}
			// And after a restart (reload the saved file).
			context.runOnClient(mc -> TabInfoConfig.load());
			joined = String.join(" | ", shown(context)).replaceAll("§.", "");
			String saved = savedConfig(context);
			if (!joined.contains("Kills: 7") || !joined.contains("[Owner]") || context.computeOnClient(mc -> TabInfoConfig.shows("SCORE:coins"))
					|| context.computeOnClient(mc -> TabInfoConfig.isNew("SCORE:coins"))) {
				throw new AssertionError("FAILED: picks not kept after reload: " + joined + " file " + saved);
			}
			System.out.println("[TabInfoTest] PASS: picks are kept per score across worlds and restarts; new ones start off");

			// 4. Only ranks: turn the rest off, then add the name.
			openScreen(context);
			clickPiece(context, "AFTER", false);
			clickPiece(context, "SCORE:kills", false);
			clickPiece(context, "PING", false);
			clickPiece(context, "MODE", true);
			context.takeScreenshot("tab-info-screen-ranks-only");
			texts = shown(context);
			System.out.println("[TabInfoTest] ranks only: " + texts);
			if (texts.size() != 1 || !texts.get(0).replaceAll("§.", "").equals("[Owner]")) {
				throw new AssertionError("FAILED: expected only the rank after the clicks, got " + texts);
			}
			clickPiece(context, "NAME", false);
			texts = shown(context);
			if (texts.size() != 1 || !texts.get(0).replaceAll("§.", "").equals("[Owner] " + name)) {
				throw new AssertionError("FAILED: expected rank + name, got " + texts);
			}
			closeScreen(context);
			System.out.println("[TabInfoTest] PASS: ranks only");
			context.runOnClient(mc -> {
				for (TabInfo.Part part : TabInfo.Part.values()) {
					TabInfoConfig.set(part.name(), true);
				}
				TabInfoConfig.set("SCORE:kills", true);
			});

			context.computeOnClient(mc -> {
				var info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
				if (info.getLatency() != 187 || info.getTabListDisplayName() == null) {
					throw new AssertionError("FAILED: client tab entry not updated: ping " + info.getLatency() + " name " + info.getTabListDisplayName());
				}
				TabInfo.forceTarget(mc.player);
				TabInfo.update(mc);
				if (TabInfo.target() != mc.player) {
					throw new AssertionError("FAILED: no tab info target");
				}
				return null;
			});

			// 3. Only players: looking straight at a zombie shows nothing.
			server.runCommand("summon zombie 0.5 -60 3.5 {NoAI:1b,Silent:1b,Tags:[\"z\"]}");
			context.waitTicks(10);
			boolean zombieTarget = context.computeOnClient(mc -> {
				TabInfo.forceTarget(null);
				TabInfo.update(mc);
				return TabInfo.target() != null;
			});
			if (zombieTarget) {
				throw new AssertionError("FAILED: tab info picked a non-player");
			}
			server.runCommand("kill @e[tag=z]");
			System.out.println("[TabInfoTest] PASS: non-players ignored");

			// 4. Toggle hides it.
			int hidden = context.computeOnClient(mc -> {
				TabInfo.setEnabled(false);
				TabInfo.forceTarget(mc.player);
				TabInfo.update(mc);
				int n = TabInfo.lines().size();
				TabInfo.setEnabled(true);
				return n;
			});
			if (hidden != 0) {
				throw new AssertionError("FAILED: toggle off still shows " + hidden + " lines");
			}
			System.out.println("[TabInfoTest] PASS: toggle hides it");

			// Picture: yourself from the front, info above your head.
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(20);
			context.takeScreenshot("tab-info");
			context.runOnClient(mc -> {
				mc.options.setCameraType(CameraType.FIRST_PERSON);
				TabInfo.forceTarget(null);
			});
		}
	}

	/** The rows Tab Info shows on yourself right now. */
	private static List<String> shown(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			TabInfo.forceTarget(mc.player);
			TabInfo.update(mc);
			return TabInfo.lines().stream().map(TabInfo.Line::text).toList();
		});
	}

	private static void openScreen(ClientGameTestContext context) {
		context.getInput().pressKey(InputConstants.KEY_U);
		context.waitTicks(5);
		if (!context.computeOnClient(mc -> mc.gui.screen() instanceof TabInfoScreen)) {
			throw new AssertionError("FAILED: U did not open the tab info screen");
		}
	}

	private static void closeScreen(ClientGameTestContext context) {
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
	}

	private static String savedConfig(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			try {
				return java.nio.file.Files.readString(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("tabinfo.json"));
			} catch (java.io.IOException e) {
				throw new AssertionError(e);
			}
		});
	}

	/** Clicks the piece saved under key with the mouse: in the top row of buttons, or in the player list. */
	private static void clickPiece(ClientGameTestContext context, String key, boolean topRow) {
		int[] at = context.computeOnClient(mc -> {
			TabInfoScreen screen = (TabInfoScreen) mc.gui.screen();
			List<TabInfoScreen.Chip> chips = topRow ? screen.buttons() : screen.chips(new java.util.ArrayList<>());
			for (TabInfoScreen.Chip chip : chips) {
				if (chip.key().equals(key)) {
					return new int[] { chip.x() + chip.w() / 2, chip.y() + 7, mc.getWindow().getGuiScale() };
				}
			}
			throw new AssertionError("FAILED: no " + key + " piece on screen");
		});
		boolean before = context.computeOnClient(mc -> TabInfoConfig.shows(key));
		context.getInput().setCursorPos(at[0] * at[2], at[1] * at[2]);
		context.waitTicks(2);
		context.getInput().pressMouse(0);
		context.waitTicks(3);
		if (context.computeOnClient(mc -> TabInfoConfig.shows(key)) == before) {
			throw new AssertionError("FAILED: clicking " + key + " did not flip it");
		}
	}

	/** Builds the player-info update packet (ping + tab name) exactly as it would come off the wire. */
	private static ClientboundPlayerInfoUpdatePacket playerInfoPacket(net.minecraft.server.MinecraftServer server, ServerPlayer player,
			int latency, Component name) {
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess());
		buf.writeEnumSet(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
				ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME), ClientboundPlayerInfoUpdatePacket.Action.class);
		buf.writeVarInt(1);
		buf.writeUUID(player.getUUID());
		buf.writeVarInt(latency);
		FriendlyByteBuf.writeNullable(buf, name, ComponentSerialization.TRUSTED_STREAM_CODEC);
		return ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buf);
	}
}
