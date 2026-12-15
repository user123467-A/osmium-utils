//? if <1.21.9 {
/*package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.particle.ParticleEngine;
import statshud.Tweaks;

// "Hide block breaking" before 1.21.9: the cracks while mining (1.21.9+: ClientLevelMixin).
@Mixin(ParticleEngine.class)
public class ParticleEngineMixin {
	@Inject(method = "crack", at = @At("HEAD"), cancellable = true)
	private void statshud$hideBreaking(CallbackInfo info) {
		if (Tweaks.active() && Tweaks.hidden(Tweaks.Particle.BLOCK_BREAKING)) {
			info.cancel();
		}
	}
}
*///?}
