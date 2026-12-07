package editora3am.spareclothes.client.mixin;

import editora3am.spareclothes.client.RemoteSkins;
import editora3am.spareclothes.client.SkinStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void spareclothes$swapSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        AbstractClientPlayer self = (AbstractClientPlayer) (Object) this;

        Identifier texture;
        boolean slim;
        if (self == Minecraft.getInstance().player) {
            // o seu jogador: skin equipada no menu.
            SkinStore.Entry e = SkinStore.equipped();
            if (e == null) return;
            texture = e.color();
            slim = e.slim();
        } else {
            // outros jogadores: skin recebida pela rede (se eles tiverem o mod).
            RemoteSkins.Remote r = RemoteSkins.get(self.getUUID());
            if (r == null) return;
            texture = r.texture();
            slim = r.slim();
        }

        PlayerSkin original = cir.getReturnValue();
        // mantem a capa e as asas originais.
        cir.setReturnValue(new PlayerSkin(
                new ClientAsset.ResourceTexture(texture, texture),
                original.cape(),
                original.elytra(),
                slim ? PlayerModelType.SLIM : PlayerModelType.WIDE,
                original.secure()));
    }
}
