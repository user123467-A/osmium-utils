package statshud.mixin;

//? if >=26.4 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import statshud.Locks;

// Red overlay on locked items. From 26.4 each slot draws itself as a widget.
@Mixin(SlotWidget.class)
public abstract class SlotWidgetMixin {
	@Inject(method = "extractWidgetRenderState", at = @At("TAIL"))
	private void statshud$drawLock(GuiGraphicsExtractor graphics, CallbackInfo info) {
		SlotWidget self = (SlotWidget) (Object) this;
		if (self.slot().isActive() && Locks.isLocked(self.slot())) {
			Locks.drawLocked(graphics, self.getX() + 1, self.getY() + 1);
		}
	}
}
*///?}
