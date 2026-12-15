package statshud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.TerrainParticle;
import statshud.SizedParticle;
import statshud.Tweaks;

/**
 * Particle sizes from Tweaks. Only the drawn size changes, so particles move and collide as usual.
 * Runs late (priority) so it still works when another mod replaces the drawing method.
 */
@Mixin(value = SingleQuadParticle.class, priority = 1500)
public class SingleQuadParticleMixin implements SizedParticle {
	@Unique
	private Tweaks.Particle statshud$kind;
	@Unique
	private boolean statshud$kindKnown;

	@Override
	public void statshud$setKind(Tweaks.Particle kind) {
		statshud$kind = kind;
		statshud$kindKnown = true;
	}

	//? if >=26.1 {
	@ModifyExpressionValue(method = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/level/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V",
	//?} elif >=1.21.9 {
	/*@ModifyExpressionValue(method = "extractRotatedQuad(Lnet/minecraft/client/renderer/state/QuadParticleRenderState;Lorg/joml/Quaternionf;FFFF)V",
	*///?} else {
	/*@ModifyExpressionValue(method = "renderRotatedQuad(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lorg/joml/Quaternionf;FFFF)V",
	*///?}
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/particle/SingleQuadParticle;getQuadSize(F)F"))
	private float statshud$resize(float size) {
		if (!Tweaks.active()) {
			return size;
		}
		// Blocks being broken add their particles directly, without a type.
		Tweaks.Particle kind = statshud$kindKnown ? statshud$kind
				: (Object) this instanceof TerrainParticle ? Tweaks.Particle.BLOCK_BREAKING : null;
		return size * Tweaks.particleScale(kind);
	}
}
