package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import statshud.Tweaks;

/** The Tweaks "Preview fire" button: shows the fire overlay for a few seconds without setting you on fire. */
//? if >=26.3 {
@Mixin(net.minecraft.client.renderer.extract.LevelExtractor.class)
//?} else {
/*@Mixin(net.minecraft.client.renderer.ScreenEffectRenderer.class)
*///?}
public class LevelExtractorMixin {
	@ModifyExpressionValue(method = "*", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;isOnFire()Z"))
	//? if >=1.21.6 {
	private boolean statshud$previewFire(boolean onFire) {
	//?} else {
	/*private static boolean statshud$previewFire(boolean onFire) { // the screen effects were static
	*///?}
		return onFire || Tweaks.firePreview();
	}
}
