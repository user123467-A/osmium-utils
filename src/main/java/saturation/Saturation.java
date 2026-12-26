package saturation;

import osmiumutils.common.KeyCategory;

import platform.Platform;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/**
 * Saturation: an outline (gold, or any color you pick) on the hunger bar for the saturation you have, a flashing
 * preview of what the food in your hand would give, and both as icons in food tooltips. The look follows the
 * AppleSkin mod; if that is installed, this stays out of its way.
 */
public class Saturation {
	static final String ID = "saturation";
	private static final int MAX = 20;
	/** The strongest the flashing preview gets. */
	private static final float FLASH = 0.65f;

	/** Off when AppleSkin is installed, or when the other Osmium mod runs this feature. */
	private static boolean running;
	/** Holds the preview at this strength (0 to 1) instead of flashing, for screenshots; -1 is off. */
	public static float forceFlash = -1;

	public void onInitializeClient() {
		running = !Platform.modLoaded("appleskin");
		KeyMapping toggle = Platform.key(new KeyMapping("key.saturation.toggle", InputConstants.Type.KEYBOARD,
				InputConstants.UNKNOWN.getValue(), KeyCategory.get(), 1));
		Platform.onTick(mc -> {
			while (toggle.consumeClick()) {
				setEnabled(!enabled());
			}
		});
		Platform.onTooltip((stack, lines) -> {
			// Item search builds tooltips on other threads, where the font can't be measured (and icons are no use).
			if (active() && Settings.get().tooltip && Minecraft.getInstance().isSameThread() && !lines.isEmpty()) {
				FoodProperties food = stack.get(DataComponents.FOOD);
				if (food != null) {
					lines.addAll(FoodTooltip.rows(food.nutrition(), food.saturation()));
				}
			}
		});
	}

	public static boolean enabled() {
		return Settings.get().enabled;
	}

	public static void setEnabled(boolean on) {
		Settings.get().enabled = on;
		Settings.get().save();
	}

	private static boolean active() {
		return running && enabled();
	}

	/** Called by the mixin right after the game drew the hunger bar: {@code right} is its right edge. */
	public static void drawOnHungerBar(GuiGraphicsExtractor g, Player player, int y, int right) {
		if (!active()) {
			return;
		}
		Settings s = Settings.get();
		int hunger = player.getFoodData().getFoodLevel();
		float saturation = saturation(player);
		if (s.hungerBar) {
			for (int bar = 0; bar < MAX / 2; bar++) {
				outline(g, outlineLevel(saturation, bar), x(right, bar), y, 1);
			}
		}
		FoodProperties food = s.heldFood ? heldFood(player) : null;
		float alpha = (forceFlash >= 0 ? forceFlash : flash(System.currentTimeMillis())) * FLASH;
		if (food == null || alpha <= 0) {
			return;
		}
		int newHunger = hungerAfter(hunger, food);
		float newSaturation = saturationAfter(hunger, saturation, food);
		String kind = player.hasEffect(MobEffects.HUNGER) ? "_hunger" : "";
		for (int bar = hunger / 2; bar * 2 < newHunger; bar++) {
			String size = bar * 2 + 1 < newHunger ? "full" : "half";
			sprite(g, Identifier.withDefaultNamespace("hud/food_" + size + kind), x(right, bar), y, alpha, 0xFFFFFF);
		}
		if (s.hungerBar) {
			for (int bar = (int) (saturation / 2); bar * 2 < newSaturation; bar++) {
				outline(g, outlineLevel(newSaturation, bar), x(right, bar), y, alpha);
			}
		}
	}

	private static int x(int right, int bar) {
		return right - bar * 8 - 9;
	}

	/**
	 * Your saturation. Servers only send it along when your health or hunger changes; in singleplayer the exact
	 * value is read from the game's own server.
	 */
	public static float saturation(Player player) {
		MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
		ServerPlayer mine = server == null ? null : server.getPlayerList().getPlayer(player.getUUID());
		return (mine == null ? player : mine).getFoodData().getSaturationLevel();
	}

	/** The food you'd eat right now: main hand first, then offhand. Null if there is none or you're too full for it. */
	public static FoodProperties heldFood(Player player) {
		for (ItemStack stack : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
			FoodProperties food = stack.get(DataComponents.FOOD);
			if (food != null && player.canEat(food.canAlwaysEat())) {
				return food;
			}
		}
		return null;
	}

	public static int hungerAfter(int hunger, FoodProperties food) {
		return Math.min(MAX, hunger + food.nutrition());
	}

	/** Saturation can't go above the hunger you have after eating. */
	public static float saturationAfter(int hunger, float saturation, FoodProperties food) {
		return Math.min(hungerAfter(hunger, food), saturation + food.saturation());
	}

	/** How much of this drumstick's outline is filled, in quarters (0 to 4). Each drumstick stands for 2 saturation. */
	public static int outlineLevel(float saturation, int bar) {
		return Math.max(0, Math.min(4, (int) Math.ceil((saturation / 2 - bar) * 4)));
	}

	/** 0 to 1 and back, holding a little at both ends, every 1.6 seconds. */
	static float flash(long millis) {
		float t = millis % 1600 / 400f; // 0..4
		return Math.max(0, Math.min(1, t < 2 ? t - 0.5f : 3.5f - t));
	}

	private static void outline(GuiGraphicsExtractor g, int level, int x, int y, float alpha) {
		if (level > 0) {
			// The gold one has its own two shades; the white one is tinted.
			sprite(g, Identifier.fromNamespaceAndPath(ID, (gold() ? "outline_" : "outline_white_") + level), x, y, alpha,
					gold() ? 0xFFFFFF : Settings.get().color);
		}
	}

	static boolean gold() {
		return (Settings.get().color & 0xFFFFFF) == (Settings.GOLD & 0xFFFFFF);
	}

	private static void sprite(GuiGraphicsExtractor g, Identifier id, int x, int y, float alpha, int color) {
		int argb = Math.round(alpha * 255) << 24 | color & 0xFFFFFF;
		//? if >=26.4 {
		/*g.blitSprite(net.minecraft.client.gui.GuiPipeline.TEXTURED, id, x, y, 9, 9, argb);
		*///?} elif >=1.21.6 {
		g.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, id, x, y, 9, 9, argb);
		//?} elif >=1.21.2 {
		/*g.blitSprite(net.minecraft.client.renderer.RenderType::guiTextured, id, x, y, 9, 9, argb);
		*///?} else {
		/*com.mojang.blaze3d.systems.RenderSystem.enableBlend();
		g.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, alpha);
		g.blitSprite(id, x, y, 9, 9);
		g.setColor(1, 1, 1, 1);
		com.mojang.blaze3d.systems.RenderSystem.disableBlend();
		*///?}
	}
}
