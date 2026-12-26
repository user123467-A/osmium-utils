package platform;

/** Every feature's start-up, in menu order (the menu key comes first in Controls). */
final class Features {
	private Features() {
	}

	static void init() {
		Platform.setup();
		new myutils.MyUtils().onInitializeClient();
		new statshud.StatsHudClient().onInitializeClient();
		new damagepreview.DamagePreview().onInitializeClient();
		new tabinfo.TabInfo().onInitializeClient();
		new saturation.Saturation().onInitializeClient(); // before Data Inspector, so its tooltip rows come first
		new datainspect.DataInspect().onInitializeClient();
		new imagetext.ImageText().onInitializeClient();
		new fpsping.FpsPing().onInitializeClient();
		new coords.Coords().onInitializeClient();
		new freelook.FreeLook().onInitializeClient();
		new skinchanger.SkinChanger().onInitializeClient();
		// Development-only smoke test (see SmokeTest, which isn't in release jars).
		if (System.getProperty("osmiumutils.smoketest") != null) {
			try {
				Class.forName("platform.SmokeTest").getMethod("start").invoke(null);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
	}
}
