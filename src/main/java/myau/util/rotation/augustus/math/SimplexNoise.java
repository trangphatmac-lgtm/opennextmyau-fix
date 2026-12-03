package myau.util.rotation.augustus.math;

public class SimplexNoise {
    private static final class Grad3 {
        final byte x;
        final byte y;
        final byte z;

        Grad3(int x, int y, int z) {
            this.x = (byte) x;
            this.y = (byte) y;
            this.z = (byte) z;
        }
    }

    private static final byte[] PERMUTATION_SEED = new byte[]{
        -105, -96, -119, 91, 90, 15, -125, 13, -55, 95, 96, 53, -62, -23, 7, -31,
        -116, 36, 103, 30, 69, -114, 8, 99, 37, -16, 21, 10, 23, -66, 6, -108,
        -9, 120, -22, 75, 0, 26, -59, 62, 94, -4, -37, -53, 117, 35, 11, 32,
        57, -79, 33, 88, -19, -107, 56, 87, -82, 20, 125, -120, -85, -88, 68, -81,
        74, -91, 71, -122, -117, 48, 27, -90, 77, -110, -98, -25, 83, 111, -27, 122,
        60, -45, -123, -26, -36, 105, 92, 41, 55, 46, -11, 40, -12, 102, -113, 54,
        65, 25, 63, -95, 1, -40, 80, 73, -47, 76, -124, -69, -48, 89, 18, -87,
        -56, -60, -121, -126, 116, -68, -97, 86, -92, 100, 109, -58, -83, -70, 3, 64,
        52, -39, -30, -6, 124, 123, 5, -54, 38, -109, 118, 126, -1, 82, 85, -44,
        -49, -50, 59, -29, 47, 16, 58, 17, -74, -67, 28, 42, -33, -73, -86, -43,
        119, -8, -104, 2, 44, -102, -93, 70, -35, -103, 101, -101, -89, 43, -84, 9,
        -127, 22, 39, -3, 19, 98, 108, 110, 79, 113, -32, -24, -78, -71, 112, 104,
        -38, -10, 97, -28, -5, 34, -14, -63, -18, -46, -112, 12, -65, -77, -94, -15,
        81, 51, -111, -21, -7, 14, -17, 107, 49, -64, -42, 31, -75, -57, 106, -99,
        -72, 84, -52, -80, 115, 121, 50, 45, 127, 4, -106, -2, -118, -20, -51, 93,
        -34, 114, 67, 29, 24, 72, -13, -115, -128, -61, 78, 66, -41, 61, -100, -76
    };

    private static final float F2 = 0.36602542F;
    private static final float G2 = 0.21132487F;
    private static final byte[] PERM = new byte[512];
    private static final byte[] PERM_MOD_12 = new byte[512];
    private static final Grad3[] GRAD3 = new Grad3[]{
        new Grad3(1, 1, 0),
        new Grad3(-1, 1, 0),
        new Grad3(1, -1, 0),
        new Grad3(-1, -1, 0),
        new Grad3(1, 0, 1),
        new Grad3(-1, 0, 1),
        new Grad3(1, 0, -1),
        new Grad3(-1, 0, -1),
        new Grad3(0, 1, 1),
        new Grad3(0, -1, 1),
        new Grad3(0, 1, -1),
        new Grad3(0, -1, -1)
    };

    static {
        for (int i = 0; i < 512; i++) {
            PERM[i] = PERMUTATION_SEED[i & 0xFF];
            PERM_MOD_12[i] = (byte) ((PERM[i] & 0xFF) % 12);
        }
    }

    public static float noise(float xin, float yin) {
        float s = (xin + yin) * F2;
        int i = fastFloor(xin + s);
        int j = fastFloor(yin + s);
        float t = (float) (i + j) * G2;
        float x0 = xin - ((float) i - t);
        float y0 = yin - ((float) j - t);
        int i1;
        int j1;
        if (x0 > y0) {
            i1 = 1;
            j1 = 0;
        } else {
            i1 = 0;
            j1 = 1;
        }
        float x1 = x0 - (float) i1 + G2;
        float y1 = y0 - (float) j1 + G2;
        float x2 = x0 - 1.0F + 2.0F * G2;
        float y2 = y0 - 1.0F + 2.0F * G2;

        int ii = i & 0xFF;
        int jj = j & 0xFF;
        int gi0 = PERM_MOD_12[ii + (PERM[jj] & 0xFF) & 0xFF] & 0xFF;
        int gi1 = PERM_MOD_12[ii + i1 + (PERM[jj + j1] & 0xFF) & 0xFF] & 0xFF;
        int gi2 = PERM_MOD_12[ii + 1 + (PERM[jj + 1] & 0xFF) & 0xFF] & 0xFF;

        float n0;
        float t0 = 0.5F - x0 * x0 - y0 * y0;
        if (t0 < 0.0F) {
            n0 = 0.0F;
        } else {
            t0 *= t0;
            n0 = t0 * t0 * dot(GRAD3[gi0], x0, y0);
        }

        float n1;
        float t1 = 0.5F - x1 * x1 - y1 * y1;
        if (t1 < 0.0F) {
            n1 = 0.0F;
        } else {
            t1 *= t1;
            n1 = t1 * t1 * dot(GRAD3[gi1], x1, y1);
        }

        float n2;
        float t2 = 0.5F - x2 * x2 - y2 * y2;
        if (t2 < 0.0F) {
            n2 = 0.0F;
        } else {
            t2 *= t2;
            n2 = t2 * t2 * dot(GRAD3[gi2], x2, y2);
        }

        return 70.0F * (n0 + n1 + n2);
    }

    private static int fastFloor(float x) {
        int xi = (int) x;
        return x < (float) xi ? xi - 1 : xi;
    }

    private static float dot(Grad3 g, float x, float y) {
        return (float) g.x * x + (float) g.y * y;
    }
}
