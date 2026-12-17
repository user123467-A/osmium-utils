package coords;

import osmiumutils.common.ColorScreen;
import osmiumutils.common.Hud;
import osmiumutils.common.OptionsScreen;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Buttons for the main menu ("myutils_menu" entrypoint). */
public class CoordsMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Coordinates|" + (Coords.enabled() ? "ON" : "OFF"), () -> Coords.setEnabled(!Coords.enabled()));
		add.accept(() -> "Coordinates|Settings", () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(settings(mc.gui.screen()));
		});
	}

	public static Screen settings(Screen parent) {
		Settings s = Settings.get();
		return new OptionsScreen("Coordinates", parent, () -> List.of(
				new OptionsScreen.Option(() -> "Coordinates: " + onOff(s.enabled), "Turns the box on or off", () -> s.enabled = !s.enabled),
				new OptionsScreen.Option(() -> "Direction: " + onOff(s.direction), "Show which way you face", () -> s.direction = !s.direction),
				new OptionsScreen.Option(() -> "Nether / Overworld: " + onOff(s.otherDimension),
						"Also show where this spot is in the Nether (or in the Overworld, when you're in the Nether)",
						() -> s.otherDimension = !s.otherDimension),
				new OptionsScreen.Option(() -> "Decimals: " + onOff(s.decimals), "120.5 instead of 120", () -> s.decimals = !s.decimals),
				new OptionsScreen.Option(() -> "Move & resize...", "Drag the box anywhere and change its size (Reset puts it back in the corner)", () -> {
					Minecraft mc = Minecraft.getInstance();
					mc.gui.setScreen(new Hud.MoveScreen("Coordinates", mc.gui.screen(), s.hud, Coords::spot, Coords::preview, s::save));
				}),
				new OptionsScreen.Option(() -> "Text colors...", "Pick any color for each part", () -> {
					Minecraft mc = Minecraft.getInstance();
					mc.gui.setScreen(new ColorScreen("Coordinates colors", mc.gui.screen(), List.of(
							new ColorScreen.Entry("XYZ", () -> s.positionColor, c -> s.positionColor = c, 0xFFFFFFFF),
							new ColorScreen.Entry("Direction", () -> s.directionColor, c -> s.directionColor = c, 0xFFFFFFFF),
							new ColorScreen.Entry("Nether", () -> s.otherColor, c -> s.otherColor = c, 0xFFFFFFFF)), s::save));
				}),
				new OptionsScreen.Option(() -> "Layout: " + s.layout.label, "Side by side or stacked",
						() -> s.layout = Settings.Layout.values()[(s.layout.ordinal() + 1) % Settings.Layout.values().length]),
				new OptionsScreen.Option(() -> "Background: " + onOff(s.background), "Dark box behind it", () -> s.background = !s.background)),
				s::save);
	}

	private static String onOff(boolean on) {
		return on ? "ON" : "OFF";
	}
}
