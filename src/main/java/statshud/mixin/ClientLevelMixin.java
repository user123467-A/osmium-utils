package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import statshud.Tweaks;

/** "Hide block breaking": the cracks while mining and the burst when a block breaks. */
@Mixin(ClientLevel.class)
public class ClientLevelMixin {
	@Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
	private void statshud$hideDestroy(BlockPos pos, BlockState state, CallbackInfo info) {
		if (Tweaks.hidden(Tweaks.Particle.BLOCK_BREAKING)) {
			info.cancel();
		}
	}

	@Inject(method = "addBreakingBlockEffects", at = @At("HEAD"), cancellable = true)
	private void statshud$hideBreaking(BlockPos pos, Direction side, boolean flag, CallbackInfo info) {
		if (Tweaks.hidden(Tweaks.Particle.BLOCK_BREAKING)) {
			info.cancel();
		}
	}
}
