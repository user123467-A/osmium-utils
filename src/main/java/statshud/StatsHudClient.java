package statshud;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import statshud.mixin.AbstractContainerScreenAccessor;
import statshud.mixin.ScreenInvoker;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public class StatsHudClient implements ClientModInitializer {
	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int GOLD = 0xFFFFAA00;
	private static final int GREEN = 0xFF55FF55;
	private static final int RED = 0xFFFF5555;
	private static final int BACKGROUND = 0x90000000;

	private record Line(String text, int color) {
	}

	private static final RandomSource RANDOM = RandomSource.create();

	static final FishingTracker fishing = new FishingTracker();

	// Starts hidden every time the game starts; the toggle key turns it on.
	static boolean visible = false;

	/** Whether the stats boxes are showing. */
	public static boolean visible() {
		return visible;
	}
	private static boolean openCommandGen;
	private static boolean openTweaks;
	private static Ui.Tab openTab = Ui.Tab.TWEAKS;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyCategory.get();
		KeyMapping toggleKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.statshud.toggle", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));
		KeyMapping commandGenKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.statshud.command_generator", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));
		KeyMapping tweaksKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.statshud.tweaks", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));
		KeyMapping resetKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.statshud.reset_fishing", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), category, 1));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (toggleKey.consumeClick()) {
				visible = !visible;
			}
			while (commandGenKey.consumeClick()) {
				if (mc.player != null && mc.gui.screen() == null) {
					mc.gui.setScreen(new CommandGenScreen());
				}
			}
			while (tweaksKey.consumeClick()) {
				if (mc.player != null && mc.gui.screen() == null) {
					mc.gui.setScreen(Ui.open(Ui.lastTab));
				}
			}
			if (openTweaks && mc.gui.screen() == null && mc.player != null) {
				openTweaks = false;
				mc.gui.setScreen(Ui.open(openTab));
			}
			if (openCommandGen && mc.gui.screen() == null && mc.player != null) {
				openCommandGen = false;
				mc.gui.setScreen(new CommandGenScreen());
			}
			while (resetKey.consumeClick()) {
				fishing.reset();
			}
			fishing.tick(mc);
		});

		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof InventoryScreen) {
				addLockButtons(screen);
			}
		});

		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> {
			// The chat box is still closing when the command runs, so open on the next tick.
			dispatcher.register(ClientCommands.literal("cmdgen").executes(c -> {
				openCommandGen = true;
				return 1;
			}));
			dispatcher.register(ClientCommands.literal("tweaks").executes(c -> {
				openTab = Ui.Tab.TWEAKS;
				openTweaks = true;
				return 1;
			}));
			dispatcher.register(ClientCommands.literal("packmixer").executes(c -> {
				openTab = Ui.Tab.PVP;
				openTweaks = true;
				return 1;
			}));
		});

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("statshud", "hud"), this::draw);
	}

	/** The Lock / Unlock buttons of the open inventory screen, if any. */
	public static final List<Button> LOCK_BUTTONS = new ArrayList<>();

	/** Lock / Unlock buttons above the inventory window. */
	private static void addLockButtons(Screen screen) {
		Locks.resetMode();
		Button lock = Button.builder(Component.literal("Lock"), b -> Locks.setMode(Locks.Mode.LOCK))
				.bounds(0, 0, 44, 16)
				.tooltip(Tooltip.create(Component.literal("Then click items to lock them. Click Lock again to finish.")))
				.build();
		Button unlock = Button.builder(Component.literal("Unlock"), b -> Locks.setMode(Locks.Mode.UNLOCK))
				.bounds(0, 0, 44, 16)
				.tooltip(Tooltip.create(Component.literal("Then click locked items to unlock them.")))
				.build();
		ScreenInvoker widgets = (ScreenInvoker) screen;
		widgets.statshud$addRenderableWidget(lock);
		widgets.statshud$addRenderableWidget(unlock);
		LOCK_BUTTONS.clear();
		LOCK_BUTTONS.add(lock);
		LOCK_BUTTONS.add(unlock);

		// The window moves when the recipe book opens, so place the buttons every frame.
		ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> {
			var window = (AbstractContainerScreenAccessor) s;
			int right = window.statshud$getLeftPos() + window.statshud$getImageWidth();
			int y = window.statshud$getTopPos() - 18;
			unlock.setX(right - 44);
			unlock.setY(y);
			lock.setX(right - 90);
			lock.setY(y);
			lock.setMessage(Component.literal(Locks.mode() == Locks.Mode.LOCK ? "\u00a7c\u00a7lLock" : "Lock"));
			unlock.setMessage(Component.literal(Locks.mode() == Locks.Mode.UNLOCK ? "\u00a7a\u00a7lUnlock" : "Unlock"));
			if (Locks.mode() != Locks.Mode.NONE) {
				String hint = Locks.mode() == Locks.Mode.LOCK ? "Click items to lock them" : "Click items to unlock them";
				graphics.text(Screens.getFont(s), hint, window.statshud$getLeftPos(), y + 4,
						Locks.mode() == Locks.Mode.LOCK ? 0xFFFF5555 : 0xFF55FF55, true);
			}
		});
		ScreenEvents.remove(screen).register(s -> {
			Locks.resetMode();
			LOCK_BUTTONS.clear();
		});
	}

	private void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (player == null || mc.level == null || mc.gui.hud.isHidden() || mc.debugEntries.isOverlayVisible()) {
			return;
		}
		if (visible) {
			drawBoxes(graphics, mc, player);
		}
		Locks.drawHotbar(graphics, mc);
	}

	private void drawBoxes(GuiGraphicsExtractor graphics, Minecraft mc, Player player) {

		List<List<Line>> sections = new ArrayList<>();
		List<Line> stats = new ArrayList<>();
		addAttributeLines(stats, player);
		sections.add(stats);
		List<Line> defense = new ArrayList<>();
		addDefenseLines(defense, player);
		sections.add(defense);
		List<Line> mining = new ArrayList<>();
		addMiningLines(mining, mc, player);
		sections.add(mining);
		List<Line> fishingLines = new ArrayList<>();
		addFishingLines(fishingLines, player);
		sections.add(fishingLines);

		// Stack sections in a column; start a new column when the screen is full.
		int lineHeight = mc.font.lineHeight + 1;
		int maxLines = Math.max(1, (graphics.guiHeight() - 8) / lineHeight);
		int x = 4;
		List<Line> column = new ArrayList<>();
		for (List<Line> section : sections) {
			if (!column.isEmpty() && column.size() + section.size() > maxLines) {
				x += drawColumn(graphics, mc, column, x) + 6;
				column = new ArrayList<>();
			}
			column.addAll(section);
		}
		drawColumn(graphics, mc, column, x);
	}

	/** Draws a block of lines vertically centred at {@code x}; returns its width. */
	private static int drawColumn(GuiGraphicsExtractor graphics, Minecraft mc, List<Line> lines, int x) {
		if (lines.isEmpty()) {
			return 0;
		}
		int width = 0;
		for (Line line : lines) {
			width = Math.max(width, mc.font.width(line.text()));
		}
		// Vertically centred: keeps clear of always-on debug lines and other HUD
		// mods in the top-left corner.
		int lineHeight = mc.font.lineHeight + 1;
		int y = Math.max(4, (graphics.guiHeight() - lines.size() * lineHeight) / 2);
		graphics.fill(x - 2, y - 2, x + width + 2, y + lines.size() * lineHeight + 1, BACKGROUND);
		for (Line line : lines) {
			graphics.text(mc.font, line.text(), x, y, line.color(), true);
			y += lineHeight;
		}
		return width;
	}

	private static void addAttributeLines(List<Line> lines, Player player) {
		ItemStack held = player.getItemBySlot(EquipmentSlot.MAINHAND);

		lines.add(new Line("Stats", GOLD));
		lines.add(stat("Armor", player, Attributes.ARMOR));
		lines.add(stat("Armor toughness", player, Attributes.ARMOR_TOUGHNESS));
		lines.add(stat("Max health", player, Attributes.MAX_HEALTH));
		lines.add(stat("Knockback resist", player, Attributes.KNOCKBACK_RESISTANCE));

		double damage = StatCalc.attribute(player, Attributes.ATTACK_DAMAGE);
		float enchantBonus = StatCalc.enchantValue(held, EnchantmentEffectComponents.DAMAGE, 0f);
		String damageText = "Attack damage: " + num(damage + enchantBonus);
		if (enchantBonus != 0f) {
			damageText += " (" + num(damage) + " + " + num(enchantBonus) + " ench)";
		}
		lines.add(new Line(damageText, WHITE));

		double attackSpeed = StatCalc.attribute(player, Attributes.ATTACK_SPEED);
		lines.add(new Line("Attack speed: " + num(attackSpeed) + "/s", WHITE));
		lines.add(stat("Luck", player, Attributes.LUCK));
		lines.add(stat("Move speed", player, Attributes.MOVEMENT_SPEED));
	}

	/** Damage reduction, step by step, plus what a 10-damage hit of each kind does. */
	private static void addDefenseLines(List<Line> lines, Player player) {
		var melee = Defense.type(player, DamageTypes.MOB_ATTACK);
		if (melee.isEmpty()) {
			return;
		}
		lines.add(new Line("Defense (vs 10 damage melee hit)", GOLD));
		Defense.Result hit = Defense.against(player, melee.get(), 10);
		lines.add(new Line("Armor + toughness: -" + pct(hit.armor()), WHITE));
		if (hit.resistance() > 0) {
			lines.add(new Line("Resistance effect: -" + pct(hit.resistance()), WHITE));
		}
		lines.add(new Line("Protection ench: -" + pct(hit.protection()) + " (" + num(hit.protectionPoints()) + " pts)",
				WHITE));
		lines.add(new Line("Total: -" + pct(hit.total(10)) + ", you take " + short1(hit.taken()), GREEN));

		Defense.Result big = Defense.against(player, melee.get(), 20);
		lines.add(new Line("vs 20 dmg: -" + pct(big.total(20)) + ", you take " + short1(big.taken()), GRAY));

		lines.add(new Line("10 dmg from other sources, you take:", GRAY));
		lines.add(new Line(taken(player, "Arrow", DamageTypes.ARROW) + "  " + taken(player, "Blast", DamageTypes.EXPLOSION),
				WHITE));
		lines.add(new Line(taken(player, "Fire", DamageTypes.IN_FIRE) + "  " + taken(player, "Fall", DamageTypes.FALL)
				+ "  " + taken(player, "Magic", DamageTypes.MAGIC), WHITE));
	}

	private static String taken(Player player, String label, ResourceKey<DamageType> key) {
		return Defense.type(player, key)
				.map(type -> label + " " + short1(Defense.against(player, type, 10).taken()))
				.orElse(label + " ?");
	}

	private static String pct(double fraction) {
		return short1(fraction * 100.0) + "%";
	}

	private static void addMiningLines(List<Line> lines, Minecraft mc, Player player) {
		lines.add(new Line("Mining", GOLD));
		lines.add(stat("Mining efficiency", player, Attributes.MINING_EFFICIENCY));
		lines.add(new Line("Break speed: x" + num(StatCalc.attribute(player, Attributes.BLOCK_BREAK_SPEED)), WHITE));

		if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = hit.getBlockPos();
			BlockState state = mc.level.getBlockState(pos);
			if (!state.isAir()) {
				String name = state.getBlock().getName().getString();
				float toolSpeed = player.getDestroySpeed(state);
				float progress = state.getDestroyProgress(player, mc.level, pos);
				String time;
				if (progress <= 0f) {
					time = "unbreakable";
				} else if (progress >= 1f) {
					time = "instant";
				} else {
					time = num(Math.ceil(1f / progress) / 20.0) + "s";
				}
				lines.add(new Line(name + ": " + time + " (speed " + num(toolSpeed) + ")", WHITE));
				if (progress > 0f && !player.hasCorrectToolForDrops(state)) {
					lines.add(new Line("Wrong tool: no drops", RED));
				}
			}
		}
	}

	private void addFishingLines(List<Line> lines, Player player) {
		ItemStack rod = FishingTracker.rod(player);
		if (rod.isEmpty() && fishing.count() == 0) {
			return;
		}

		lines.add(new Line("Fishing", GOLD));
		if (!rod.isEmpty()) {
			addCatchSpeedBreakdown(lines, player, rod);
		}

		if (!FishingTracker.supported()) {
			lines.add(new Line("Bite timing unavailable", RED));
			return;
		}

		double current = fishing.currentSeconds();
		if (current >= 0) {
			lines.add(new Line("This cast: " + short1(current) + "s", GRAY));
		}
		if (fishing.count() > 0) {
			double average = fishing.averageSeconds();
			double expectedAverage = fishing.averageExpectedSeconds();
			double difference = expectedAverage > 0 ? (average - expectedAverage) / expectedAverage * 100.0 : 0;
			lines.add(new Line("Last bite: " + short1(fishing.lastSeconds()) + "s", WHITE));
			lines.add(new Line("Average of " + fishing.count() + ": " + short1(average) + "s", WHITE));
			lines.add(new Line(
					"Vanilla predicts " + short1(expectedAverage) + "s (" + (difference >= 0 ? "+" : "") + short1(difference) + "%)",
					GRAY));
			lines.add(new Line(short1(3600.0 / Math.max(average, 0.05)) + " bites/hour", GRAY));
		} else {
			lines.add(new Line("No bites timed yet", GRAY));
		}
	}

	/** Shows each thing that changes how fast fish bite, and the resulting average. */
	private void addCatchSpeedBreakdown(List<Line> lines, Player player, ItemStack rod) {
		float reduction = FishingTracker.timeReduction(rod);
		float luck = FishingTracker.luckBonus(rod) + (float) StatCalc.attribute(player, Attributes.LUCK);
		lines.add(new Line("Fishing luck: " + num(luck) + " (loot only, not speed)", GRAY));

		lines.add(new Line("Base wait: 5-30s (avg 17.5s)", WHITE));

		// One line per enchantment that shortens the wait (vanilla: Lure, 5s per level).
		boolean anyReduction = false;
		for (var entry : rod.getEnchantments().entrySet()) {
			float own = 0f;
			for (var effect : entry.getKey().value().getEffects(EnchantmentEffectComponents.FISHING_TIME_REDUCTION)) {
				if (effect.requirements().isEmpty()) {
					own = effect.effect().process(entry.getIntValue(), RANDOM, own);
				}
			}
			if (own != 0f) {
				String name = Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString();
				lines.add(new Line(name + ": -" + short1(own) + "s", GREEN));
				anyReduction = true;
			}
		}
		if (!anyReduction) {
			lines.add(new Line("No Lure on rod: -0s", GRAY));
		}

		double lured = FishingTracker.luredTicks(reduction);
		if (Double.isInfinite(lured)) {
			lines.add(new Line("Wait reduction 30s+: fish never bite", RED));
			return;
		}
		lines.add(new Line("Wait after rod: avg " + short1(lured / 20.0) + "s", WHITE));
		lines.add(new Line("Fish swim-in: +1-4s (avg 2.5s)", WHITE));

		boolean active = fishing.bobberActive();
		boolean rain = active && fishing.bobberRain();
		boolean sky = !active || fishing.bobberSky();
		if (!active) {
			lines.add(new Line("Rain / sky: cast into water to check", GRAY));
		} else {
			lines.add(rain
					? new Line("Rain on bobber: yes, timer +25% faster", GREEN)
					: new Line("Rain on bobber: no", GRAY));
			lines.add(sky
					? new Line("Sky above bobber: clear", GREEN)
					: new Line("Sky above bobber: blocked, timer -50%", RED));
		}

		double rate = FishingTracker.rate(rain, sky);
		double expected = FishingTracker.expectedTicks(reduction, rate) / 20.0;
		lines.add(new Line("= (" + short1(lured / 20.0) + " + 2.5) / x" + num(rate) + " speed", GRAY));
		lines.add(new Line("Expected avg catch: " + short1(expected) + "s", GOLD));
	}

	private static Line stat(String label, Player player, Holder<Attribute> attribute) {
		return new Line(label + ": " + num(StatCalc.attribute(player, attribute)), WHITE);
	}

	/** Up to 3 decimals, trailing zeros trimmed. */
	private static String num(double value) {
		String text = String.format(Locale.ROOT, "%.3f", value);
		text = text.replaceAll("0+$", "").replaceAll("\\.$", "");
		return text.equals("-0") ? "0" : text;
	}

	/** One decimal, for timings where more digits are just noise. */
	private static String short1(double value) {
		return String.format(Locale.ROOT, "%.1f", value);
	}
}
