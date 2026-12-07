package editora3am.spareclothes.client;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

/** Único ponto de rede do mod: só HTTPS, hosts permitidos, sem seguir redirecionamentos. */
final class Http {
	private static final HttpClient CLIENT = HttpClient.newBuilder()
			.followRedirects(HttpClient.Redirect.NEVER)
			.connectTimeout(Duration.ofSeconds(8))
			.build();

	private Http() {}

	private static boolean allowed(URI u) {
		if (!"https".equals(u.getScheme()) || u.getHost() == null) return false;
		String h = u.getHost().toLowerCase(Locale.ROOT);
		return h.equals("api.minecraftservices.com")
				|| h.equals("api.mojang.com")
				|| h.equals("sessionserver.mojang.com")
				|| h.equals("textures.minecraft.net")
				|| h.equals("tlauncher.org")
				|| h.endsWith(".tlauncher.org")
				|| h.equals("auth.tlauncher.org");
	}

	/** Baixa bytes. Retorna null em 404/204; lança em outros erros. */
	static byte[] get(String url, int max) throws IOException, InterruptedException {
		if (url.startsWith("http://")) url = "https://" + url.substring(7);
		URI u = URI.create(url);
		if (!allowed(u)) throw new IOException("servidor nao permitido: " + u.getHost());

		HttpRequest req = HttpRequest.newBuilder(u)
				.timeout(Duration.ofSeconds(12))
				.header("User-Agent", "spareclothes/2.1")
				.GET()
				.build();
		HttpResponse<InputStream> res = CLIENT.send(req, HttpResponse.BodyHandlers.ofInputStream());
		try (InputStream in = res.body()) {
			int code = res.statusCode();
			if (code == 404 || code == 204) return null;
			if (code != 200) throw new IOException("http " + code + " em " + u.getHost());
			byte[] data = in.readNBytes(max + 1);
			if (data.length > max) throw new IOException("resposta grande demais de " + u.getHost());
			return data;
		}
	}

	static String text(String url) throws IOException, InterruptedException {
		byte[] b = get(url, 200_000);
		return b == null ? null : new String(b, StandardCharsets.UTF_8);
	}
}
