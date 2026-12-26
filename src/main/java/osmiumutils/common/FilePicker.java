package osmiumutils.common;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * The system's "open file" window. Uses LWJGL's TinyFileDialogs when the game has it (older versions);
 * newer versions don't ship it, so otherwise the system's own picker is started as a separate program:
 * a Windows file dialog through PowerShell, Finder's "choose file" on macOS, zenity or kdialog on Linux.
 */
public final class FilePicker {
	private FilePicker() {
	}

	/** Blocks until the window closes: call it off the game thread. Null if cancelled or unavailable. */
	public static String open(String title, String start) {
		try {
			Class<?> tinyfd = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
			Class<?> pointerBuffer = Class.forName("org.lwjgl.PointerBuffer");
			Method m = tinyfd.getMethod("tinyfd_openFileDialog", CharSequence.class, CharSequence.class, pointerBuffer,
					CharSequence.class, boolean.class);
			Object picked = m.invoke(null, title, start == null ? "" : start, null, "Pictures (png, jpg, gif, bmp)", false);
			return picked == null ? null : picked.toString();
		} catch (ReflectiveOperationException | LinkageError e) {
			return system(title);
		}
	}

	private static String system(String title) {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		if (os.contains("win")) {
			// A hidden top-most window owns the dialog so it opens in front of the game.
			String script = "Add-Type -AssemblyName System.Windows.Forms;"
					+ "$o = New-Object System.Windows.Forms.Form -Property @{TopMost=$true; ShowInTaskbar=$false};"
					+ "$d = New-Object System.Windows.Forms.OpenFileDialog;"
					+ "$d.Title = '" + title.replace("'", "''") + "';"
					+ "$d.Filter = 'Pictures|*.png;*.jpg;*.jpeg;*.gif;*.bmp|All files|*.*';"
					+ "if ($d.ShowDialog($o) -eq 'OK') { [Console]::OutputEncoding = [Text.Encoding]::UTF8; $d.FileName }";
			return run(List.of("powershell", "-NoProfile", "-STA", "-NonInteractive", "-Command", script));
		}
		if (os.contains("mac")) {
			return run(List.of("osascript", "-e",
					"POSIX path of (choose file with prompt \"" + title.replace("\"", "") + "\" of type {\"public.image\"})"));
		}
		String picked = run(List.of("zenity", "--file-selection", "--title=" + title,
				"--file-filter=Pictures | *.png *.jpg *.jpeg *.gif *.bmp"));
		return picked != null ? picked : run(List.of("kdialog", "--getopenfilename", ".", "*.png *.jpg *.jpeg *.gif *.bmp"));
	}

	/** Runs a picker program and returns the first line it prints, or null if it failed or was cancelled. */
	private static String run(List<String> command) {
		try {
			Process process = new ProcessBuilder(command).redirectErrorStream(false).start();
			process.getOutputStream().close();
			String line;
			try (BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
				line = out.readLine();
			}
			process.waitFor();
			return line == null || line.isBlank() ? null : line.trim();
		} catch (IOException e) {
			System.err.println("[osmiumutils] no file picker (" + command.get(0) + "): " + e);
			return null;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		}
	}
}
