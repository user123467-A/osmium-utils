package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.ScreenEffectRenderer;
import statshud.Tweaks;

/** Lower or hidden fire overlay, and the size of the totem that pops up on screen. */
@Mixin(ScreenEffectRenderer.class)
public class ScreenEffectRendererMixin {
	//? if >=26.2 {
	private static final String statshud$FIRE = "submitFire";
	//?} else {
	/*private static final String statshud$FIRE = "renderFire";
	*///?}

	@Inject(method = statshud$FIRE, at = @At("HEAD"), cancellable = true)
	private static void statshud$fireStart(CallbackInfo info, @Local(argsOnly = true) PoseStack pose) {
		Tweaks.Settings s = Tweaks.view();
		if (s.hideFire) {
			info.cancel();
			return;
		}
		pose.pushPose();
		pose.translate(0f, -0.6f * s.fireLower, 0f);
	}

	@Inject(method = statshud$FIRE, at = @At("RETURN"))
	private static void statshud$fireEnd(CallbackInfo info, @Local(argsOnly = true) PoseStack pose) {
		pose.popPose();
	}

	// Before 1.21.6 the totem is drawn by GameRenderer (GameRendererTotemMixin).
	//? if >=1.21.6 {
	@Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
	private void statshud$hideTotem(CallbackInfo info) {
		if (Tweaks.view().totemSize <= 0f) {
			info.cancel();
		}
	}

	@WrapOperation(method = "renderItemActivationAnimation", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
	private void statshud$totemSize(PoseStack pose, float x, float y, float z, Operation<Void> original) {
		float size = Tweaks.view().totemSize;
		original.call(pose, x * size, y * size, z * size);
	}
	//?}
}
