package statshud;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;

/**
 * Times how long each fish actually takes to bite and compares it with what
 * vanilla rules predict for the rod and the bobber's surroundings.
 */
public final class FishingTracker {
	private static final int MAX_SAMPLES = 50;

	/** One bite: how long it took and how long vanilla says it should take on average. */
	public record Sample(int actualTicks, double expectedTicks) {
	}

	private static final Field BITING_FIELD = findBitingField();

	private final Deque<Sample> samples = new ArrayDeque<>();
	private long clock;
	private long waitStart = -1;
	private boolean wasBiting;

	// Conditions accumulated over the current wait.
	private int waitTicks;
	private double rateSum;
	private float waitReduction;

	// Live state for the HUD.
	private boolean bobberRain;
	private boolean bobberSky = true;
	private boolean bobberActive;

	private static Field findBitingField() {
		try {
			Field field = FishingHook.class.getDeclaredField("biting");
			field.setAccessible(true);
			return field;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	public static boolean supported() {
		return BITING_FIELD != null;
	}

	private static boolean isBiting(FishingHook hook) {
		try {
			return BITING_FIELD != null && BITING_FIELD.getBoolean(hook);
		} catch (IllegalAccessException e) {
			return false;
		}
	}

	/** The fishing rod in use, main hand first. Empty stack if none. */
	public static ItemStack rod(Player player) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = player.getItemInHand(hand);
			if (stack.getItem() instanceof FishingRodItem) {
				return stack;
			}
		}
		return ItemStack.EMPTY;
	}

	/** Seconds taken off the wait by the rod's enchantments (vanilla Lure: 5s per level). */
	public static float timeReduction(ItemStack rod) {
		return Math.max(0f, StatCalc.enchantValue(rod, EnchantmentEffectComponents.FISHING_TIME_REDUCTION, 0f));
	}

	public static float luckBonus(ItemStack rod) {
		return StatCalc.enchantValue(rod, EnchantmentEffectComponents.FISHING_LUCK_BONUS, 0f);
	}

	/** How fast the bite timer counts down: 1 normally, 1.25 in rain, 0.5 less with no sky. */
	public static double rate(boolean rain, boolean sky) {
		return 1.0 + (rain ? 0.25 : 0.0) - (sky ? 0.0 : 0.5);
	}

	/**
	 * Average ticks until a bite: a 100-600 tick wait minus the rod's reduction,
	 * followed by a 20-80 tick approach, both counted down at {@code rate}.
	 *
	 * If the reduction makes the wait zero or negative the game re-rolls it on the
	 * next tick, so a reduction of 30s or more means fish never bite at all.
	 */
	public static double expectedTicks(float reductionSeconds, double rate) {
		return (luredTicks(reductionSeconds) + APPROACH_TICKS) / Math.max(rate, 0.01);
	}

	/** Average ticks the fish takes to swim in once the wait is over (20-80). */
	public static final double APPROACH_TICKS = 50;

	/** Average ticks of the main wait after the rod's reduction, at normal speed. */
	public static double luredTicks(float reductionSeconds) {
		double reduction = reductionSeconds * 20.0;
		if (reduction < 100) {
			return 350 - reduction;
		} else if (reduction >= 600) {
			return Double.POSITIVE_INFINITY;
		}
		double rerollChance = (reduction - 100) / 500.0;
		return (600 - reduction) / 2.0 + rerollChance / (1 - rerollChance);
	}

	public void tick(Minecraft mc) {
		Player player = mc.player;
		if (player == null || mc.level == null || mc.isPaused()) {
			return;
		}
		clock++;

		FishingHook hook = player.fishing;
		if (hook == null || hook.isRemoved()) {
			waitStart = -1;
			wasBiting = false;
			bobberActive = false;
			return;
		}

		BlockPos pos = hook.blockPosition();
		bobberRain = mc.level.isRainingAt(pos.above());
		bobberSky = mc.level.canSeeSky(pos.above());
		// The bobber dips in and out of the water as it floats, so once it has
		// landed it counts as fishing until it is reeled in.
		boolean inWater = bobberActive || hook.isInWater();
		boolean biting = isBiting(hook);
		bobberActive = inWater;

		if (!biting && inWater) {
			if (waitStart < 0) {
				waitStart = clock;
				waitTicks = 0;
				rateSum = 0;
				waitReduction = timeReduction(rod(player));
			}
			waitTicks++;
			rateSum += rate(bobberRain, bobberSky);
		}

		if (biting && !wasBiting && waitStart >= 0 && waitTicks > 0) {
			double averageRate = rateSum / waitTicks;
			samples.addLast(new Sample((int) (clock - waitStart), expectedTicks(waitReduction, averageRate)));
			while (samples.size() > MAX_SAMPLES) {
				samples.removeFirst();
			}
			waitStart = -1;
		}
		if (!biting && wasBiting) {
			// Fish got away without being reeled in; the bobber starts a fresh wait.
			waitStart = -1;
		}
		wasBiting = biting;
	}

	public void reset() {
		samples.clear();
		waitStart = -1;
	}

	public int count() {
		return samples.size();
	}

	public double lastSeconds() {
		return samples.isEmpty() ? 0 : samples.peekLast().actualTicks() / 20.0;
	}

	public double averageSeconds() {
		return samples.stream().mapToInt(Sample::actualTicks).average().orElse(0) / 20.0;
	}

	public double averageExpectedSeconds() {
		return samples.stream().mapToDouble(Sample::expectedTicks).average().orElse(0) / 20.0;
	}

	/** Seconds the current cast has been waiting, or -1 if not waiting. */
	public double currentSeconds() {
		return waitStart < 0 ? -1 : (clock - waitStart) / 20.0;
	}

	public boolean bobberActive() {
		return bobberActive;
	}

	public boolean bobberRain() {
		return bobberRain;
	}

	public boolean bobberSky() {
		return bobberSky;
	}
}
