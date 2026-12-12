package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import statshud.Locks;

/**
 * Every inventory click and item drop passes through here before reaching the
 * server. Locked items may move anywhere inside the player's own inventory, but
 * never out of it: no dropping, no putting them into chests or other containers.
 */
@Mixin(MultiPlayerGameMode.class)
public class MultiPlayerGameModeMixin {
	@Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
	private void statshud$protectLocked(int containerId, int slotId, int button, ContainerInput input, Player player,
			CallbackInfo info) {
		AbstractContainerMenu menu = player.containerMenu;
		ItemStack carried = menu.getCarried();
		Slot slot = slotId >= 0 && slotId < menu.slots.size() ? menu.slots.get(slotId) : null;
		boolean intoOtherContainer = slot != null && !Locks.isPlayerSlot(slot);

		boolean blocked = switch (input) {
			// Q / Ctrl+Q over a slot.
			case THROW -> Locks.isLocked(slot);
			// Clicking outside the window drops what you're holding; clicking a chest slot puts it in.
			case PICKUP -> Locks.isLocked(carried) && (slotId == AbstractContainerMenu.SLOT_CLICKED_OUTSIDE || intoOtherContainer);
			// Dragging a held stack across slots.
			case QUICK_CRAFT -> Locks.isLocked(carried) && intoOtherContainer;
			// Shift-click: inside the plain inventory it only moves between inventory sections;
			// with a chest (or any other container) open it would send the item into it.
			case QUICK_MOVE -> Locks.isLocked(slot) && !(menu instanceof InventoryMenu);
			// Number keys / F over a chest slot would swap a hotbar or offhand item into it.
			case SWAP -> intoOtherContainer && Locks.isLocked(button);
			default -> false;
		};
		if (blocked) {
			Locks.warn();
			info.cancel();
		}
	}

	//? if >=26.3 {
	/** Q / Ctrl+Q while holding a locked item (before 26.3: LocalPlayerDropMixin). */
	@Inject(method = "dropItem", at = @At("HEAD"), cancellable = true)
	private void statshud$protectDrop(LocalPlayer player, boolean fullStack, CallbackInfo info) {
		if (Locks.isLocked(player.getInventory().getSelectedItem())) {
			Locks.warn();
			info.cancel();
		}
	}
	//?}
}
