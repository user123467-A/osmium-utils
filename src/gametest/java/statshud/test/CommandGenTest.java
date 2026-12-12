package statshud.test;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import statshud.CommandGen;
import statshud.CommandGenScreen;

/**
 * Fills in each tab of the command generator, runs the command it writes on the
 * server, and checks the server really did what was asked.
 */
public class CommandGenTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		TestKeys.bind(context);
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(s -> s.setAllowCommands(true)).create()) {
			context.waitTicks(40);
			world.getServer().runCommand("gamemode survival @p");
			world.getServer().runCommand("time set midnight"); // so the zombie doesn't burn and lose health

			// ---- Give: named, lore, 2 enchantments, an attribute modifier, unbreakable ----
			context.runOnClient(mc -> {
				CommandGen.tab = CommandGen.Tab.GIVE;
				CommandGen.item = "minecraft:diamond_sword";
				CommandGen.count = "1";
				CommandGen.itemName = "Test \"Blade\"";
				// Name: orange hex colour, bold, underlined, enchanting-table font.
				CommandGen.ITEM_NAME_STYLE.copyFrom(new statshud.TextStyle("#FF8800"));
				CommandGen.ITEM_NAME_STYLE.bold = true;
				CommandGen.ITEM_NAME_STYLE.underlined = true;
				CommandGen.ITEM_NAME_STYLE.font = 2;
				// Lore: fades from red to blue.
				CommandGen.LORE_STYLE.copyFrom(new statshud.TextStyle("red"));
				CommandGen.LORE_STYLE.gradient = true;
				CommandGen.LORE_STYLE.color2 = "blue";
				CommandGen.lore = "Made by the generator | second line";
				CommandGen.unbreakable = true;
				CommandGen.ENCHANTS.clear();
				CommandGen.newEnchant = "minecraft:sharpness";
				CommandGen.newEnchantLevel = "5";
				CommandGen.addEnchant();
				CommandGen.newEnchant = "minecraft:unbreaking";
				CommandGen.newEnchantLevel = "3";
				CommandGen.addEnchant();
				CommandGen.MODIFIERS.clear();
				CommandGen.newModAttribute = "minecraft:attack_damage";
				CommandGen.newModAmount = "10";
				CommandGen.newModOperation = 0;
				CommandGen.newModSlot = 0;
				CommandGen.addModifier();
				CommandGen.newModAttribute = "minecraft:luck";
				CommandGen.newModAmount = "0.5";
				CommandGen.newModOperation = 1;
				CommandGen.newModSlot = 0;
				CommandGen.addModifier();
			});
			String give = run(context, world);
			ItemStack sword = world.getServer().computeOnServer(server -> player(server).getInventory().getItem(0).copy());
			check("give: item is a diamond sword", BuiltInRegistries.ITEM.getKey(sword.getItem()).toString()
					.equals("minecraft:diamond_sword"), give);
			check("give: custom name with quotes", "Test \"Blade\"".equals(
					sword.get(DataComponents.CUSTOM_NAME) == null ? null : sword.get(DataComponents.CUSTOM_NAME).getString()), give);
			var nameStyle = sword.get(DataComponents.CUSTOM_NAME).getStyle();
			check("give: name is orange, bold, underlined, not italic, enchanting font",
					nameStyle.getColor() != null && nameStyle.getColor().getValue() == 0xFF8800 && nameStyle.isBold()
							&& nameStyle.isUnderlined() && !nameStyle.isItalic()
							&& nameStyle.getFont().toString().contains("minecraft:alt"),
					nameStyle.toString());
			var loreLine = sword.get(DataComponents.LORE).lines().get(0);
			var pieces = loreLine.getSiblings();
			check("give: lore fades red -> blue, one colour per letter",
					pieces.size() == "Made by the generator".length()
							&& pieces.get(0).getStyle().getColor().getValue() == 0xFF5555
							&& pieces.get(pieces.size() - 1).getStyle().getColor().getValue() == 0x5555FF
							&& loreLine.getString().equals("Made by the generator"),
					loreLine.toString());
			check("give: two lore lines", sword.get(DataComponents.LORE) != null && sword.get(DataComponents.LORE).lines().size() == 2, give);
			check("give: sharpness 5 and unbreaking 3", enchantLevels(sword).equals("sharpness=5,unbreaking=3"), give);
			var mods = sword.get(DataComponents.ATTRIBUTE_MODIFIERS);
			check("give: two attribute modifiers incl. +10 attack damage", mods != null && mods.modifiers().size() == 2
					&& mods.modifiers().stream().anyMatch(e -> e.attribute().is(Attributes.ATTACK_DAMAGE)
							&& e.modifier().amount() == 10.0), give);
			check("give: unbreakable", sword.has(DataComponents.UNBREAKABLE), give);

			// ---- Summon: named zombie, 40 health, no AI, glowing, holding an iron axe ----
			context.runOnClient(mc -> {
				CommandGen.tab = CommandGen.Tab.SUMMON;
				CommandGen.mob = "minecraft:zombie";
				CommandGen.position = "~ ~ ~5";
				CommandGen.mobName = "Gen Zombie";
				CommandGen.MOB_NAME_STYLE.copyFrom(new statshud.TextStyle("gold"));
				CommandGen.showName = true;
				CommandGen.health = "40";
				CommandGen.mainhand = "minecraft:iron_axe";
				CommandGen.noAi = true;
				CommandGen.glowing = true;
				CommandGen.persistent = true;
			});
			String summon = run(context, world);
			String zombie = world.getServer().computeOnServer(server -> {
				for (Entity entity : player(server).level().getAllEntities()) {
					if (entity instanceof Mob mob && entity.getCustomName() != null
							&& entity.getCustomName().getString().equals("Gen Zombie")) {
						return (entity.getCustomName().getStyle().getColor().getValue() == 0xFFAA00 ? "" : "NOT GOLD ") + "max=" + mob.getMaxHealth() + " hp=" + mob.getHealth() + " noai=" + mob.isNoAi() + " glow="
								+ mob.hasGlowingTag() + " hand=" + BuiltInRegistries.ITEM.getKey(mob.getMainHandItem().getItem());
					}
				}
				return "not found";
			});
			check("summon: zombie with 40 health, no AI, glowing, iron axe",
					zombie.equals("max=40.0 hp=40.0 noai=true glow=true hand=minecraft:iron_axe"), summon + " -> " + zombie);

			// ---- Effect: Speed III for 60s, then remove it ----
			context.runOnClient(mc -> {
				CommandGen.tab = CommandGen.Tab.EFFECT;
				CommandGen.effect = "minecraft:speed";
				CommandGen.clearEffect = false;
				CommandGen.seconds = "60";
				CommandGen.infinite = false;
				CommandGen.effectLevel = "3";
				CommandGen.hideParticles = true;
			});
			String effect = run(context, world);
			int amplifier = world.getServer().computeOnServer(server -> {
				var e = player(server).getEffect(MobEffects.SPEED);
				return e == null ? -1 : e.getAmplifier();
			});
			check("effect: Speed III", amplifier == 2, effect + " -> amplifier " + amplifier);
			context.runOnClient(mc -> CommandGen.clearEffect = true);
			String clear = run(context, world);
			check("effect: removed again", world.getServer().computeOnServer(server -> !player(server).hasEffect(MobEffects.SPEED)),
					clear);

			// ---- Attribute: luck base 7.5 ----
			context.runOnClient(mc -> {
				CommandGen.tab = CommandGen.Tab.ATTRIBUTE;
				CommandGen.attribute = "minecraft:luck";
				CommandGen.attributeMode = 0;
				CommandGen.attributeValue = "7.5";
			});
			String attr = run(context, world);
			double luck = world.getServer().computeOnServer(server -> player(server).getAttributeBaseValue(Attributes.LUCK));
			check("attribute: luck base set to 7.5", luck == 7.5, attr + " -> " + luck);

			// ---- The real screen: open with Y, pick an item by searching, press Run ----
			context.runOnClient(mc -> {
				CommandGen.tab = CommandGen.Tab.GIVE;
				CommandGen.ENCHANTS.clear();
				CommandGen.MODIFIERS.clear();
				CommandGen.itemName = "Picked";
				CommandGen.lore = "";
				CommandGen.unbreakable = false;
			});
			context.getInput().pressKey(InputConstants.KEY_Y);
			context.waitForScreen(CommandGenScreen.class);
			context.waitTicks(5);
			int scale = context.computeOnClient(mc -> mc.getWindow().getGuiScale());
			context.takeScreenshot("cmdgen-give");
			// Open the "Name style" editor (left column, fifth row), screenshot, close with Esc.
			context.getInput().setCursorPos((10 + 74 + 40) * scale, (32 + 4 * 17 + 7) * scale);
			context.waitTicks(2);
			context.getInput().pressMouse(0);
			context.waitTicks(5);
			context.takeScreenshot("cmdgen-style-editor");
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
			// The "Item" pick button: left column, second row.
			context.getInput().setCursorPos((10 + 74 + 40) * scale, (32 + 17 + 7) * scale);
			context.waitTicks(2);
			context.getInput().pressMouse(0);
			context.waitTicks(5);
			context.getInput().typeChars("golden apple");
			context.waitTicks(5);
			context.takeScreenshot("cmdgen-picker");
			context.getInput().pressKey(InputConstants.KEY_RETURN);
			context.waitTicks(5);
			check("picker: searching 'golden apple' + Enter picks it", context.computeOnClient(mc -> CommandGen.item)
					.equals("minecraft:golden_apple"), context.computeOnClient(mc -> CommandGen.item));
			int height = context.computeOnClient(mc -> mc.gui.screen().height);
			context.getInput().setCursorPos(110 * scale, (height - 14) * scale); // "Run"
			context.waitTicks(2);
			context.getInput().pressMouse(0);
			context.waitTicks(20);
			context.takeScreenshot("cmdgen-after-run");
			boolean gotApple = world.getServer().computeOnServer(server -> {
				for (ItemStack stack : player(server).getInventory()) {
					if (stack.getItem() == net.minecraft.world.item.Items.GOLDEN_APPLE && stack.get(DataComponents.CUSTOM_NAME) != null
							&& stack.get(DataComponents.CUSTOM_NAME).getString().equals("Picked")) {
						return true;
					}
				}
				return false;
			});
			check("Run button gives the picked item", gotApple, context.computeOnClient(mc -> CommandGen.build()));

			for (CommandGen.Tab tab : CommandGen.Tab.values()) {
				context.runOnClient(mc -> {
					CommandGen.tab = tab;
					mc.gui.setScreen(new CommandGenScreen());
				});
				context.waitTicks(3);
				context.takeScreenshot("cmdgen-" + tab.name().toLowerCase());
			}
			context.getInput().pressKey(InputConstants.KEY_ESCAPE);
			context.waitTicks(5);
		}
	}

	/** Runs the generator's current command on the server as the player. */
	private static String run(ClientGameTestContext context, TestSingleplayerContext world) {
		String command = context.computeOnClient(mc -> CommandGen.build());
		System.out.println("[CommandGenTest] /" + command);
		world.getServer().runCommand("execute as @p at @s run " + command);
		context.waitTicks(10);
		return command;
	}

	private static ServerPlayer player(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().get(0);
	}

	private static String enchantLevels(ItemStack stack) {
		return stack.getEnchantments().entrySet().stream()
				.map(e -> e.getKey().unwrapKey().orElseThrow().identifier().getPath() + "=" + e.getIntValue()).sorted()
				.reduce((a, b) -> a + "," + b).orElse("");
	}

	private static void check(String what, boolean ok, String detail) {
		if (!ok) {
			throw new AssertionError("FAILED: " + what + " | " + detail);
		}
		System.out.println("[CommandGenTest] PASS: " + what);
	}
}
