import java.nio.charset.StandardCharsets;

/** Chhoto QR encoder (byte mode, error correction M, version 1-40). Kono external library lage na. */
public final class QrEncoder {
    private static final int[] ECC_PER_BLOCK = {0,10,16,26,18,24,16,18,22,22,26,30,22,22,24,24,28,28,26,26,26,
            26,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28};
    private static final int[] BLOCKS = {0,1,1,1,2,2,4,4,4,5,5,5,8,9,9,10,10,11,13,14,16,
            17,17,18,20,21,23,25,26,28,29,31,33,35,37,38,40,43,45,47,49};

    private final int version, size;
    private final boolean[][] modules, function;

    private QrEncoder(int version) {
        this.version = version;
        size = version * 4 + 17;
        modules = new boolean[size][size];
        function = new boolean[size][size];
    }

    /** true = kalo module. Index: [row][column] */
    public static boolean[][] encode(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        int ver = 1;
        for (; ver <= 40; ver++) {
            int needed = 4 + (ver < 10 ? 8 : 16) + data.length * 8;
            if (needed <= dataCodewords(ver) * 8) break;
        }
        if (ver > 40) throw new IllegalArgumentException("Text onek boro, QR code e dhorbe na.");

        int capacity = dataCodewords(ver) * 8;
        StringBuilder bits = new StringBuilder();
        append(bits, 4, 4);                                  // byte mode
        append(bits, data.length, ver < 10 ? 8 : 16);
        for (byte b : data) append(bits, b & 0xFF, 8);
        append(bits, 0, Math.min(4, capacity - bits.length()));  // terminator
        append(bits, 0, (8 - bits.length() % 8) % 8);
        for (int pad = 0xEC; bits.length() < capacity; pad ^= 0xEC ^ 0x11) append(bits, pad, 8);

        byte[] codewords = new byte[capacity / 8];
        for (int i = 0; i < bits.length(); i++)
            if (bits.charAt(i) == '1') codewords[i / 8] |= (byte) (0x80 >>> (i % 8));

        QrEncoder qr = new QrEncoder(ver);
        qr.drawFunctionPatterns();
        qr.drawData(qr.addEcc(codewords));

        int best = 0, bestScore = Integer.MAX_VALUE;
        for (int m = 0; m < 8; m++) {
            qr.applyMask(m);
            qr.drawFormat(m);
            int score = qr.penalty();
            if (score < bestScore) { best = m; bestScore = score; }
            qr.applyMask(m);                                 // XOR abar = undo
        }
        qr.applyMask(best);
        qr.drawFormat(best);
        return qr.modules;
    }

    private static void append(StringBuilder sb, int value, int len) {
        for (int i = len - 1; i >= 0; i--) sb.append((value >>> i) & 1);
    }

    private static int rawModules(int ver) {
        int result = (16 * ver + 128) * ver + 64;
        if (ver >= 2) {
            int n = ver / 7 + 2;
            result -= (25 * n - 10) * n - 55;
            if (ver >= 7) result -= 36;
        }
        return result;
    }

    private static int dataCodewords(int ver) {
        return rawModules(ver) / 8 - ECC_PER_BLOCK[ver] * BLOCKS[ver];
    }

    // ---------- function patterns ----------
    private void set(int x, int y, boolean dark) {
        modules[y][x] = dark;
        function[y][x] = true;
    }

    private void drawFunctionPatterns() {
        for (int i = 0; i < size; i++) {                     // timing
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        drawFinder(3, 3);
        drawFinder(size - 4, 3);
        drawFinder(3, size - 4);

        if (version >= 2) {                                  // alignment
            int n = version / 7 + 2;
            int step = (version * 8 + n * 3 + 5) / (n * 4 - 4) * 2;
            int[] pos = new int[n];
            pos[0] = 6;
            for (int i = n - 1, p = size - 7; i >= 1; i--, p -= step) pos[i] = p;
            for (int i = 0; i < n; i++)
                for (int j = 0; j < n; j++) {
                    if ((i == 0 && j == 0) || (i == 0 && j == n - 1) || (i == n - 1 && j == 0)) continue;
                    for (int dy = -2; dy <= 2; dy++)
                        for (int dx = -2; dx <= 2; dx++)
                            set(pos[i] + dx, pos[j] + dy, Math.max(Math.abs(dx), Math.abs(dy)) != 1);
                }
        }
        drawFormat(0);                                       // jaiga reserve

        if (version >= 7) {                                  // version info
            int rem = version;
            for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1F25);
            int bits = version << 12 | rem;
            for (int i = 0; i < 18; i++) {
                boolean bit = ((bits >>> i) & 1) != 0;
                int a = size - 11 + i % 3, b = i / 3;
                set(a, b, bit);
                set(b, a, bit);
            }
        }
    }

    private void drawFinder(int cx, int cy) {
        for (int dy = -4; dy <= 4; dy++)
            for (int dx = -4; dx <= 4; dx++) {
                int d = Math.max(Math.abs(dx), Math.abs(dy));
                int x = cx + dx, y = cy + dy;
                if (x >= 0 && x < size && y >= 0 && y < size) set(x, y, d != 2 && d != 4);
            }
    }

    private void drawFormat(int mask) {
        int data = mask;                                     // ECC level M er bits = 00
        int rem = data;
        for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
        int bits = (data << 10 | rem) ^ 0x5412;
        for (int i = 0; i <= 5; i++) set(8, i, bit(bits, i));
        set(8, 7, bit(bits, 6));
        set(8, 8, bit(bits, 7));
        set(7, 8, bit(bits, 8));
        for (int i = 9; i < 15; i++) set(14 - i, 8, bit(bits, i));
        for (int i = 0; i < 8; i++) set(size - 1 - i, 8, bit(bits, i));
        for (int i = 8; i < 15; i++) set(8, size - 15 + i, bit(bits, i));
        set(8, size - 8, true);
    }

    private static boolean bit(int v, int i) {
        return ((v >>> i) & 1) != 0;
    }

    // ---------- Reed-Solomon error correction ----------
    private static int multiply(int x, int y) {
        int z = 0;
        for (int i = 7; i >= 0; i--) {
            z = (z << 1) ^ ((z >>> 7) * 0x11D);
            z ^= ((y >>> i) & 1) * x;
        }
        return z;
    }

    private static byte[] divisor(int degree) {
        byte[] result = new byte[degree];
        result[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                result[j] = (byte) multiply(result[j] & 0xFF, root);
                if (j + 1 < degree) result[j] ^= result[j + 1];
            }
            root = multiply(root, 2);
        }
        return result;
    }

    private static byte[] remainder(byte[] data, byte[] div) {
        byte[] result = new byte[div.length];
        for (byte b : data) {
            int factor = (b ^ result[0]) & 0xFF;
            System.arraycopy(result, 1, result, 0, result.length - 1);
            result[result.length - 1] = 0;
            for (int i = 0; i < result.length; i++) result[i] ^= (byte) multiply(div[i] & 0xFF, factor);
        }
        return result;
    }

    /** Block e bhag kore, ECC jog kore, tarpor interleave kore. */
    private byte[] addEcc(byte[] data) {
        int numBlocks = BLOCKS[version], eccLen = ECC_PER_BLOCK[version];
        int raw = rawModules(version) / 8;
        int numShort = numBlocks - raw % numBlocks;
        int shortData = raw / numBlocks - eccLen;

        byte[][] dat = new byte[numBlocks][], ecc = new byte[numBlocks][];
        byte[] div = divisor(eccLen);
        for (int i = 0, k = 0; i < numBlocks; i++) {
            int len = shortData + (i < numShort ? 0 : 1);
            dat[i] = java.util.Arrays.copyOfRange(data, k, k + len);
            ecc[i] = remainder(dat[i], div);
            k += len;
        }
        byte[] result = new byte[raw];
        int n = 0;
        for (int i = 0; i <= shortData; i++)
            for (byte[] block : dat)
                if (i < block.length) result[n++] = block[i];
        for (int i = 0; i < eccLen; i++)
            for (byte[] block : ecc) result[n++] = block[i];
        return result;
    }

    // ---------- data placement, masking ----------
    private void drawData(byte[] data) {
        int i = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int v = 0; v < size; v++)
                for (int j = 0; j < 2; j++) {
                    int x = right - j;
                    int y = ((right + 1) & 2) == 0 ? size - 1 - v : v;
                    if (!function[y][x] && i < data.length * 8) {
                        modules[y][x] = bit(data[i >>> 3], 7 - (i & 7));
                        i++;
                    }
                }
        }
    }

    private void applyMask(int mask) {
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                boolean invert;
                switch (mask) {
                    case 0:  invert = (x + y) % 2 == 0; break;
                    case 1:  invert = y % 2 == 0; break;
                    case 2:  invert = x % 3 == 0; break;
                    case 3:  invert = (x + y) % 3 == 0; break;
                    case 4:  invert = (x / 3 + y / 2) % 2 == 0; break;
                    case 5:  invert = x * y % 2 + x * y % 3 == 0; break;
                    case 6:  invert = (x * y % 2 + x * y % 3) % 2 == 0; break;
                    default: invert = ((x + y) % 2 + x * y % 3) % 2 == 0;
                }
                if (!function[y][x]) modules[y][x] ^= invert;
            }
    }

    /** Mask bachai korar score (kom = bhalo). */
    private int penalty() {
        int score = 0, dark = 0;
        for (int dir = 0; dir < 2; dir++)
            for (int a = 0; a < size; a++) {
                StringBuilder line = new StringBuilder();
                for (int b = 0; b < size; b++)
                    line.append((dir == 0 ? modules[a][b] : modules[b][a]) ? '1' : '0');
                for (int i = 0, run = 0; i < size; i++) {
                    run = i > 0 && line.charAt(i) == line.charAt(i - 1) ? run + 1 : 1;
                    if (run == 5) score += 3;
                    else if (run > 5) score++;
                }
                for (String p : new String[]{"10111010000", "00001011101"})
                    for (int i = line.indexOf(p); i >= 0; i = line.indexOf(p, i + 1)) score += 40;
            }
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                boolean c = modules[y][x];
                if (c) dark++;
                if (x < size - 1 && y < size - 1 && c == modules[y][x + 1]
                        && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) score += 3;
            }
        int total = size * size;
        score += ((Math.abs(dark * 20 - total * 10) + total - 1) / total - 1) * 10;
        return score;
    }
}
