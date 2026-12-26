package statshud.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;

import statshud.Hearts;
import statshud.Tweaks;

/** Hardcore hearts anywhere, and hearts in a picked color. */
@Mixin(Hud.class)
public class HudHeartMixin {
	//? if >=26.1 {
	@Unique private static final String statshud$HEART = "extractHeart";
	//?} else {
	/*@Unique private static final String statshud$HEART = "renderHeart";
	*///?}

	@ModifyVariable(method = statshud$HEART, at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private boolean statshud$hardcore(boolean hardcore) {
		return hardcore || Tweaks.view().hardcoreHearts;
	}

	// The heart type is a private enum of the game, so it's taken as a plain object.
	@Inject(method = statshud$HEART, at = @At("HEAD"), cancellable = true)
	private void statshud$color(GuiGraphicsExtractor g, @Coerce Object type, int x, int y, boolean hardcore, boolean blinking, boolean half,
			CallbackInfo info) {
		if (Hearts.draw(g, ((Enum<?>) type).name(), x, y, hardcore || Tweaks.view().hardcoreHearts, blinking, half)) {
			info.cancel();
		}
	}
}
