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
		new datainspect.DataInspect().onInitializeClient();
		new imagetext.ImageText().onInitializeClient();
		new fpsping.FpsPing().onInitializeClient();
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
