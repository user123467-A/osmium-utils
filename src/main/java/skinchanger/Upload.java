package skinchanger;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Sends a skin to your Minecraft account, the way the launcher does. */
final class Upload {
	/** The only place your login token is ever sent to. */
	private static final String MOJANG = "https://api.minecraftservices.com/minecraft/profile/skins";
	private static final String BOUNDARY = "----OsmiumUtilsSkin";

	/** The textures your account has now. {@code cape} is null without one. */
	record Result(String skin, boolean slim, String cape) {
	}

	private Upload() {
	}

	/** Blocks: call it off the game thread. The message of the exception is for the player. */
	static Result send(byte[] png, boolean slim, String token) throws IOException {
		return send(MOJANG, png, slim, token);
	}

	static Result send(String url, byte[] png, boolean slim, String token) throws IOException {
		HttpURLConnection http = (HttpURLConnection) URI.create(url).toURL().openConnection();
		int code;
		String body;
		try {
			http.setRequestMethod("POST");
			http.setInstanceFollowRedirects(false);
			http.setConnectTimeout(10_000);
			http.setReadTimeout(20_000);
			http.setDoOutput(true);
			http.setRequestProperty("Authorization", "Bearer " + token);
			http.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + BOUNDARY);
			try (OutputStream out = http.getOutputStream()) {
				out.write(form(png, slim));
			}
			code = http.getResponseCode();
			try (InputStream in = code < 400 ? http.getInputStream() : http.getErrorStream()) {
				body = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		} catch (IOException e) {
			System.err.println("[skinchanger] upload failed: " + e);
			throw new IOException("Couldn't reach Minecraft's skin server");
		} finally {
			http.disconnect();
		}
		if (code != 200) {
			System.err.println("[skinchanger] the skin server answered " + code);
			throw new IOException(switch (code) {
				case 401, 403 -> "Your login ran out: restart the game from your launcher";
				case 429 -> "Too many skin changes: wait a minute and try again";
				case 400 -> "Minecraft didn't accept this skin file";
				default -> "The skin server had a problem (" + code + "), try again later";
			});
		}
		try {
			return parse(body);
		} catch (RuntimeException e) {
			throw new IOException("Couldn't read the skin server's answer");
		}
	}

	private static byte[] form(byte[] png, boolean slim) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write(("--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic")
				+ "\r\n--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n"
				+ "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
		out.write(png);
		out.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
		return out.toByteArray();
	}

	private static Result parse(String body) {
		JsonObject profile = JsonParser.parseString(body).getAsJsonObject();
		JsonObject skin = active(profile.getAsJsonArray("skins"));
		JsonObject cape = active(profile.getAsJsonArray("capes"));
		return new Result(skin.get("url").getAsString(), "SLIM".equalsIgnoreCase(skin.get("variant").getAsString()),
				cape == null ? null : cape.get("url").getAsString());
	}

	private static JsonObject active(JsonArray all) {
		if (all != null) {
			for (JsonElement e : all) {
				if ("ACTIVE".equals(e.getAsJsonObject().get("state").getAsString())) {
					return e.getAsJsonObject();
				}
			}
		}
		return null;
	}
}
