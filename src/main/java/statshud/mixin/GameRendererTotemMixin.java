//? if <1.21.6 {
/*package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.GameRenderer;
import statshud.Tweaks;

// The size of the totem that pops up on screen, before 1.21.6 (1.21.6+: ScreenEffectRendererMixin).
@Mixin(GameRenderer.class)
public class GameRendererTotemMixin {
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
}
*///?}
