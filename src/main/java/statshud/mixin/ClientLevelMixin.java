package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientLevel;
import statshud.Tweaks;

/** "Hide block breaking": the cracks while mining and the burst when a block breaks. */
@Mixin(ClientLevel.class)
public class ClientLevelMixin {
	@Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
	private void statshud$hideDestroy(CallbackInfo info) {
		if (Tweaks.active() && Tweaks.hidden(Tweaks.Particle.BLOCK_BREAKING)) {
			info.cancel();
		}
	}

	// Before 1.21.9 the cracks come from ParticleEngine (ParticleEngineMixin).
	//? if >=1.21.9 {
	//? if >=26.3 {
	@Inject(method = "addBreakingBlockEffects", at = @At("HEAD"), cancellable = true)
	//?} else {
	/*@Inject(method = "addBreakingBlockEffect", at = @At("HEAD"), cancellable = true)
	*///?}
	private void statshud$hideBreaking(CallbackInfo info) {
		if (Tweaks.active() && Tweaks.hidden(Tweaks.Particle.BLOCK_BREAKING)) {
			info.cancel();
		}
	}
	//?}
}
