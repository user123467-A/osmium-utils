package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import net.minecraft.client.renderer.extract.LevelExtractor;
import statshud.Tweaks;

/** The Tweaks "Preview fire" button: shows the fire overlay for a few seconds without setting you on fire. */
@Mixin(LevelExtractor.class)
public class LevelExtractorMixin {
	@ModifyExpressionValue(method = "*", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/player/LocalPlayer;isOnFire()Z"))
	private boolean statshud$previewFire(boolean onFire) {
		return onFire || Tweaks.firePreview();
	}
}
