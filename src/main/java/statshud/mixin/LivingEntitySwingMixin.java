package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import statshud.Tweaks;

/** Swing speed: only for your own player on this client, so others and the server see the normal swing. */
@Mixin(LivingEntity.class)
public class LivingEntitySwingMixin {
	//? if >=26.3 {
	@Inject(method = "getModifiedSwingDuration", at = @At("RETURN"), cancellable = true)
	//?} else {
	/*@Inject(method = "getCurrentSwingDuration", at = @At("RETURN"), cancellable = true)
	*///?}
	private void statshud$swingSpeed(CallbackInfoReturnable<Integer> info) {
		if ((Object) this == Minecraft.getInstance().player && Tweaks.active()) {
			info.setReturnValue(Tweaks.swingDuration(info.getReturnValue()));
		}
	}
}
