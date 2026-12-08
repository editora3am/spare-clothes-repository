package editora3am.spareclothes;

/** Validação rápida de PNG de skin (64x32 ou 64x64). */
public final class Png {
	private Png() {}

	public static boolean isSkin(byte[] b) {
		if (b == null || b.length < 24) return false;
		// assinatura PNG
		if (b[0] != (byte) 0x89 || b[1] != 0x50 || b[2] != 0x4E || b[3] != 0x47) return false;
		if (b[4] != 0x0D || b[5] != 0x0A || b[6] != 0x1A || b[7] != 0x0A) return false;
		// IHDR em offset 8..21
		if (b[12] != 'I' || b[13] != 'H' || b[14] != 'D' || b[15] != 'R') return false;
		int w = u32(b, 16);
		int h = u32(b, 20);
		return w == 64 && (h == 32 || h == 64);
	}

	private static int u32(byte[] b, int o) {
		return ((b[o] & 255) << 24) | ((b[o + 1] & 255) << 16) | ((b[o + 2] & 255) << 8) | (b[o + 3] & 255);
	}
}
