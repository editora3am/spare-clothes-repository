package editora3am.spareclothes.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import editora3am.spareclothes.Png;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Fontes de skin:
 * - Mojang (sempre, pelo nick)
 * - Pasta local skins/ (sempre)
 * - Biblioteca do launcher oficial (launcher_custom_skins.json / launcher_skins.json)
 * - TLauncher (só se detectado)
 * - SKLauncher (só se detectado; por enquanto só marcação — API pública limitada)
 */
final class Sources {
	record Raw(String id, String label, boolean slim, byte[] png) {}

	record Result(List<Raw> items, Set<String> failed) {}

	private static final Logger LOGGER = LoggerFactory.getLogger("spareclothes");
	private static final int MAX_LOCAL = 64;
	private static final int MAX_LAUNCHER = 100;

	private Sources() {}

	/**
	 * Ordem da lista:
	 * 1) skins do launcher oficial (topo)
	 * 2) TLauncher (só se detectado)
	 * 3) pasta local skins/
	 * Não busca "mojang" como entrada separada (evita duplicar a skin do launcher).
	 * Deduplica por conteúdo do PNG.
	 */
	static Result fetch(List<String> nicks, String own) {
		List<Raw> out = new ArrayList<>();
		Set<String> failed = new HashSet<>();

		// 1. biblioteca do launcher oficial primeiro
		try {
			launcherLibrary(out);
		} catch (Exception e) {
			failed.add("launcher:");
			LOGGER.warn("launcher_custom_skins.json falhou: {}", e.toString());
		}

		// 2. TLauncher só se o jogo veio dele
		if (LauncherDetect.isTLauncher()) {
			for (String nick : nicks) {
				boolean mine = nick.equalsIgnoreCase(own);
				try {
					tlauncher(nick, mine, out);
				} catch (Exception e) {
					failed.add("tlauncher:" + nick);
					LOGGER.warn("tlauncher falhou para {}: {}", nick, e.toString());
				}
			}
		}

		// 3. pasta skins/ (pirata / custom)
		try {
			localFolder(out);
		} catch (Exception e) {
			failed.add("local:");
			LOGGER.warn("pasta skins/ falhou: {}", e.toString());
		}

		if (LauncherDetect.isSKLauncher()) {
			LOGGER.info("SKLauncher detectado — use a pasta skins/ para skins custom.");
		}

		// dedup por conteúdo do PNG (mesma skin não aparece duas vezes)
		List<Raw> unique = new ArrayList<>();
		Set<Integer> seenHash = new HashSet<>();
		for (Raw r : out) {
			int h = java.util.Arrays.hashCode(r.png());
			if (seenHash.add(h)) unique.add(r);
		}
		return new Result(unique, failed);
	}

	// ---------- Mojang ----------

	private static void mojang(String nick, boolean mine, List<Raw> out) throws Exception {
		String lookup = Http.text("https://api.minecraftservices.com/minecraft/profile/lookup/name/" + nick);
		if (lookup == null) return;
		JsonObject who = JsonParser.parseString(lookup).getAsJsonObject();
		if (!who.has("id")) return;
		String profile = Http.text("https://sessionserver.mojang.com/session/minecraft/profile/" + who.get("id").getAsString());
		if (profile == null) return;
		addTextures("mojang", nick, mine, texturesOf(JsonParser.parseString(profile).getAsJsonObject()), out);
	}

	// ---------- TLauncher (só se detectado) ----------

	private static void tlauncher(String nick, boolean mine, List<Raw> out) throws Exception {
		String body = Http.text("https://auth.tlauncher.org/skin/profile/texture/login/" + nick);
		if (body == null || body.isBlank()) return;
		addTextures("tlauncher", nick, mine, texturesOf(JsonParser.parseString(body).getAsJsonObject()), out);
	}

	// ---------- Pasta local skins/ ----------

	private static void localFolder(List<Raw> out) throws IOException {
		Path dir = FabricLoader.getInstance().getGameDir().resolve("skins");
		if (!Files.isDirectory(dir)) {
			try {
				Files.createDirectories(dir);
			} catch (IOException ignored) {
				return;
			}
			return;
		}
		int count = 0;
		try (Stream<Path> stream = Files.list(dir)) {
			for (Path p : stream.filter(f -> f.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).toList()) {
				if (count >= MAX_LOCAL) break;
				byte[] png = Files.readAllBytes(p);
				if (!Png.isSkin(png)) continue;
				String name = p.getFileName().toString();
				if (name.length() > 4) name = name.substring(0, name.length() - 4);
				boolean slim = Images.guessSlim(png);
				out.add(new Raw("local:" + name, name, slim, png));
				count++;
			}
		}
	}

	// ---------- Biblioteca do launcher oficial ----------

	private static void launcherLibrary(List<Raw> out) throws IOException {
		int count = 0;
		for (Path p : launcherFiles()) {
			if (!Files.isRegularFile(p) || Files.size(p) > 32_000_000L) continue;
			JsonObject root = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
			JsonElement skins = root.get("customSkins");
			if (skins == null || !skins.isJsonObject()) continue;
			for (Map.Entry<String, JsonElement> en : skins.getAsJsonObject().entrySet()) {
				if (count >= MAX_LAUNCHER || !en.getValue().isJsonObject()) continue;
				JsonObject o = en.getValue().getAsJsonObject();

				byte[] png = null;
				// prefer skinImage, depois qualquer data:image
				if (o.has("skinImage")) png = decodeData(o.get("skinImage"));
				if (png == null) {
					for (Map.Entry<String, JsonElement> f : o.entrySet()) {
						png = decodeData(f.getValue());
						if (png != null) break;
					}
				}
				if (png == null || !Png.isSkin(png)) continue;

				boolean slim;
				if (o.has("slim") && o.get("slim").isJsonPrimitive()) {
					slim = o.get("slim").getAsBoolean();
				} else if (o.has("model") && o.get("model").isJsonPrimitive()) {
					slim = "slim".equalsIgnoreCase(o.get("model").getAsString());
				} else {
					slim = Images.guessSlim(png);
				}

				String label = en.getKey();
				if (o.has("name") && o.get("name").isJsonPrimitive()) {
					String n = o.get("name").getAsString();
					if (n != null && !n.isBlank() && !n.equals("...")) label = n;
				}
				out.add(new Raw("launcher:" + en.getKey(), label, slim, png));
				count++;
			}
		}
	}

	private static List<Path> launcherFiles() {
		Set<Path> set = new LinkedHashSet<>();
		Path d = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
		for (int i = 0; i < 4 && d != null; i++, d = d.getParent()) {
			set.add(d.resolve("launcher_custom_skins.json"));
			set.add(d.resolve("launcher_skins.json"));
		}
		String home = System.getProperty("user.home", "");
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		String appdata = System.getenv("APPDATA");
		if (os.contains("win") && appdata != null) {
			set.add(Path.of(appdata, ".minecraft", "launcher_custom_skins.json"));
			set.add(Path.of(appdata, ".minecraft", "launcher_skins.json"));
		} else if (os.contains("mac")) {
			Path mac = Path.of(home, "Library", "Application Support", "minecraft");
			set.add(mac.resolve("launcher_custom_skins.json"));
			set.add(mac.resolve("launcher_skins.json"));
		} else {
			set.add(Path.of(home, ".minecraft", "launcher_custom_skins.json"));
			set.add(Path.of(home, ".minecraft", "launcher_skins.json"));
		}
		return new ArrayList<>(set);
	}

	private static byte[] decodeData(JsonElement e) {
		if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) return null;
		String s = e.getAsString();
		if (s.length() < 40 || s.length() > 400_000) return null;
		int comma = s.indexOf("base64,");
		if (comma >= 0) s = s.substring(comma + 7);
		if (!s.startsWith("iVBOR")) return null;
		try {
			return Base64.getMimeDecoder().decode(s);
		} catch (IllegalArgumentException ex) {
			return null;
		}
	}

	private static JsonObject texturesOf(JsonObject root) {
		if (root.has("properties") && root.get("properties").isJsonArray()) {
			JsonArray props = root.getAsJsonArray("properties");
			for (JsonElement el : props) {
				JsonObject o = el.getAsJsonObject();
				if (o.has("name") && "textures".equals(o.get("name").getAsString()) && o.has("value")) {
					String dec = new String(Base64.getDecoder().decode(o.get("value").getAsString()), StandardCharsets.UTF_8);
					JsonObject inner = JsonParser.parseString(dec).getAsJsonObject();
					if (inner.has("textures") && inner.get("textures").isJsonObject()) {
						return inner.getAsJsonObject("textures");
					}
				}
			}
			return new JsonObject();
		}
		if (root.has("textures") && root.get("textures").isJsonObject()) {
			return root.getAsJsonObject("textures");
		}
		return root;
	}

	private static void addTextures(String source, String nick, boolean mine, JsonObject t, List<Raw> out) throws Exception {
		String label = mine ? source : source + ": " + nick.toLowerCase(Locale.ROOT);
		if (!t.has("SKIN") || !t.get("SKIN").isJsonObject()) return;
		JsonObject o = t.getAsJsonObject("SKIN");
		if (!o.has("url")) return;

		byte[] png = Http.get(o.get("url").getAsString(), 64_000);
		if (png == null || !Png.isSkin(png)) return;

		boolean slim;
		JsonElement meta = o.get("metadata");
		if (meta != null && meta.isJsonObject() && meta.getAsJsonObject().has("model")) {
			slim = "slim".equalsIgnoreCase(meta.getAsJsonObject().get("model").getAsString());
		} else {
			slim = Images.guessSlim(png);
		}
		out.add(new Raw(source + ":" + nick, label, slim, png));
	}
}
