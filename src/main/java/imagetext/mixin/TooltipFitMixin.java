package imagetext.mixin;

import org.joml.Vector2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import imagetext.Settings;

/**
 * Tooltips bigger than the screen (like a picture from Image Text) are scaled down to fit and centered.
 * The game asks the positioner for the spot once it knows the tooltip's size, right before drawing it,
 * so the positioner is wrapped: when the tooltip is too big it scales what is drawn next.
 */
@Mixin(GuiGraphicsExtractor.class)
public class TooltipFitMixin {
	//? if >=26.1 {
	@Unique private static final String imagetext$TOOLTIP = "tooltip";
	//?} elif >=1.21.6 {
	/*@Unique private static final String imagetext$TOOLTIP = "renderTooltip";
	*///?} else {
	/*@Unique private static final String imagetext$TOOLTIP = "renderTooltipInternal";
	*///?}

	@Unique private int imagetext$scaled;

	@ModifyVariable(method = imagetext$TOOLTIP, at = @At("HEAD"), argsOnly = true)
	private ClientTooltipPositioner imagetext$fit(ClientTooltipPositioner positioner) {
		if (!Settings.get().shrinkTooltips) {
			return positioner;
		}
		GuiGraphicsExtractor self = (GuiGraphicsExtractor) (Object) this;
		return (screenW, screenH, mouseX, mouseY, w, h) -> {
			// Room for the tooltip's border (3-4 px around the text).
			float scale = Math.min((screenW - 10f) / (w + 8), (screenH - 10f) / (h + 8));
			if (scale >= 1f) {
				return positioner.positionTooltip(screenW, screenH, mouseX, mouseY, w, h);
			}
			imagetext$push(self, scale);
			imagetext$scaled++;
			return new Vector2i(Math.round((screenW / scale - w) / 2), Math.round((screenH / scale - h) / 2));
		};
	}

	@Inject(method = imagetext$TOOLTIP, at = @At("RETURN"))
	private void imagetext$unscale(CallbackInfo info) {
		while (imagetext$scaled > 0) {
			imagetext$scaled--;
			//? if >=1.21.6 {
			((GuiGraphicsExtractor) (Object) this).pose().popMatrix();
			//?} else {
			/*((GuiGraphicsExtractor) (Object) this).pose().popPose();
			*///?}
		}
	}

	@Unique
	private static void imagetext$push(GuiGraphicsExtractor g, float scale) {
		//? if >=1.21.6 {
		g.pose().pushMatrix();
		g.pose().scale(scale, scale);
		//?} else {
		/*g.pose().pushPose();
		g.pose().scale(scale, scale, 1);
		*///?}
	}
}
