package com.solid.biomeplacer.engine;

/**
 * Small, dependency-free, allocation-free 2D simplex noise generator.
 *
 * <p>The permutation table is derived deterministically from a 64-bit seed, so identical
 * coordinates always produce identical noise values across chunk boundaries, threads and
 * game sessions. Instances are immutable after construction and safe to share between
 * worker threads.</p>
 */
public final class FastNoiseLite {
    private static final float F2 = 0.3660254037844386f; // 0.5 * (sqrt(3) - 1)
    private static final float G2 = 0.2113248654051871f; // (3 - sqrt(3)) / 6
    private static final float NORM_2D = 70.0f;

    private static final float[] GRAD_X = {1f, -1f, 1f, -1f, 1f, -1f, 1f, -1f, 0f, 0f, 0f, 0f};
    private static final float[] GRAD_Y = {1f, 1f, -1f, -1f, 0f, 0f, 0f, 0f, 1f, -1f, 1f, -1f};

    private final int[] perm = new int[512];
    private final int[] permMod12 = new int[512];
    private final long seed;

    public FastNoiseLite(long seed) {
        this.seed = seed;
        int[] p = new int[256];
        for (int i = 0; i < 256; i++) {
            p[i] = i;
        }

        long state = seed;
        for (int i = 255; i > 0; i--) {
            state += 0x9E3779B97F4A7C15L;
            long mixed = mix64(state);
            int j = (int) Long.remainderUnsigned(mixed, i + 1);
            int tmp = p[i];
            p[i] = p[j];
            p[j] = tmp;
        }

        for (int i = 0; i < 512; i++) {
            int value = p[i & 255];
            this.perm[i] = value;
            this.permMod12[i] = value % 12;
        }
    }

    public long getSeed() {
        return this.seed;
    }

    /**
     * Samples 2D simplex noise. The result is in the range [-1, 1].
     */
    public float getNoise(float xin, float yin) {
        float s = (xin + yin) * F2;
        int i = fastFloor(xin + s);
        int j = fastFloor(yin + s);

        float t = (i + j) * G2;
        float x0 = xin - (i - t);
        float y0 = yin - (j - t);

        int i1;
        int j1;
        if (x0 > y0) {
            i1 = 1;
            j1 = 0;
        } else {
            i1 = 0;
            j1 = 1;
        }

        float x1 = x0 - i1 + G2;
        float y1 = y0 - j1 + G2;
        float x2 = x0 - 1.0f + 2.0f * G2;
        float y2 = y0 - 1.0f + 2.0f * G2;

        int ii = i & 255;
        int jj = j & 255;
        int gi0 = this.permMod12[ii + this.perm[jj]];
        int gi1 = this.permMod12[ii + i1 + this.perm[jj + j1]];
        int gi2 = this.permMod12[ii + 1 + this.perm[jj + 1]];

        float n0 = 0.0f;
        float n1 = 0.0f;
        float n2 = 0.0f;

        float t0 = 0.5f - x0 * x0 - y0 * y0;
        if (t0 > 0.0f) {
            t0 *= t0;
            n0 = t0 * t0 * (GRAD_X[gi0] * x0 + GRAD_Y[gi0] * y0);
        }

        float t1 = 0.5f - x1 * x1 - y1 * y1;
        if (t1 > 0.0f) {
            t1 *= t1;
            n1 = t1 * t1 * (GRAD_X[gi1] * x1 + GRAD_Y[gi1] * y1);
        }

        float t2 = 0.5f - x2 * x2 - y2 * y2;
        if (t2 > 0.0f) {
            t2 *= t2;
            n2 = t2 * t2 * (GRAD_X[gi2] * x2 + GRAD_Y[gi2] * y2);
        }

        float result = NORM_2D * (n0 + n1 + n2);
        if (result > 1.0f) {
            return 1.0f;
        }
        if (result < -1.0f) {
            return -1.0f;
        }
        return result;
    }

    /**
     * Convenience overload matching the common {@code noise2D} naming.
     */
    public float noise2D(float x, float y) {
        return getNoise(x, y);
    }

    private static int fastFloor(float value) {
        int truncated = (int) value;
        return value < (float) truncated ? truncated - 1 : truncated;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
