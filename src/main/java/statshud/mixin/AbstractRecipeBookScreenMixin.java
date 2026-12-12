package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
//? if >=1.21.2 {
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
//?}
//? if >=1.21.9 {
import net.minecraft.client.input.MouseButtonEvent;
//?}
import statshud.StatsHudClient;

/**
 * The recipe book takes clicks before the screen's own buttons do, so a left
 * click on the Lock / Unlock buttons is handled here first.
 */
//? if >=1.21.2 {
@Mixin(AbstractRecipeBookScreen.class)
//?} else {
/*@Mixin({net.minecraft.client.gui.screens.inventory.InventoryScreen.class,
		net.minecraft.client.gui.screens.inventory.CraftingScreen.class,
		net.minecraft.client.gui.screens.inventory.AbstractFurnaceScreen.class})
*///?}
public class AbstractRecipeBookScreenMixin {
	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	//? if >=1.21.9 {
	private void statshud$lockButtonsFirst(MouseButtonEvent event, boolean doubleClick,
			CallbackInfoReturnable<Boolean> info) {
		double mouseX = event.x(), mouseY = event.y();
		int mouseButton = event.button();
	//?} else {
	/*private void statshud$lockButtonsFirst(double mouseX, double mouseY, int mouseButton,
			CallbackInfoReturnable<Boolean> info) {
	*///?}
		if (mouseButton != 0) {
			return;
		}
		for (Button button : StatsHudClient.LOCK_BUTTONS) {
			if (button.visible && button.isMouseOver(mouseX, mouseY)) {
				button.playDownSound(Minecraft.getInstance().getSoundManager());
				//? if >=1.21.9 {
				button.onPress(event);
				//?} else {
				/*button.onPress();
				*///?}
				info.setReturnValue(true);
				return;
			}
		}
	}
}
