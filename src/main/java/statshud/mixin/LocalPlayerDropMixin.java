package statshud.mixin;

//? if <26.3 {
/*import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.player.LocalPlayer;
import statshud.Locks;

// Q / Ctrl+Q while holding a locked item. From 26.3 this is MultiPlayerGameModeMixin.
@Mixin(LocalPlayer.class)
public class LocalPlayerDropMixin {
	@Inject(method = "drop", at = @At("HEAD"), cancellable = true)
	private void statshud$protectDrop(boolean all, CallbackInfoReturnable<Boolean> info) {
		if (Locks.isLocked(((LocalPlayer) (Object) this).getInventory().getSelectedItem())) {
			Locks.warn();
			info.setReturnValue(false);
		}
	}
}
*///?}
