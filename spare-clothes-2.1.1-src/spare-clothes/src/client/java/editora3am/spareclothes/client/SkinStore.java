package editora3am.spareclothes.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.NativeImage;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** lista de skins, o que esta equipado e o historico (tudo em config/spareclothes.json). */
public final class SkinStore {
    public record Entry(String id, String label, boolean slim, byte[] png, Identifier color, Identifier gray) {}

    /** conteudo do config/spareclothes.json. "before" guarda, para cada item, o que estava equipado antes dele. */
    static final class Config {
        String skin;
        Map<String, String> before = new LinkedHashMap<>();
        List<String> extraNicks = new ArrayList<>();
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("spareclothes");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern NICK = Pattern.compile("[A-Za-z0-9_]{1,16}");
    private static final long REFRESH_GAP = 60_000L;
    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "spareclothes-http");
        t.setDaemon(true);
        return t;
    });
    private static final List<Entry> ENTRIES = new ArrayList<>();
    /** skin equipada ja resolvida, para o mixin ler sem custo a cada quadro. */
    private static Entry current;

    private static Config cfg = new Config();
    private static boolean loading;
    private static long lastRefresh;
    private static volatile int version;

    private SkinStore() {}

    // ---------- leitura ----------

    public static List<Entry> entries() {
        return Collections.unmodifiableList(ENTRIES);
    }

    public static Entry equipped() {
        return current;
    }

    public static boolean isEquipped(Entry e) {
        return e.id().equals(cfg.skin);
    }

    /** o botao undo de um item so vale se ja houve um item equipado antes dele. */
    public static boolean canUndo(Entry e) {
        String t = cfg.before.get(e.id());
        return t != null && (t.isEmpty() || find(t) != null);
    }

    public static boolean loading() {
        return loading;
    }

    /** muda a cada alteracao; a tela confere para se redesenhar. */
    public static int version() {
        return version;
    }

    // ---------- acoes ----------

    public static void equip(Entry e) {
        change(e.id());
    }

    public static void undo(Entry e) {
        if (!canUndo(e)) return;
        String t = cfg.before.get(e.id());
        change(t.isEmpty() ? null : t);
    }

    private static void change(String next) {
        String old = cfg.skin;
        if (Objects.equals(old, next)) return;
        if (next != null) {
            Map<String, String> b = cfg.before;
            b.remove(next);
            b.put(next, old == null ? "" : old);
            while (b.size() > 64) {
                Iterator<String> it = b.keySet().iterator();
                it.next();
                it.remove();
            }
        }
        cfg.skin = next;
        current = find(next);
        version++;
        save();
        ClientNet.sendCurrent();
    }

    // ---------- carregamento ----------

    public static void init() {
        try {
            Path f = file();
            if (Files.isRegularFile(f)) {
                Config c = GSON.fromJson(Files.readString(f), Config.class);
                if (c != null) cfg = c;
            }
        } catch (Exception e) {
            LOGGER.warn("nao consegui ler o config", e);
        }
        if (cfg.before == null) cfg.before = new LinkedHashMap<>();
        if (cfg.extraNicks == null) cfg.extraNicks = new ArrayList<>();
    }

    /** busca as listas em segundo plano. sem force, no maximo uma vez por minuto (evita repetir consultas). */
    public static void refresh(boolean force) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (loading || (!force && now - lastRefresh < REFRESH_GAP)) return;

        String own = ownNick(mc);
        List<String> nicks = new ArrayList<>();
        if (own != null && NICK.matcher(own).matches()) nicks.add(own);
        for (String n : cfg.extraNicks) {
            if (n == null || !NICK.matcher(n).matches() || nicks.size() >= 9) continue;
            boolean dup = false;
            for (String x : nicks) dup |= x.equalsIgnoreCase(n);
            if (!dup) nicks.add(n);
        }

        loading = true;
        version++;
        CompletableFuture
                .supplyAsync(() -> Sources.fetch(nicks, own), EXEC)
                .whenComplete((res, err) -> mc.execute(() -> apply(res, err)));
    }

    private static void apply(Sources.Result res, Throwable err) {
        loading = false;
        lastRefresh = System.currentTimeMillis();
        if (err != null) LOGGER.warn("falha ao atualizar as listas", err);

        if (res != null) {
            Entry old = current;
            rebuild(res);
            // a skin salva no config so aparece depois que a lista chega: avisa o servidor/lan.
            if (old != current) ClientNet.sendCurrent();
        }
        version++;
    }

    private static void rebuild(Sources.Result res) {
        Map<String, Entry> old = new HashMap<>();
        for (Entry e : ENTRIES) old.put(e.id(), e);

        List<Entry> next = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Sources.Raw r : res.items()) {
            if (!seen.add(r.id())) continue;
            Entry prev = old.remove(r.id());
            if (prev != null && Arrays.equals(prev.png(), r.png())) {
                next.add(prev);
                continue;
            }
            if (prev != null) release(prev);
            Entry made = make(r);
            if (made != null) next.add(made);
        }
        // o que sobrou: se a fonte falhou, mantem; senao o item sumiu e sai da lista.
        for (Entry e : old.values()) {
            if (failed(res.failed(), e.id())) {
                next.add(e);
            } else {
                release(e);
            }
        }
        ENTRIES.clear();
        ENTRIES.addAll(next);
        current = find(cfg.skin);
    }

    private static Entry make(Sources.Raw r) {
        NativeImage color = Images.skin(r.png());
        NativeImage gray = Images.skin(r.png());
        if (color == null || gray == null) {
            if (color != null) color.close();
            if (gray != null) gray.close();
            return null;
        }
        Images.gray(gray);
        return new Entry(r.id(), r.label(), r.slim(), r.png(), Images.register(color), Images.register(gray));
    }

    private static void release(Entry e) {
        Images.release(e.color());
        Images.release(e.gray());
    }

    private static boolean failed(Set<String> f, String id) {
        for (String p : f) {
            if (id.equals(p) || (p.endsWith(":") && id.startsWith(p))) return true;
        }
        return false;
    }

    // ---------- config ----------

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("spareclothes.json");
    }

    private static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(cfg));
        } catch (IOException e) {
            LOGGER.warn("nao consegui salvar o config", e);
        }
    }

    private static String ownNick(Minecraft mc) {
        try {
            return mc.getUser().getName();
        } catch (Exception e) {
            return null;
        }
    }

    private static Entry find(String id) {
        if (id == null) return null;
        for (Entry e : ENTRIES) {
            if (e.id().equals(id)) return e;
        }
        return null;
    }
}
