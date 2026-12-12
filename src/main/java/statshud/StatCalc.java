package statshud;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ConditionalEffect;
import net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect;

/** Client-side stat maths. */
public final class StatCalc {
	private static final RandomSource RANDOM = RandomSource.create();

	private StatCalc() {
	}

	/**
	 * Value of an attribute as the server would compute it.
	 *
	 * Attributes the server syncs are read directly. The rest (attack damage is the
	 * important one) are rebuilt from the base value, worn/held item modifiers and
	 * active potion effects, all of which the client does know.
	 */
	public static double attribute(Player player, Holder<Attribute> attribute) {
		if (attribute.value().isClientSyncable()) {
			return player.getAttributeValue(attribute);
		}

		List<AttributeModifier> modifiers = new ArrayList<>();

		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isEmpty()) {
				continue;
			}
			stack.forEachModifier(slot, (attr, modifier) -> {
				if (attr.equals(attribute)) {
					modifiers.add(modifier);
				}
			});
		}

		for (MobEffectInstance effect : player.getActiveEffects()) {
			effect.getEffect().value().createModifiers(effect.getAmplifier(), (attr, modifier) -> {
				if (attr.equals(attribute)) {
					modifiers.add(modifier);
				}
			});
		}

		double base = player.getAttributeBaseValue(attribute);
		double value = base;
		for (AttributeModifier m : modifiers) {
			if (m.operation() == AttributeModifier.Operation.ADD_VALUE) {
				value += m.amount();
			}
		}
		double total = value;
		for (AttributeModifier m : modifiers) {
			if (m.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) {
				total += value * m.amount();
			}
		}
		for (AttributeModifier m : modifiers) {
			if (m.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) {
				total *= 1.0 + m.amount();
			}
		}
		return attribute.value().sanitizeValue(total);
	}

	/**
	 * Runs an enchantment value effect (damage, fishing time reduction, fishing luck)
	 * over every enchantment on the stack. Effects with a condition attached (e.g.
	 * Smite only against undead) are skipped, because conditions can only be
	 * evaluated on the server.
	 */
	public static float enchantValue(ItemStack stack,
			DataComponentType<List<ConditionalEffect<EnchantmentValueEffect>>> type, float start) {
		float value = start;
		if (stack.isEmpty()) {
			return value;
		}
		for (var entry : stack.getEnchantments().entrySet()) {
			int level = entry.getIntValue();
			for (ConditionalEffect<EnchantmentValueEffect> effect : entry.getKey().value().getEffects(type)) {
				if (effect.requirements().isEmpty()) {
					value = effect.effect().process(level, RANDOM, value);
				}
			}
		}
		return value;
	}
}
