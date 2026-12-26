package skinchanger.mixin;

import java.util.function.Supplier;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.multiplayer.PlayerInfo;

/** The skin a player in the tab list is drawn with. */
@Mixin(PlayerInfo.class)
public interface PlayerInfoAccessor {
	@Mutable
	@Accessor("skinLookup")
	void skinchanger$setSkinLookup(Supplier<?> skin);
}
