package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
	@Accessor("leftPos")
	int statshud$getLeftPos();

	@Accessor("topPos")
	int statshud$getTopPos();

	@Accessor("imageWidth")
	int statshud$getImageWidth();

	@Accessor("hoveredSlot")
	Slot statshud$getHoveredSlot();
}
