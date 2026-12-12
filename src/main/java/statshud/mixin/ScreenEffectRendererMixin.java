package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import statshud.Tweaks;

/** Lower or hidden fire overlay, and the size of the totem that pops up on screen. */
@Mixin(ScreenEffectRenderer.class)
public class ScreenEffectRendererMixin {
	@Inject(method = "submitFire", at = @At("HEAD"), cancellable = true)
	private static void statshud$fireStart(PoseStack pose, SubmitNodeCollector collector, TextureAtlasSprite sprite,
			CallbackInfo info) {
		Tweaks.Settings s = Tweaks.get();
		if (s.hideFire) {
			info.cancel();
			return;
		}
		pose.pushPose();
		pose.translate(0f, -0.6f * s.fireLower, 0f);
	}

	@Inject(method = "submitFire", at = @At("RETURN"))
	private static void statshud$fireEnd(PoseStack pose, SubmitNodeCollector collector, TextureAtlasSprite sprite,
			CallbackInfo info) {
		pose.popPose();
	}

	@Inject(method = "renderItemActivationAnimation", at = @At("HEAD"), cancellable = true)
	private void statshud$hideTotem(PlayerRenderState state, PoseStack pose, float partialTicks,
			SubmitNodeCollector collector, CallbackInfo info) {
		if (Tweaks.get().totemSize <= 0f) {
			info.cancel();
		}
	}

	@Redirect(method = "renderItemActivationAnimation", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
	private void statshud$totemSize(PoseStack pose, float x, float y, float z) {
		float size = Tweaks.get().totemSize;
		pose.scale(x * size, y * size, z * size);
	}
}
