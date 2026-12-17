package freelook;

import osmiumutils.common.OptionsScreen;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;

/** Buttons for the main menu ("myutils_menu" entrypoint). */
public class FreeLookMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Free Look|" + (FreeLook.enabled() ? "ON" : "OFF"), () -> FreeLook.setEnabled(!FreeLook.enabled()));
		add.accept(() -> "Free Look|Settings", () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(settings(mc.gui.screen()));
		});
	}

	public static Screen settings(Screen parent) {
		Settings s = Settings.get();
		return new OptionsScreen("Free Look", parent, () -> List.of(
				new OptionsScreen.Option(() -> "Free Look: " + (s.enabled ? "ON" : "OFF"),
						"Look around in third person without turning. Some servers don't allow it: turn it off there", () -> s.enabled = !s.enabled),
				new OptionsScreen.Option(() -> "Key: " + FreeLook.keyName(), "Opens Controls to pick the key (\"Free Look: look around\")", () -> {
					Minecraft mc = Minecraft.getInstance();
					mc.gui.setScreen(new KeyBindsScreen(mc.gui.screen(), mc.options));
				}),
				new OptionsScreen.Option(() -> "Mode: " + (s.toggle ? "Toggle" : "Hold"),
						"Hold the key to look around, or press it once to start and again to stop", () -> s.toggle = !s.toggle)),
				s::save);
	}
}
