package editora3am.spareclothes.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.resources.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** skins dos outros jogadores, recebidas pela rede. */
public final class RemoteSkins {
    public record Remote(Identifier texture, boolean slim) {}

    private static final Map<UUID, Remote> MAP = new HashMap<>();

    private RemoteSkins() {}

    public static Remote get(UUID player) {
        return MAP.get(player);
    }

    public static void apply(editora3am.spareclothes.SkinBroadcastPayload p) {
        drop(MAP.remove(p.player()));
        if (p.png().length == 0) return;
        NativeImage img = Images.skin(p.png());
        if (img == null) return;
        MAP.put(p.player(), new Remote(Images.register(img), p.slim()));
    }

    public static void clearAll() {
        for (Remote r : MAP.values()) drop(r);
        MAP.clear();
    }

    private static void drop(Remote r) {
        if (r != null) Images.release(r.texture());
    }
}
