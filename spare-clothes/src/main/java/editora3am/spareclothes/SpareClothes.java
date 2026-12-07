package editora3am.spareclothes;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Parte comum (servidor dedicado ou mundo aberto em LAN).
 * Recebe a skin do cliente e retransmite para os outros jogadores que têm o mod.
 */
public class SpareClothes implements ModInitializer {
	public static final String MOD_ID = "spareclothes";
	/** tamanho máximo do PNG enviado pela rede (bytes). */
	public static final int MAX_PNG = 32_000;
	/** intervalo mínimo entre envios do mesmo jogador (nanos). */
	private static final long MIN_GAP_NS = 200_000_000L;

	private static final Map<UUID, SkinBroadcastPayload> SKINS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_SEND = new ConcurrentHashMap<>();

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(SkinUploadPayload.TYPE, SkinUploadPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(SkinBroadcastPayload.TYPE, SkinBroadcastPayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(SkinUploadPayload.TYPE, (payload, context) -> {
			ServerPlayer sender = context.player();
			UUID id = sender.getUUID();

			if (payload.png().length > 0 && !Png.isSkin(payload.png())) return;

			long now = System.nanoTime();
			Long last = LAST_SEND.put(id, now);
			if (last != null && now - last < MIN_GAP_NS) return;

			SkinBroadcastPayload out = new SkinBroadcastPayload(id, payload.slim(), payload.png());
			if (payload.png().length == 0) {
				SKINS.remove(id);
			} else {
				SKINS.put(id, out);
			}
			broadcast(context.server(), sender, out);
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer joined = handler.getPlayer();
			if (!ServerPlayNetworking.canSend(joined, SkinBroadcastPayload.TYPE)) return;
			for (SkinBroadcastPayload p : SKINS.values()) {
				if (!p.player().equals(joined.getUUID())) {
					ServerPlayNetworking.send(joined, p);
				}
			}
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer left = handler.getPlayer();
			LAST_SEND.remove(left.getUUID());
			if (SKINS.remove(left.getUUID()) != null) {
				broadcast(server, left, new SkinBroadcastPayload(left.getUUID(), false, new byte[0]));
			}
		});

		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SKINS.clear();
			LAST_SEND.clear();
		});
	}

	private static void broadcast(MinecraftServer server, ServerPlayer except, SkinBroadcastPayload payload) {
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			if (other != except && ServerPlayNetworking.canSend(other, SkinBroadcastPayload.TYPE)) {
				ServerPlayNetworking.send(other, payload);
			}
		}
	}
}
