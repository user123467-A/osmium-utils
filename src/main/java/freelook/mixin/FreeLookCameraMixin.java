package freelook.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import freelook.FreeLook;
import net.minecraft.client.Camera;

/** In Free Look the camera uses its own angles; the game then moves it back (and out of walls) as it does for F5. */
@Mixin(Camera.class)
public class FreeLookCameraMixin {
	//? if >=26.1 {
	@ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
	//?} else {
	/*@ModifyExpressionValue(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
	*///?}
	private float freelook$yaw(float yaw) {
		return FreeLook.active() ? FreeLook.yaw() : yaw;
	}

	//? if >=26.1 {
	@ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
	//?} else {
	/*@ModifyExpressionValue(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
	*///?}
	private float freelook$pitch(float pitch) {
		return FreeLook.active() ? FreeLook.pitch() : pitch;
	}
}
