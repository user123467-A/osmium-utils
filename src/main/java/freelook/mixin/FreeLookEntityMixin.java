package freelook.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import freelook.FreeLook;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/** In Free Look the mouse turns the camera instead of the player. */
@Mixin(Entity.class)
public class FreeLookEntityMixin {
	@Inject(method = "turn", at = @At("HEAD"), cancellable = true)
	private void freelook$turn(double x, double y, CallbackInfo info) {
		if (FreeLook.active() && (Object) this == Minecraft.getInstance().player) {
			FreeLook.turn(x, y);
			info.cancel();
		}
	}
}
