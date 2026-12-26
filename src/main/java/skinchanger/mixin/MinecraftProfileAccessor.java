package skinchanger.mixin;

import java.util.concurrent.CompletableFuture;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.Minecraft;

/** Your own profile (with your skin), which the game only loads when it starts. */
@Mixin(Minecraft.class)
public interface MinecraftProfileAccessor {
	@Mutable
	@Accessor("profileFuture")
	void skinchanger$setProfileFuture(CompletableFuture<?> profile);
}
