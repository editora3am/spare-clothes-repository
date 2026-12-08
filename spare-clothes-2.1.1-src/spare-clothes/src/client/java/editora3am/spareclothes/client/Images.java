package editora3am.spareclothes.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicInteger;

/** decodificacao de skins, versao cinza dos icones e registro de texturas. */
final class Images {
    private static final AtomicInteger COUNTER = new AtomicInteger();

    private Images() {}

    /** skin pronta para uso (sempre 64x64), ou null se a imagem for invalida. */
    static NativeImage skin(byte[] png) {
        if (!editora3am.spareclothes.Png.isSkin(png)) return null;
        try (InputStream in = new ByteArrayInputStream(png)) {
            NativeImage src = NativeImage.read(in);
            NativeImage img = src;
            if (src.getWidth() == 64 && src.getHeight() == 32) {
                img = new NativeImage(64, 64, true);
                for (int y = 0; y < 32; y++) {
                    for (int x = 0; x < 64; x++) {
                        img.setPixel(x, y, src.getPixel(x, y));
                    }
                }
                src.close();
                // converte o formato antigo: espelha perna e braco direitos para os esquerdos.
                flip(img, 4, 16, 16, 32, 4, 4);
                flip(img, 8, 16, 16, 32, 4, 4);
                flip(img, 0, 20, 24, 32, 4, 12);
                flip(img, 4, 20, 16, 32, 4, 12);
                flip(img, 8, 20, 8, 32, 4, 12);
                flip(img, 12, 20, 16, 32, 4, 12);
                flip(img, 44, 16, -8, 32, 4, 4);
                flip(img, 48, 16, -8, 32, 4, 4);
                flip(img, 40, 20, 0, 32, 4, 12);
                flip(img, 44, 20, -8, 32, 4, 12);
                flip(img, 48, 20, -16, 32, 4, 12);
                flip(img, 52, 20, -8, 32, 4, 12);
            } else if (src.getWidth() != 64 || src.getHeight() != 64) {
                src.close();
                return null;
            } else {
                // 64x64: só a cabeça base precisa ser opaca (regra do vanilla).
                // Não tocar no resto — preserva pixels de olhos/features do ETF, Just Expressions, etc.
                opaque(img, 0, 0, 32, 16);
                return img;
            }
            // chegou aqui = veio de 64x32 convertido
            opaque(img, 0, 0, 32, 16);
            opaque(img, 0, 16, 64, 32);
            opaque(img, 16, 48, 48, 64);
            return img;
        } catch (Exception e) {
            return null;
        }
    }

    /** skin "slim" (alex) tem este pixel transparente. so serve quando a fonte nao diz o modelo. */
    static boolean guessSlim(byte[] png) {
        if (!editora3am.spareclothes.Png.isSkin(png)) return false;
        try (InputStream in = new ByteArrayInputStream(png)) {
            NativeImage img = NativeImage.read(in);
            boolean slim = img.getHeight() == 64 && ((img.getPixel(54, 20) >>> 24) & 0xFF) == 0;
            img.close();
            return slim;
        } catch (Exception e) {
            return false;
        }
    }

    /** tira a cor da imagem, mantendo a transparencia (a ordem dos canais nao importa na media). */
    static void gray(NativeImage img) {
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int c = img.getPixel(x, y);
                int avg = ((c & 0xFF) + ((c >> 8) & 0xFF) + ((c >> 16) & 0xFF)) / 3;
                img.setPixel(x, y, (c & 0xFF000000) | (avg << 16) | (avg << 8) | avg);
            }
        }
    }

    static Identifier register(NativeImage img) {
        Identifier id = Identifier.fromNamespaceAndPath(
                SpareClothesClient.MOD_ID, "tex/" + COUNTER.incrementAndGet());
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> id.toString(), img));
        return id;
    }

    static void release(Identifier id) {
        if (id != null) Minecraft.getInstance().getTextureManager().release(id);
    }

    private static void flip(NativeImage img, int x, int y, int xo, int yo, int w, int h) {
        for (int yy = 0; yy < h; yy++) {
            for (int xx = 0; xx < w; xx++) {
                img.setPixel(x + xo + (w - 1 - xx), y + yo + yy, img.getPixel(x + xx, y + yy));
            }
        }
    }

    private static void opaque(NativeImage img, int x0, int y0, int x1, int y1) {
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                img.setPixel(x, y, img.getPixel(x, y) | 0xFF000000);
            }
        }
    }
}
