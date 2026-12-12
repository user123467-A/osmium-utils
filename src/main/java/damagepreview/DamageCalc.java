package damagepreview;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.advancements.predicates.DamageSourcePredicate;
import net.minecraft.advancements.predicates.TagPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ConditionalEffect;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.effects.EnchantmentValueEffect;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.DamageSourceCondition;
import net.minecraft.world.level.storage.loot.predicates.InvertedLootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemEntityPropertyCondition;

/**
 * Client-side copy of the game's melee damage maths (Player.attack, then
 * LivingEntity.hurtServer / actuallyHurt): swing charge, enchantment bonus,
 * crit, armor with toughness and Breach, Resistance, protection enchantments,
 * absorption and shield blocking.
 *
 * Self-contained on purpose: nothing here uses the rest of the mod.
 */
public final class DamageCalc {
	private static final RandomSource RANDOM = RandomSource.create();

	private DamageCalc() {
	}

	/**
	 * Damage numbers for one target.
	 *
	 * @param normal     full-charge hit without a crit
	 * @param crit       full-charge critical hit
	 * @param now        a hit at the current charge and movement state
	 * @param charge     current swing charge, 0-1
	 * @param nowIsCrit  whether a hit right now would be a crit
	 * @param health     target health plus absorption
	 * @param blocked    target is holding up a shield toward you
	 * @param isPlayer   target is a player, so it can heal from food between hits
	 * @param maxHealth  target max health (natural regen stops there)
	 * @param swingTicks ticks between your full-charge swings
	 */
	public record Result(double normal, double crit, double now, float charge, boolean nowIsCrit, double health,
			boolean blocked, boolean isPlayer, double maxHealth, double swingTicks) {
		public int hitsToKill(double damage) {
			if (damage <= 0) {
				return -1;
			}
			return (int) Math.ceil(health / damage - 1e-6);
		}

		/** Hits to kill if the target is a player with full food and saturation healing as fast as possible. */
		public int hitsToKillWithRegen(double damage) {
			return hitsWithRegen(health, maxHealth, damage, swingTicks);
		}
	}

	/** Fast regen (food 20 + saturation): 1 HP every 10 ticks, each costing 1.5 saturation. */
	static final int FAST_REGEN_TICKS = 10;
	/** HP a full 20 saturation buys at fast regen. */
	static final double FAST_REGEN_POOL = 20.0 / 1.5;
	/** Slow regen (food 18+, no saturation): 1 HP every 80 ticks; food 20 -> 18 pays for about 2 of them. */
	static final int SLOW_REGEN_TICKS = 80;
	static final double SLOW_REGEN_POOL = 2.0;
	static final int MAX_HITS = 999;

	/**
	 * Worst case for you: the target starts with full food and 20 saturation and
	 * eats nothing more. Hits land every swingTicks (at least 10, the target's
	 * hurt cooldown). Returns MAX_HITS + 1 if they would not die in MAX_HITS hits.
	 */
	public static int hitsWithRegen(double health, double maxHealth, double damage, double swingTicks) {
		if (damage <= 0) {
			return -1;
		}
		double interval = Math.max(swingTicks, 10.0);
		double hp = health;
		double fastPool = FAST_REGEN_POOL;
		double slowPool = SLOW_REGEN_POOL;
		int fastTimer = 0;
		int slowTimer = 0;
		double nextHit = 0;
		int hits = 0;
		for (int tick = 0; hits <= MAX_HITS; tick++) {
			while (nextHit <= tick && hits <= MAX_HITS) {
				hp -= damage;
				hits++;
				nextHit += interval;
				if (hp <= 1e-6) {
					return hits;
				}
			}
			if (hp < maxHealth) {
				if (fastPool > 0) {
					if (++fastTimer >= FAST_REGEN_TICKS) {
						fastTimer = 0;
						double heal = Math.min(1.0, fastPool);
						fastPool -= heal;
						hp = Math.min(maxHealth, hp + heal);
					}
				} else if (slowPool > 0) {
					if (++slowTimer >= SLOW_REGEN_TICKS) {
						slowTimer = 0;
						slowPool -= 1.0;
						hp = Math.min(maxHealth, hp + 1.0);
					}
				}
			}
		}
		return MAX_HITS + 1;
	}

	public static Result compute(Player player, LivingEntity target) {
		ItemStack weapon = player.getWeaponItem();
		DamageSource source = weapon.getDamageSource(player);
		float charge = player.getAttackStrengthScale(0.5F);
		boolean critReady = canCrit(player, target);

		double normal = afterDefense(target, source, weapon, dealt(player, target, weapon, source, 1f, false));
		double crit = afterDefense(target, source, weapon, dealt(player, target, weapon, source, 1f, true));
		boolean nowIsCrit = charge > 0.9F && critReady;
		double now = afterDefense(target, source, weapon, dealt(player, target, weapon, source, charge, nowIsCrit));

		boolean blocked = target.isBlocking() && facing(target, player);
		double health = target.getHealth() + target.getAbsorptionAmount();
		double maxHealth = target.getMaxHealth() + target.getAbsorptionAmount();
		return new Result(normal, crit, now, charge, nowIsCrit, health, blocked, target instanceof Player,
				maxHealth, player.getCurrentItemAttackStrengthDelay());
	}

	/** Damage the hit carries before the target's defenses (Player.attack). */
	static float dealt(Player player, LivingEntity target, ItemStack weapon, DamageSource source, float charge, boolean crit) {
		float base = (float) attribute(player, Attributes.ATTACK_DAMAGE);
		float enchanted = enchantValue(weapon, EnchantmentEffectComponents.DAMAGE, target, base);
		float magicBoost = charge * (enchanted - base);
		base *= 0.2F + charge * charge * 0.8F;

		// Mace smash bonus from falling (Density adds per block fallen).
		float itemBonus = weapon.getItem().getAttackDamageBonus(target, base, source);
		if (itemBonus > 0) {
			itemBonus += enchantValue(weapon, EnchantmentEffectComponents.SMASH_DAMAGE_PER_FALLEN_BLOCK, target, 0f)
					* (float) player.fallDistance;
		}
		base += itemBonus;
		if (crit) {
			base *= 1.5F;
		}
		return base + magicBoost;
	}

	/** Damage left after the target's armor, Resistance and protection (LivingEntity.actuallyHurt). */
	static double afterDefense(LivingEntity target, DamageSource source, ItemStack weapon, float damage) {
		Holder<DamageType> type = source.typeHolder();

		if (!type.is(DamageTypeTags.BYPASSES_ARMOR)) {
			float armor = (float) attribute(target, Attributes.ARMOR);
			float toughness = (float) attribute(target, Attributes.ARMOR_TOUGHNESS);
			float real = Math.clamp(armor - damage / (2.0F + toughness / 4.0F), armor * 0.2F, 20.0F);
			float fraction = real / 25.0F;
			// Breach lowers how well the armor works.
			fraction = Math.clamp(enchantValue(weapon, EnchantmentEffectComponents.ARMOR_EFFECTIVENESS, target, fraction), 0f, 1f);
			damage *= 1.0F - fraction;
		}

		if (type.is(DamageTypeTags.BYPASSES_EFFECTS)) {
			return damage;
		}

		MobEffectInstance resistance = target.getEffect(MobEffects.RESISTANCE);
		if (resistance != null && !type.is(DamageTypeTags.BYPASSES_RESISTANCE)) {
			int absorb = 25 - (resistance.getAmplifier() + 1) * 5;
			damage = Math.max(damage * absorb / 25.0F, 0.0F);
		}
		if (damage <= 0 || type.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
			return Math.max(damage, 0);
		}

		float points = protectionPoints(target, type);
		if (points > 0) {
			damage *= 1.0F - Math.clamp(points, 0.0F, 20.0F) / 25.0F;
		}
		return damage;
	}

	/** Protection points from the target's worn enchantments that apply to this damage type. */
	static float protectionPoints(LivingEntity target, Holder<DamageType> type) {
		float points = 0f;
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack stack = target.getItemBySlot(slot);
			if (stack.isEmpty()) {
				continue;
			}
			for (var entry : stack.getEnchantments().entrySet()) {
				if (!entry.getKey().value().matchingSlot(slot)) {
					continue;
				}
				for (ConditionalEffect<EnchantmentValueEffect> effect : entry.getKey().value()
						.getEffects(EnchantmentEffectComponents.DAMAGE_PROTECTION)) {
					if (applies(effect.requirements(), type, target)) {
						points = effect.effect().process(entry.getIntValue(), RANDOM, points);
					}
				}
			}
		}
		return points;
	}

	/**
	 * Runs one kind of enchantment value effect over every enchantment on the weapon.
	 * Conditions about the target's type (Smite on undead, Bane on arthropods) are
	 * checked; anything that needs server-only information is treated as not met.
	 */
	static float enchantValue(ItemStack stack, DataComponentType<List<ConditionalEffect<EnchantmentValueEffect>>> component,
			LivingEntity target, float start) {
		float value = start;
		if (stack.isEmpty()) {
			return value;
		}
		for (var entry : stack.getEnchantments().entrySet()) {
			for (ConditionalEffect<EnchantmentValueEffect> effect : entry.getKey().value().getEffects(component)) {
				if (applies(effect.requirements(), null, target)) {
					value = effect.effect().process(entry.getIntValue(), RANDOM, value);
				}
			}
		}
		return value;
	}

	private static boolean applies(Optional<Holder<LootItemCondition>> requirements, Holder<DamageType> type, LivingEntity target) {
		return requirements.isEmpty() || Boolean.TRUE.equals(evaluate(requirements.get().value(), type, target));
	}

	/** True / false when the client can tell, null when it needs the server. */
	private static Boolean evaluate(LootItemCondition condition, Holder<DamageType> type, LivingEntity target) {
		if (condition instanceof DamageSourceCondition damage) {
			if (damage.predicate().isEmpty()) {
				return true;
			}
			if (type == null) {
				return null;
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
		if (condition instanceof LootItemEntityPropertyCondition property) {
			if (property.entityTarget() != LootContext.EntityTarget.THIS || property.predicate().isEmpty()) {
				return null;
			}
			try {
				// Type checks (Smite, Bane) don't touch the level; anything that does throws and counts as unknown.
				return property.predicate().get().matches(null, target.position(), target);
			} catch (RuntimeException e) {
				return null;
			}
		}
		if (condition instanceof InvertedLootItemCondition inverted) {
			Boolean inner = evaluate(inverted.term().value(), type, target);
			return inner == null ? null : !inner;
		}
		return null;
	}

	/** Player.canCriticalAttack, minus the full-charge check. */
	static boolean canCrit(Player player, LivingEntity target) {
		return player.fallDistance > 0.0
				&& !player.onGround()
				&& !player.onClimbable()
				&& !player.isInWater()
				&& !player.hasEffect(MobEffects.BLINDNESS)
				&& !player.isPassenger()
				&& !player.isSprinting();
	}

	/** Shields block hits from the front half. */
	private static boolean facing(LivingEntity target, Player attacker) {
		var look = target.getViewVector(1.0F);
		var toAttacker = attacker.position().subtract(target.position()).normalize();
		return toAttacker.dot(look) > 0;
	}

	/**
	 * Attribute value as the server has it. Armor and toughness are synced to the
	 * client for every entity. Attack damage is not, so it is rebuilt from the base
	 * value, held/worn item modifiers and active effects.
	 */
	static double attribute(LivingEntity entity, Holder<Attribute> attribute) {
		if (attribute.value().isClientSyncable()) {
			return entity.getAttributeValue(attribute);
		}
		List<AttributeModifier> modifiers = new ArrayList<>();
		for (EquipmentSlot slot : EquipmentSlot.VALUES) {
			ItemStack stack = entity.getItemBySlot(slot);
			if (!stack.isEmpty()) {
				stack.forEachModifier(slot, (attr, modifier) -> {
					if (attr.equals(attribute)) {
						modifiers.add(modifier);
					}
				});
			}
		}
		for (MobEffectInstance effect : entity.getActiveEffects()) {
			effect.getEffect().value().createModifiers(effect.getAmplifier(), (attr, modifier) -> {
				if (attr.equals(attribute)) {
					modifiers.add(modifier);
				}
			});
		}
		double value = entity.getAttributeBaseValue(attribute);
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
}
