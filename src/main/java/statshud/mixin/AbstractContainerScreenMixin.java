package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.Slot;
import statshud.Locks;

@Mixin(AbstractContainerScreen.class)
public class AbstractContainerScreenMixin {
	/** Lock mode: a left or right click on a slot locks / unlocks it and does nothing else. */
	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void statshud$lockModeClick(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> info) {
		if (Locks.mode() == Locks.Mode.NONE) {
			return;
		}
		Slot slot = statshud$hovered();
		if (slot != null) {
			Locks.applyMode(slot);
			info.setReturnValue(true);
		}
	}

	/** Also swallow the release of that click, which is when the game would move the item. */
	@Inject(method = "mouseReleased", at = @At("HEAD"), cancellable = true)
	private void statshud$lockModeRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> info) {
		if (Locks.mode() != Locks.Mode.NONE && statshud$hovered() != null) {
			info.setReturnValue(true);
		}
	}

	private Slot statshud$hovered() {
		//? if >=26.4 {
		/*var widget = ((AbstractContainerScreenAccessor) this).statshud$getHoveredSlotWidget();
		return widget == null ? null : widget.slot();
		*///?} else {
		return ((AbstractContainerScreenAccessor) this).statshud$getHoveredSlot();
		//?}
	}

	//? if <26.4 {
	/** Red overlay on locked items, in every screen that shows the player's inventory (26.4+: SlotWidgetMixin). */
	@Inject(method = "extractSlot", at = @At("TAIL"))
	private void statshud$drawLock(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo info) {
		if (Locks.isLocked(slot)) {
			Locks.drawLocked(graphics, slot.x, slot.y);
		}
	}
	//?}
}
