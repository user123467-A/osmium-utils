package statshud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import statshud.SizedParticle;
import statshud.Tweaks;

/** Drops particles of the kinds turned off in Tweaks before they are made, and tells the others their kind for their size. */
@Mixin(ParticleEngine.class)
public class ParticleMixin {
	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
	private void statshud$hideParticle(ParticleOptions options, double x, double y, double z, double dx, double dy,
			double dz, CallbackInfoReturnable<Particle> info) {
		if (Tweaks.active() && Tweaks.anyParticleHidden() && Tweaks.hides(options)) {
			info.setReturnValue(null);
		}
	}

	@ModifyExpressionValue(method = "createParticle", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/particle/ParticleEngine;makeParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)Lnet/minecraft/client/particle/Particle;"))
	private Particle statshud$rememberKind(Particle particle, @Local(argsOnly = true) ParticleOptions options) {
		if (particle instanceof SizedParticle sized) {
			sized.statshud$setKind(Tweaks.kind(options));
		}
		return particle;
	}
}
