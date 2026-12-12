package myutils;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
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
public class MyUtils implements ClientModInitializer {
	public static final String ID = "osmium";
	private static boolean openMenu;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyCategory.get();
		KeyMapping menuKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.myutils.menu", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 0));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (menuKey.consumeClick()) {
				openMenu = true;
			}
			// The chat box is still closing when the command runs, so open on the tick after.
			if (openMenu && mc.player != null && mc.gui.screen() == null) {
				openMenu = false;
				mc.gui.setScreen(new MenuScreen());
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
				dispatcher.register(ClientCommands.literal(ID).executes(c -> {
					openMenu = true;
					return 1;
				})));
	}
}
