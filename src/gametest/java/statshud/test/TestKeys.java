package statshud.test;

import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.KeyMapping;

/**
 * Osmium Utils keys start unbound for players, so tests bind the keys they press first.
 * These are the keys the tests were written for.
 */
final class TestKeys {
	static final Map<String, Integer> KEYS = Map.ofEntries(
			Map.entry("key.myutils.menu", InputConstants.KEY_M),
			Map.entry("key.statshud.toggle", InputConstants.KEY_H),
			Map.entry("key.statshud.command_generator", InputConstants.KEY_Y),
			Map.entry("key.statshud.tweaks", InputConstants.KEY_K),
			Map.entry("key.statshud.reset_fishing", InputConstants.KEY_J),
			Map.entry("key.damagepreview.toggle", InputConstants.KEY_O),
			Map.entry("key.damagepreview.settings", InputConstants.KEY_N),
			Map.entry("key.tabinfo.toggle", InputConstants.KEY_I),
			Map.entry("key.tabinfo.screen", InputConstants.KEY_U),
			Map.entry("key.datainspect.toggle", InputConstants.KEY_B),
			Map.entry("key.datainspect.overlay", InputConstants.KEY_V),
			Map.entry("key.datainspect.lock", InputConstants.KEY_Z),
			Map.entry("key.datainspect.viewer", InputConstants.KEY_X),
			Map.entry("key.datainspect.settings", InputConstants.KEY_R),
			Map.entry("key.imagetext.open", InputConstants.KEY_P),
			Map.entry("key.fpsping.toggle", InputConstants.KEY_COMMA),
			Map.entry("key.coords.toggle", InputConstants.KEY_PERIOD),
			Map.entry("key.freelook.look", InputConstants.KEY_LALT),
			Map.entry("key.saturation.toggle", InputConstants.KEY_SEMICOLON),
			Map.entry("key.skinchanger.open", InputConstants.KEY_MINUS));

	private TestKeys() {
	}

	static void bind(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			for (KeyMapping key : mc.options.keyMappings) {
				Integer code = KEYS.get(key.getName());
				if (code != null) {
					key.setKey(InputConstants.Type.KEYBOARD.getOrCreate(code));
				}
			}
			KeyMapping.resetMapping();
		});
	}

	/** Back to how a new player has them: nothing bound. */
	static void unbind(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			for (KeyMapping key : mc.options.keyMappings) {
				if (KEYS.containsKey(key.getName())) {
					key.setKey(InputConstants.UNKNOWN);
				}
			}
			KeyMapping.resetMapping();
		});
	}
}
