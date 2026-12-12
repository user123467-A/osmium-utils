package platform;

//? if fabric {
import net.fabricmc.api.ClientModInitializer;

/** Fabric start-up: sets up each feature. */
public class FabricEntry implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Features.init();
	}
}
//?}
