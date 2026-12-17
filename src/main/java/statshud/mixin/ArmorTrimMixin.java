package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

//? if >=1.21.2 {
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
//?} else {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.item.ItemStack;
*///?}
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import statshud.Tweaks;

/** Your own armor is drawn with the trims picked in Tweaks; the real items are never touched. */
//? if >=1.21.2 {
@Mixin(HumanoidMobRenderer.class)
//?} else {
/*@Mixin(HumanoidArmorLayer.class)
*///?}
public class ArmorTrimMixin {
	//? if >=1.21.4 {
	@Inject(method = "extractHumanoidRenderState", at = @At("TAIL"))
	private static void statshud$trims(CallbackInfo info, @Local(argsOnly = true) LivingEntity entity,
			@Local(argsOnly = true) HumanoidRenderState state) {
		state.headEquipment = Tweaks.withTrim(entity, EquipmentSlot.HEAD, state.headEquipment);
		state.chestEquipment = Tweaks.withTrim(entity, EquipmentSlot.CHEST, state.chestEquipment);
		state.legsEquipment = Tweaks.withTrim(entity, EquipmentSlot.LEGS, state.legsEquipment);
		state.feetEquipment = Tweaks.withTrim(entity, EquipmentSlot.FEET, state.feetEquipment);
	}
	//?} else if >=1.21.2 {
	/*@Inject(method = "extractHumanoidRenderState", at = @At("TAIL"))
	private static void statshud$trims(CallbackInfo info, @Local(argsOnly = true) LivingEntity entity,
			@Local(argsOnly = true) HumanoidRenderState state) {
		state.headItem = Tweaks.withTrim(entity, EquipmentSlot.HEAD, state.headItem);
		state.chestItem = Tweaks.withTrim(entity, EquipmentSlot.CHEST, state.chestItem);
		state.legsItem = Tweaks.withTrim(entity, EquipmentSlot.LEGS, state.legsItem);
		state.feetItem = Tweaks.withTrim(entity, EquipmentSlot.FEET, state.feetItem);
	}
	*///?} else {
	/*// NeoForge has a second renderArmorPiece, which does the drawing.
	//? if neoforge {
	/^private static final String DRAW = "renderArmorPiece(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;ILnet/minecraft/client/model/HumanoidModel;FFFFFF)V";
	^///?} else {
	private static final String DRAW = "renderArmorPiece";
	//?}

	@ModifyExpressionValue(method = DRAW, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;getItemBySlot(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;"))
	private ItemStack statshud$trims(ItemStack original, @Local(argsOnly = true) LivingEntity entity,
			@Local(argsOnly = true) EquipmentSlot slot) {
		return Tweaks.withTrim(entity, slot, original);
	}
	*///?}
}
