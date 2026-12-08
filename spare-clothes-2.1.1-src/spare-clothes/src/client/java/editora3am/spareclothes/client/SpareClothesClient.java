package editora3am.spareclothes.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

public class SpareClothesClient implements ClientModInitializer {
    public static final String MOD_ID = "spareclothes";

    
    private static final int KEY_C = 67; // tecla C

    private static KeyMapping openKey;
    private static boolean started;

    @Override
    public void onInitializeClient() {
        SkinStore.init();

        KeyMapping.Category category =
                KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));

        // tecla padrao: C (pode ser trocada em Opcoes > Controles)
        openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.spareclothes.open",
                KEY_C,
                category));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            // primeira carga das listas, ja com a conta do launcher disponivel.
            if (!started && mc.getUser() != null) {
                started = true;
                SkinStore.refresh(true);
            }
            while (openKey.consumeClick()) {
                if (mc.player != null && mc.gui.screen() == null) {
                    SkinStore.refresh(false);
                    mc.gui.setScreen(new SpareScreen());
                }
            }
        });

        // skins dos outros jogadores chegando pela rede.
        ClientPlayNetworking.registerGlobalReceiver(editora3am.spareclothes.SkinBroadcastPayload.TYPE,
                (payload, context) -> context.client().execute(() -> RemoteSkins.apply(payload)));

        // ao entrar em um mundo ou servidor: limpa o que sobrou e manda o seu visual.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            RemoteSkins.clearAll();
            ClientNet.sendCurrent();
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> RemoteSkins.clearAll());
    }
}
