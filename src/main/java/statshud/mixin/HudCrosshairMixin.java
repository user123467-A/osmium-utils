package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
//? if >=26.4 {
/*import net.minecraft.client.gui.GuiPipeline;
*///?} elif >=26.3 {
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
//?} elif >=1.21.6 {
/*import com.mojang.blaze3d.pipeline.RenderPipeline;
*///?}

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import statshud.Tweaks;

/** Swaps the crosshair sprite for a Tweaks shape; the attack indicator under it is left alone. */
@Mixin(Hud.class)
public class HudCrosshairMixin {
	//? if >=26.4 {
	/*@WrapWithCondition(method = "extractCrosshair", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/client/gui/GuiPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
	private boolean statshud$crosshair(GuiGraphicsExtractor graphics, GuiPipeline pipeline, Identifier sprite, int x,
	*///?} elif >=26.3 {
	@WrapWithCondition(method = "extractCrosshair", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
	private boolean statshud$crosshair(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x,
	//?} elif >=1.21.6 {
	/*@WrapWithCondition(method = "extractCrosshair", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"))
	private boolean statshud$crosshair(GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier sprite, int x,
	*///?} elif >=1.21.2 {
	/*@WrapWithCondition(method = "extractCrosshair", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Ljava/util/function/Function;Lnet/minecraft/resources/Identifier;IIII)V"))
	private boolean statshud$crosshair(GuiGraphicsExtractor graphics, java.util.function.Function<?, ?> renderType, Identifier sprite, int x,
	*///?} else {
	/*@WrapWithCondition(method = "extractCrosshair", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lnet/minecraft/resources/Identifier;IIII)V"))
	private boolean statshud$crosshair(GuiGraphicsExtractor graphics, Identifier sprite, int x,
	*///?}
			int y, int w, int h) {
		Tweaks.Crosshair shape = Tweaks.crosshair();
		if (shape == Tweaks.Crosshair.VANILLA || !Tweaks.active()) {
			return true;
		}
		if (shape != Tweaks.Crosshair.HIDDEN) {
			boolean[] pixels = Tweaks.pixels(shape);
			int n = Tweaks.GRID;
			int left = (graphics.guiWidth() - n) / 2;
			int top = (graphics.guiHeight() - n) / 2;
			int color = 0xFF000000 | Tweaks.get().crosshairColor;
			for (int i = 0; i < pixels.length; i++) {
				if (pixels[i]) {
					int px = left + i % n;
					int py = top + i / n;
					graphics.fill(px, py, px + 1, py + 1, color);
				}
			}
		}
		return false;
	}
}
