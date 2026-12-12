package statshud;

import java.util.Optional;

import net.minecraft.advancements.predicates.DamageSourcePredicate;
import net.minecraft.advancements.predicates.TagPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ConditionalEffect;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect;
import net.minecraft.world.level.storage.loot.predicates.DamageSourceCondition;
import net.minecraft.world.level.storage.loot.predicates.InvertedLootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

/**
 * Reproduces the game's damage reduction: armor (with toughness), then the
 * Resistance effect, then protection enchantments.
 */
public final class Defense {
	private static final RandomSource RANDOM = RandomSource.create();

	private Defense() {
	}

	/** The three reduction steps for one hit, each as a fraction 0-1 of what reaches it. */
	public record Result(double armor, double resistance, double protection, double protectionPoints, double taken) {
		public double total(double damage) {
			return damage <= 0 ? 0 : 1.0 - taken / damage;
		}
	}

	public static Optional<Holder<DamageType>> type(Player player, ResourceKey<DamageType> key) {
		return player.level().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).get(key).map(h -> h);
	}

	public static Result against(Player player, Holder<DamageType> type, double damage) {
		double remaining = damage;

		// 1. Armor. Toughness makes armor hold up better against big hits.
		double armorCut = 0;
		if (!type.is(DamageTypeTags.BYPASSES_ARMOR)) {
			double armor = StatCalc.attribute(player, Attributes.ARMOR);
			double toughness = StatCalc.attribute(player, Attributes.ARMOR_TOUGHNESS);
			double effective = Math.clamp(armor - damage / (2.0 + toughness / 4.0), armor * 0.2, 20.0);
			armorCut = effective / 25.0;
			remaining *= 1.0 - armorCut;
		}

		if (type.is(DamageTypeTags.BYPASSES_EFFECTS)) {
			return new Result(armorCut, 0, 0, 0, remaining);
		}

		// 2. Resistance effect: 20% per level.
		double resistanceCut = 0;
		MobEffectInstance resistance = player.getEffect(MobEffects.RESISTANCE);
		if (resistance != null && !type.is(DamageTypeTags.BYPASSES_RESISTANCE)) {
			resistanceCut = Math.clamp((resistance.getAmplifier() + 1) * 5 / 25.0, 0.0, 1.0);
			remaining *= 1.0 - resistanceCut;
		}

		// 3. Protection enchantments: 4% per point, capped at 20 points (80%).
		double points = 0;
		double protectionCut = 0;
		if (!type.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
			points = protectionPoints(player, type);
			protectionCut = Math.clamp(points, 0.0, 20.0) / 25.0;
			remaining *= 1.0 - protectionCut;
		}

		return new Result(armorCut, resistanceCut, protectionCut, points, remaining);
	}

	/** Total protection points from worn enchantments that apply to this damage type. */
	public static double protectionPoints(Player player, Holder<DamageType> type) {
		float points = 0f;
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isEmpty()) {
				continue;
			}
			for (var entry : stack.getEnchantments().entrySet()) {
				if (!entry.getKey().value().matchingSlot(slot)) {
					continue;
				}
				for (ConditionalEffect<EnchantmentValueEffect> effect : entry.getKey().value()
						.getEffects(EnchantmentEffectComponents.DAMAGE_PROTECTION)) {
					if (applies(effect.requirements(), type)) {
						points = effect.effect().process(entry.getIntValue(), RANDOM, points);
					}
				}
			}
		}
		return points;
	}

	private static boolean applies(Optional<Holder<LootItemCondition>> requirements, Holder<DamageType> type) {
		return requirements.isEmpty() || Boolean.TRUE.equals(evaluate(requirements.get().value(), type));
	}

	/**
	 * Evaluates the damage-type part of an enchantment's condition. Returns null for
	 * anything that needs server-only information (who hit you, where, with what).
	 */
	private static Boolean evaluate(LootItemCondition condition, Holder<DamageType> type) {
		if (condition instanceof DamageSourceCondition damage) {
			if (damage.predicate().isEmpty()) {
				return true;
			}
			DamageSourcePredicate predicate = damage.predicate().get();
			if (predicate.directEntity().isPresent() || predicate.sourceEntity().isPresent()
					|| predicate.isDirect().isPresent()) {
				return null;
			}
			for (TagPredicate<DamageType> tag : predicate.tags()) {
				if (!tag.matches(type)) {
					return false;
				}
			}
			return true;
		}
		if (condition instanceof InvertedLootItemCondition inverted) {
			Boolean inner = evaluate(inverted.term().value(), type);
			return inner == null ? null : !inner;
		}
		return null;
	}
}
