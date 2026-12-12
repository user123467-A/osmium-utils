package myutils;

import platform.Platform;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;

/**
 * Osmium Utils main menu: one key (M, or /osmium) opens a screen with a button for every
 * feature's menus and toggles.
 *
 * Standalone: features are found through the "myutils_menu" entrypoint, whose classes
 * implement plain {@code Consumer<BiConsumer<Supplier<String>, Runnable>>} (JDK types only).
 * So no feature imports this package and this package imports no feature: either side can
 * be moved into its own mod. See {@link MenuScreen} for the label format.
 */
public class MyUtils {
	public static final String ID = "osmium";
	private static boolean openMenu;

	public void onInitializeClient() {
		KeyMapping.Category category = KeyCategory.get();
		KeyMapping menuKey = Platform.key(
				new KeyMapping("key.myutils.menu", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 0));

		Platform.onTick(mc -> {
			while (menuKey.consumeClick()) {
				openMenu = true;
			}
			// The chat box is still closing when the command runs, so open on the tick after.
			if (openMenu && mc.player != null && mc.gui.screen() == null) {
				openMenu = false;
				mc.gui.setScreen(new MenuScreen());
			}
		});

		Platform.command(ID, () -> openMenu = true);
	}
}
