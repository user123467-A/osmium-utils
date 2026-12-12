package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.input.MouseButtonEvent;
import statshud.StatsHudClient;

/**
 * The recipe book takes clicks before the screen's own buttons do, so a left
 * click on the Lock / Unlock buttons is handled here first.
 */
@Mixin(AbstractRecipeBookScreen.class)
public class AbstractRecipeBookScreenMixin {
	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void statshud$lockButtonsFirst(MouseButtonEvent event, boolean doubleClick,
			CallbackInfoReturnable<Boolean> info) {
		if (event.button() != 0) {
			return;
		}
		for (Button button : StatsHudClient.LOCK_BUTTONS) {
			if (button.visible && button.isMouseOver(event.x(), event.y())) {
				button.playDownSound(Minecraft.getInstance().getSoundManager());
				button.onPress(event);
				info.setReturnValue(true);
				return;
			}
		}
	}
}
