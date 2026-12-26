package saturation;

import osmiumutils.common.ColorScreen;
import osmiumutils.common.OptionsScreen;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Buttons for the main menu ("myutils_menu" entrypoint). */
public class SaturationMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Saturation|" + (Saturation.enabled() ? "ON" : "OFF"), () -> Saturation.setEnabled(!Saturation.enabled()));
		add.accept(() -> "Saturation|Settings", () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(settings(mc.gui.screen()));
		});
	}

	public static Screen settings(Screen parent) {
		Settings s = Settings.get();
		return new OptionsScreen("Saturation", parent, () -> List.of(
				new OptionsScreen.Option(() -> "Saturation: " + onOff(s.enabled), "Turns all of this on or off", () -> s.enabled = !s.enabled),
				new OptionsScreen.Option(() -> "On hunger bar: " + onOff(s.hungerBar), "Outline on the hunger bar for the saturation you have",
						() -> s.hungerBar = !s.hungerBar),
				new OptionsScreen.Option(() -> "Held food preview: " + onOff(s.heldFood), "Flashes what the food in your hand would give you",
						() -> s.heldFood = !s.heldFood),
				new OptionsScreen.Option(() -> "Food tooltips: " + onOff(s.tooltip), "Shows hunger and saturation in food tooltips",
						() -> s.tooltip = !s.tooltip),
				new OptionsScreen.Option(() -> "Color...", "Pick any color for the saturation outline and icons", () -> {
					Minecraft mc = Minecraft.getInstance();
					mc.gui.setScreen(new ColorScreen("Saturation color", mc.gui.screen(), List.of(
							new ColorScreen.Entry("Saturation", () -> s.color, c -> s.color = c, Settings.GOLD)), s::save));
				})),
				s::save);
	}

	private static String onOff(boolean on) {
		return on ? "ON" : "OFF";
	}
}
