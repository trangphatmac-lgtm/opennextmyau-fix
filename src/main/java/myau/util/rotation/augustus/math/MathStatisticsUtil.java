package myau.util.rotation.augustus.math;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.AxisAlignedBB;

public final class MathStatisticsUtil {
    private MathStatisticsUtil() {
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    public static float lerpFloat(double a, double b, double t) {
        return (float) (a + (b - a) * t);
    }

    public static double modularDistance(double value, double modulus) {
        double rem = value % modulus;
        if (rem < 0.0) {
            rem += modulus;
        }
        return rem > modulus / 2.0 ? modulus - rem : rem;
    }

    public static double roundToDecimalPlaces(double value, int places) {
        double scale = Math.pow(10.0, (double) places);
        return (double) Math.round(value * scale) / scale;
    }

    public static List<HitVecCandidate> sampleBoxSurfacePoints(AxisAlignedBB box, HitVecCandidate relativeRef) {
        return sampleBoxSurfacePoints(relativeRef, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    public static List<HitVecCandidate> sampleBoxSurfacePoints(
        HitVecCandidate relativeRef,
        double minX,
        double minY,
        double minZ,
        double maxX,
        double maxY,
        double maxZ
    ) {
        ArrayList<HitVecCandidate> list = new ArrayList<>();
        double step = 0.06;

        for (double x = minX; x <= maxX; x += step) {
            for (double y = minY; y <= maxY; y += step) {
                if (relativeRef.z > 0.0) {
                    list.add(new HitVecCandidate(x, y, minZ));
                } else {
                    list.add(new HitVecCandidate(x, y, maxZ));
                }
            }
        }

        if (minY > relativeRef.y || maxY < relativeRef.y) {
            for (double x = minX; x <= maxX; x += step) {
                for (double z = minZ + step; z < maxZ; z += step) {
                    if (minY > relativeRef.y) {
                        list.add(new HitVecCandidate(x, minY, z));
                    } else {
                        list.add(new HitVecCandidate(x, maxY, z));
                    }
                }
            }
        }

        for (double y = minY + step; y <= maxY - step; y += step) {
            for (double z = minZ + step; z < maxZ; z += step) {
                if (relativeRef.x > 0.0) {
                    list.add(new HitVecCandidate(minX, y, z));
                } else {
                    list.add(new HitVecCandidate(maxX, y, z));
                }
            }
        }

        return list;
    }

    public static boolean arePointsAdjacent(HitVecCandidate a, HitVecCandidate b) {
        double dx = a.x - b.x;
        double dy = a.y - b.y;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dy * dy + dz * dz) <= 0.06;
    }

    public static HitVecCandidate findDensestHitVecCandidate(List<HitVecCandidate> candidates, int flagIndex) {
        int bestNeighbors = 0;
        HitVecCandidate best = null;
        for (HitVecCandidate candidate : candidates) {
            if (candidate.visibilityFlags != null && candidate.visibilityFlags[flagIndex]) {
                int neighbors = 0;
                for (HitVecCandidate other : candidates) {
                    if (other.visibilityFlags != null && other.visibilityFlags[flagIndex] && arePointsAdjacent(candidate, other)) {
                        neighbors++;
                    }
                }
                if (neighbors > bestNeighbors) {
                    bestNeighbors = neighbors;
                    best = candidate;
                }
                if (neighbors == 4) {
                    return best;
                }
            }
        }
        return best;
    }
}
