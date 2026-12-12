package statshud.test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import com.mojang.brigadier.arguments.StringArgumentType;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;

/**
 * Test-only commands for MenuTest: a /mutest command and enough list entries that the commands
 * list has to scroll and one has an argument, which Osmium Utils' own few commands don't give.
 */
public class TestCommands implements ClientModInitializer, Supplier<Map<String, String>> {
	static boolean ran;

	@Override
	public void onInitializeClient() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
				ClientCommands.literal("mutest")
						.then(ClientCommands.literal("ran").executes(c -> {
							ran = true;
							return 1;
						}))
						.then(ClientCommands.literal("copy")
								.then(ClientCommands.argument("x", StringArgumentType.word()).executes(c -> 1)))));
	}

	@Override
	public Map<String, String> get() {
		Map<String, String> m = new LinkedHashMap<>();
		m.put("Test|/mutest ran", "Sets a flag");
		for (int i = 1; i <= 8; i++) {
			m.put("Test|/mutest filler" + i, "Filler so the list scrolls");
		}
		m.put("Test|/mutest copy <x>", "Has an argument");
		return m;
	}
}
