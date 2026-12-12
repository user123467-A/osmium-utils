//? if <1.21.9 {
/*package platform;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;

// Before 1.21.9 screens got keys as plain numbers; this lets the same screen code build there.
public record KeyEvent(int key, int scancode, int modifiers) {
	// Ctrl, or Cmd on a Mac.
	public boolean hasControlDownWithQuirk() {
		return (modifiers & (Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL)) != 0;
	}
}
*///?}
