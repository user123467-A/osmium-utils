package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ShieldItem;
import statshud.Tweaks;

/**
 * Held item size / position / turn, shield height and the side shield. First person only.
 * The values are picked from the method's arguments by type, so only the names below change per version.
 */
//? if >=26.3 {
@Mixin(net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer.class)
//?} else {
/*@Mixin(net.minecraft.client.renderer.ItemInHandRenderer.class)
*///?}
public class FirstPersonHandsMixin {
	//? if >=26.3 {
	private static final String statshud$ARM = "submitArmWithItem";
	private static final String statshud$DRAW = "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V";
	//?} elif >=26.2 {
	/*private static final String statshud$ARM = "submitArmWithItem";
	private static final String statshud$DRAW = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V";
	*///?} elif >=1.21.9 {
	/*private static final String statshud$ARM = "renderArmWithItem";
	private static final String statshud$DRAW = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V";
	*///?} elif >=1.21.5 {
	/*private static final String statshud$ARM = "renderArmWithItem";
	private static final String statshud$DRAW = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
	*///?} else {
	/*private static final String statshud$ARM = "renderArmWithItem";
	private static final String statshud$DRAW = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
	*///?}

	/** Position first, in screen space, so "up" is always up whatever the item does. */
	@Inject(method = statshud$ARM, at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER))
	private void statshud$moveItem(CallbackInfo info, @Local(argsOnly = true) InteractionHand hand,
			@Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) PoseStack pose) {
		if (stack.isEmpty() || !Tweaks.active()) {
			return;
		}
		Tweaks.Held held = Tweaks.held(hand, stack);
		float y = held.y * 0.5f;
		if (stack.getItem() instanceof ShieldItem) {
			y -= Tweaks.view().shieldLower * 0.35f;
		}
		if (held.x != 0 || y != 0 || held.z != 0) {
			pose.translate(held.x * 0.5f * Tweaks.side(hand), y, -held.z * 0.5f);
		}
	}

	/** Size and turn last, right before the item is drawn, so it grows and turns around itself. */
	@Inject(method = statshud$ARM, at = @At(value = "INVOKE", target = statshud$DRAW))
	private void statshud$scaleItem(CallbackInfo info, @Local(argsOnly = true) InteractionHand hand,
			@Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) PoseStack pose) {
		if (!Tweaks.active()) {
			return;
		}
		Tweaks.Held held = Tweaks.held(hand, stack);
		float side = Tweaks.side(hand);
		if (held.rotX != 0) {
			statshud$rotate(pose, Axis.XP, held.rotX);
		}
		if (held.rotY != 0) {
			statshud$rotate(pose, Axis.YP, held.rotY * side);
		}
		if (held.rotZ != 0) {
			statshud$rotate(pose, Axis.ZP, held.rotZ * side);
		}
		if (held.size != 1f) {
			pose.scale(held.size, held.size, held.size);
		}
	}

	private static void statshud$rotate(PoseStack pose, Axis axis, float degrees) {
		//? if >=26.3 {
		pose.rotateDegrees(axis, degrees);
		//?} else {
		/*pose.mulPose(axis.rotationDegrees(degrees));
		*///?}
	}

	/** Side shield: while blocking, draw the shield as if it were just held. */
	@ModifyExpressionValue(method = statshud$ARM, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/ItemStack;getUseAnimation()Lnet/minecraft/world/item/ItemUseAnimation;"))
	private ItemUseAnimation statshud$sideShield(ItemUseAnimation animation) {
		if (animation == ItemUseAnimation.BLOCK && Tweaks.view().sideShield) {
			return ItemUseAnimation.NONE;
		}
		return animation;
	}
}
