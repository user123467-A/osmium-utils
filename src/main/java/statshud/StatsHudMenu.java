package statshud;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Buttons for the Osmium Utils main menu ("myutils_menu" entrypoint): per feature an ON/OFF
 * switch and a Settings button under it, or one button that opens the feature. Uses only JDK
 * types for the hand-off, so this package doesn't depend on the menu.
 */
public class StatsHudMenu implements Consumer<BiConsumer<Supplier<String>, Runnable>> {
	@Override
	public void accept(BiConsumer<Supplier<String>, Runnable> add) {
		add.accept(() -> "Stats HUD|" + onOff(StatsHudClient.visible), () -> StatsHudClient.visible = !StatsHudClient.visible);
		add.accept(() -> "Stats HUD|Settings", () -> open(parent -> new OptionsScreen("Stats HUD", parent, List.of(
				new OptionsScreen.Option(() -> "Reset fishing average", StatsHudClient.fishing::reset)))));

		add.accept(() -> "Packs & Tweaks|Open", () -> open(parent -> Ui.open(Ui.lastTab)));
		add.accept(() -> "Command Generator|Open", () -> open(parent -> new CommandGenScreen()));
	}

	private static void open(java.util.function.Function<Screen, Screen> make) {
		Minecraft mc = Minecraft.getInstance();
		mc.gui.setScreen(make.apply(mc.gui.screen()));
	}

	private static String onOff(boolean on) {
		return on ? "ON" : "OFF";
	}

	/**
	 * Commands for the Osmium Utils commands list ("myutils_commands" entrypoint): "Section|/command" to what it does.
	 * JDK types only, so no dependency on the menu.
	 */
	public static class Commands implements Supplier<Map<String, String>> {
		@Override
		public Map<String, String> get() {
			Map<String, String> m = new LinkedHashMap<>();
			m.put("Packs & Tweaks|/packmixer", "Open the pack mixer");
			m.put("Packs & Tweaks|/tweaks", "Open tweaks");
			m.put("Command Generator|/cmdgen", "Open the command generator");
			return m;
		}
	}
}
