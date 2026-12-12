package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ShieldItem;
import statshud.Tweaks;

/** Held item size / position / turn, shield height and the side shield. First person only. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public class FirstPersonHandsMixin {
	/** Position first, in screen space, so "up" is always up whatever the item does. */
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
	private void statshud$moveItem(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack pose,
			SubmitNodeCollector collector, int light, CallbackInfo info) {
		if (stack.isEmpty()) {
			return;
		}
		Tweaks.Held held = Tweaks.held(hand, stack);
		float y = held.y * 0.5f;
		if (stack.getItem() instanceof ShieldItem) {
			y -= Tweaks.get().shieldLower * 0.35f;
		}
		if (held.x != 0 || y != 0 || held.z != 0) {
			pose.translate(held.x * 0.5f * Tweaks.side(hand), y, -held.z * 0.5f);
		}
	}

	/** Size and turn last, right before the item is drawn, so it grows and turns around itself. */
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V"))
	private void statshud$scaleItem(PlayerRenderState player, FirstPersonHandsAndItemsRenderState state, float partialTicks,
			float pitch, InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack pose,
			SubmitNodeCollector collector, int light, CallbackInfo info) {
		Tweaks.Held held = Tweaks.held(hand, stack);
		float side = Tweaks.side(hand);
		if (held.rotX != 0) {
			pose.rotateDegrees(Axis.XP, held.rotX);
		}
		if (held.rotY != 0) {
			pose.rotateDegrees(Axis.YP, held.rotY * side);
		}
		if (held.rotZ != 0) {
			pose.rotateDegrees(Axis.ZP, held.rotZ * side);
		}
		if (held.size != 1f) {
			pose.scale(held.size, held.size, held.size);
		}
	}

	/** Side shield: while blocking, draw the shield as if it were just held. */
	@ModifyExpressionValue(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;getUseAnimation()Lnet/minecraft/world/item/ItemUseAnimation;"))
	private ItemUseAnimation statshud$sideShield(ItemUseAnimation animation) {
		if (animation == ItemUseAnimation.BLOCK && Tweaks.get().sideShield) {
			return ItemUseAnimation.NONE;
		}
		return animation;
	}
}
