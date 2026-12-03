package myau.util.rotation.augustus.math;

import java.security.SecureRandom;
import java.util.concurrent.ThreadLocalRandom;

public final class AugustusRandom {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private AugustusRandom() {
    }

    public static int nextInt(double min, double max) {
        return nextInt((int) min, (int) max);
    }

    public static int nextInt(int min, int max) {
        if (max == Integer.MAX_VALUE) {
            max--;
        }
        if (min == Integer.MAX_VALUE) {
            min--;
        }
        if (min == max) {
            return min;
        }
        if (min > max) {
            int tmp = min;
            min = max;
            max = tmp;
        }
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    public static long nextLong(long min, long max) {
        if (min == max) {
            return min;
        }
        if (min > max) {
            long tmp = min;
            min = max;
            max = tmp;
        }
        return ThreadLocalRandom.current().nextLong(min, max + 1L);
    }

    public static float nextFloat(float min, float max) {
        if (min == max) {
            return min;
        }
        if (min > max) {
            float tmp = min;
            min = max;
            max = tmp;
        }
        return (float) ThreadLocalRandom.current().nextDouble((double) min, (double) max);
    }

    public static float nextFloat(double min, double max) {
        return nextFloat((float) min, (float) max);
    }

    public static double nextDouble(double min, double max) {
        if (min == max) {
            return min;
        }
        if (min > max) {
            double tmp = min;
            min = max;
            max = tmp;
        }
        return ThreadLocalRandom.current().nextDouble(min, max);
    }

    public static float nextSecureFloat(double min, double max) {
        if (min == max) {
            return (float) min;
        }
        if (min > max) {
            double tmp = min;
            min = max;
            max = tmp;
        }
        float diff = (float) (max - min);
        return (float) (min + (double) (SECURE_RANDOM.nextFloat() * diff));
    }

    public static double nextSecureDouble(double min, double max) {
        if (min == max) {
            return min;
        }
        if (min > max) {
            double tmp = min;
            min = max;
            max = tmp;
        }
        return min + SECURE_RANDOM.nextDouble() * (max - min);
    }

    public static int nextSecureInt(int min, int max) {
        if (min == max) {
            return min;
        }
        if (min > max) {
            int tmp = min;
            min = max;
            max = tmp;
        }
        return min + SECURE_RANDOM.nextInt((max - min) + 1);
    }

    public static double nextSecureIntAsDouble(double min, double max) {
        return (double) nextSecureInt((int) min, (int) max);
    }
}
