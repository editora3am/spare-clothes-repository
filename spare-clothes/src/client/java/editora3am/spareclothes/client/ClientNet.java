package editora3am.spareclothes.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** envia ao servidor (ou lan) a skin que esta equipada agora. */
public final class ClientNet {
    private static final byte[] EMPTY = new byte[0];

    private ClientNet() {}

    public static void sendCurrent() {
        if (Minecraft.getInstance().player == null) return;
        // servidor sem o mod: nao faz nada.
        if (!ClientPlayNetworking.canSend(editora3am.spareclothes.SkinUploadPayload.TYPE)) return;

        SkinStore.Entry e = SkinStore.equipped();
        byte[] png = e == null ? EMPTY : e.png();
        if (png.length > editora3am.spareclothes.SpareClothes.MAX_PNG) return;

        ClientPlayNetworking.send(new editora3am.spareclothes.SkinUploadPayload(e != null && e.slim(), png));
    }
}
