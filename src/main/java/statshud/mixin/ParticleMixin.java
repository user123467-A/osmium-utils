package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import statshud.Tweaks;

/** Drops particles of the kinds turned off in Tweaks before they are made. */
@Mixin(ParticleEngine.class)
public class ParticleMixin {
	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
	private void statshud$hideParticle(ParticleOptions options, double x, double y, double z, double dx, double dy,
			double dz, CallbackInfoReturnable<Particle> info) {
		if (Tweaks.active() && Tweaks.anyParticleHidden() && Tweaks.hides(options)) {
			info.setReturnValue(null);
		}
	}
}
