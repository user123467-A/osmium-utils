package fpsping;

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
public class FpsPingMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "FPS & Ping|" + (FpsPing.enabled() ? "ON" : "OFF"), () -> FpsPing.setEnabled(!FpsPing.enabled()));
		add.accept(() -> "FPS & Ping|Settings", () -> {
			Minecraft mc = Minecraft.getInstance();
			mc.gui.setScreen(settings(mc.gui.screen()));
		});
	}

	public static Screen settings(Screen parent) {
		Settings s = Settings.get();
		return new OptionsScreen("FPS & Ping", parent, () -> List.of(
				new OptionsScreen.Option(() -> "FPS & Ping: " + onOff(s.enabled), "Turns the box on or off", () -> s.enabled = !s.enabled),
				new OptionsScreen.Option(() -> "FPS: " + onOff(s.fps), "Show your frames per second", () -> s.fps = !s.fps),
				new OptionsScreen.Option(() -> "Ping: " + onOff(s.ping), "Show your ping, as the server reports it (it updates every so often)",
						() -> s.ping = !s.ping),
				new OptionsScreen.Option(() -> "Move & resize...", "Drag the box anywhere and change its size (Reset puts it back in the corner)", () -> {
					Minecraft mc = Minecraft.getInstance();
					mc.gui.setScreen(new Hud.MoveScreen("FPS & Ping", mc.gui.screen(), s.hud, FpsPing::spot, FpsPing::preview, s::save));
				}),
				new OptionsScreen.Option(() -> "Text colors...", "Pick any color for the FPS and for the ping", () -> {
					Minecraft mc = Minecraft.getInstance();
					mc.gui.setScreen(new ColorScreen("FPS & Ping colors", mc.gui.screen(), List.of(
							new ColorScreen.Entry("FPS", () -> s.fpsColor, c -> s.fpsColor = c, 0xFFFFFFFF),
							new ColorScreen.Entry("Ping", () -> s.pingColor, c -> s.pingColor = c, 0xFFFFFFFF)), s::save));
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
