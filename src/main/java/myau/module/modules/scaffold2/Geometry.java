package myau.module.modules.scaffold2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleConsumer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.Vec3;
import net.minecraft.util.Vec3i;

public final class Geometry {
    public static final double EPS = 1.0E-9;

    private Geometry() {
    }

    public static boolean approxEquals(double a, double b) {
        return Math.abs(b - a) < 1.0E-5;
    }

    public static final class PointPair {
        public final Vec3 first;
        public final Vec3 second;

        public PointPair(Vec3 first, Vec3 second) {
            this.first = first;
            this.second = second;
        }
    }

    public static final class NearestPoint {
        public final Vec3 point;
        public final double distanceSquared;

        public NearestPoint(Vec3 point, double distanceSquared) {
            this.point = point;
            this.distanceSquared = distanceSquared;
        }
    }

    private static final class DoubleList {
        private double[] data;
        private int size;

        DoubleList(int initialCapacity) {
            this.data = new double[initialCapacity];
        }

        double get(int index) {
            return this.data[index];
        }

        int size() {
            return this.size;
        }

        void addFinite(double value) {
            if (Double.isFinite(value)) {
                this.add(value);
            }
        }

        void add(double value) {
            if (this.size == this.data.length) {
                this.data = Arrays.copyOf(this.data, Math.max(4, this.size * 2));
            }
            this.data[this.size++] = value;
        }

        void sortUnique() {
            if (this.size <= 1) {
                return;
            }
            for (int i = 1; i < this.size; i++) {
                double val = this.data[i];
                int j = i;
                while (j > 0 && this.data[j - 1] > val) {
                    this.data[j] = this.data[j - 1];
                    j--;
                }
                this.data[j] = val;
            }
            int write = 1;
            for (int i = 1; i < this.size; i++) {
                double val = this.data[i];
                if (val != this.data[write - 1]) {
                    this.data[write++] = val;
                }
            }
            this.size = write;
        }
    }

    public enum ParamRange {
        UNBOUNDED(Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, new double[0]),
        FORWARD(0.0, Double.POSITIVE_INFINITY, new double[]{0.0}),
        SEGMENT_01(0.0, 1.0, new double[]{0.0, 1.0});

        private final double min;
        private final double max;
        private final double[] endpoints;

        ParamRange(double min, double max, double[] endpoints) {
            this.min = min;
            this.max = max;
            this.endpoints = endpoints;
        }

        public double getMin() {
            return this.min;
        }

        public double getMax() {
            return this.max;
        }

        public double[] getEndpoints() {
            return this.endpoints;
        }

        public double validate(double t) {
            if (!Double.isFinite(t)) {
                return Double.NaN;
            }
            if (t < this.min - EPS || t > this.max + EPS) {
                return Double.NaN;
            }
            return this.clampRaw(t);
        }

        public double clamp(double t) {
            return Double.isFinite(t) ? this.clampRaw(t) : Double.NaN;
        }

        private double clampRaw(double t) {
            if (t < this.min) {
                return this.min;
            }
            return t > this.max ? this.max : t;
        }
    }

    public interface LineLike {
        Vec3 getOrigin();

        Vec3 getDirection();

        ParamRange getRange();

        default Vec3 pointAtUnchecked(double t) {
            return VecMath.fma(this.getOrigin(), t, this.getDirection());
        }

        default Vec3 pointAt(double t) {
            double clamped = this.getRange().validate(t);
            return Double.isNaN(clamped) ? null : this.pointAtUnchecked(clamped);
        }

        default double projectParam(double x, double y, double z) {
            Vec3 o = this.getOrigin();
            Vec3 d = this.getDirection();
            return VecMath.dot(d, x - o.xCoord, y - o.yCoord, z - o.zCoord) / VecMath.lengthSqr(d);
        }

        default double projectParam(Vec3 point) {
            return this.projectParam(point.xCoord, point.yCoord, point.zCoord);
        }

        default Vec3 nearestPointTo(Vec3 point) {
            double t = this.getRange().clamp(this.projectParam(point));
            if (Double.isNaN(t)) {
                throw new IllegalStateException("Unable to project point " + point + " on geometry " + this);
            }
            return this.pointAtUnchecked(t);
        }

        default NearestPoint nearestPointToBox(AxisAlignedBB box) {
            Vec3 origin = this.getOrigin();
            Vec3 dir = this.getDirection();
            double ox = origin.xCoord;
            double oy = origin.yCoord;
            double oz = origin.zCoord;
            double dx = dir.xCoord;
            double dy = dir.yCoord;
            double dz = dir.zCoord;

            DoubleList splits = new DoubleList(6);
            if (!approxEquals(dx, 0.0)) {
                splits.addFinite((box.minX - ox) / dx);
                splits.addFinite((box.maxX - ox) / dx);
            }
            if (!approxEquals(dy, 0.0)) {
                splits.addFinite((box.minY - oy) / dy);
                splits.addFinite((box.maxY - oy) / dy);
            }
            if (!approxEquals(dz, 0.0)) {
                splits.addFinite((box.minZ - oz) / dz);
                splits.addFinite((box.maxZ - oz) / dz);
            }
            splits.sortUnique();

            ParamRange range = this.getRange();
            final double[] best = new double[]{Double.NaN, Double.POSITIVE_INFINITY};
            DoubleConsumer evaluate = rawT -> {
                double t = range.validate(rawT);
                if (!Double.isNaN(t)) {
                    double px = ox + dx * t;
                    double py = oy + dy * t;
                    double pz = oz + dz * t;
                    double dist = VecMath.distanceSqToBox(box, px, py, pz);
                    if (Double.isNaN(best[0]) || dist < best[1] - EPS) {
                        best[0] = t;
                        best[1] = dist;
                    }
                }
            };

            for (double ep : range.getEndpoints()) {
                evaluate.accept(ep);
            }
            for (int i = 0; i < splits.size(); i++) {
                evaluate.accept(splits.get(i));
            }

            DoubleList bounds = new DoubleList(8);
            for (int i = 0; i < splits.size(); i++) {
                addInRange(bounds, range, splits.get(i));
            }
            for (double ep : range.getEndpoints()) {
                addInRange(bounds, range, ep);
            }
            bounds.sortUnique();

            double prev = range.getMin();
            for (int i = 0; i < bounds.size(); i++) {
                double next = bounds.get(i);
                evalInterval(box, range, prev, next, origin, dir, evaluate);
                prev = next;
            }
            evalInterval(box, range, prev, range.getMax(), origin, dir, evaluate);

            if (Double.isNaN(best[0])) {
                evaluate.accept(0.0);
            }
            if (Double.isNaN(best[0])) {
                throw new IllegalStateException("Unable to find nearest point on geometry " + this);
            }
            return new NearestPoint(this.pointAtUnchecked(best[0]), best[1]);
        }

        default PointPair closestPoints(LineLike other) {
            Vec3 d1 = this.getDirection();
            Vec3 d2 = other.getDirection();
            ParamRange r1 = this.getRange();
            ParamRange r2 = other.getRange();
            double wx = this.getOrigin().xCoord - other.getOrigin().xCoord;
            double wy = this.getOrigin().yCoord - other.getOrigin().yCoord;
            double wz = this.getOrigin().zCoord - other.getOrigin().zCoord;
            double a = d1.dotProduct(d1);
            double b = d1.dotProduct(d2);
            double c = d2.dotProduct(d2);
            double d = VecMath.dot(d1, wx, wy, wz);
            double e = VecMath.dot(d2, wx, wy, wz);
            double denom = a * c - b * b;

            double[] best = new double[]{Double.NaN, Double.NaN, Double.POSITIVE_INFINITY};
            if (Math.abs(denom) > EPS) {
                testPair(best, r1, r2, d1, d2, wx, wy, wz, (b * e - c * d) / denom, (a * e - b * d) / denom);
            }
            for (double s : r1.getEndpoints()) {
                testPair(best, r1, r2, d1, d2, wx, wy, wz, s, r2.clamp((b * s + e) / c));
            }
            for (double t : r2.getEndpoints()) {
                testPair(best, r1, r2, d1, d2, wx, wy, wz, r1.clamp((b * t - d) / a), t);
            }
            testPair(best, r1, r2, d1, d2, wx, wy, wz, r1.clamp(-d / a), 0.0);
            testPair(best, r1, r2, d1, d2, wx, wy, wz, 0.0, r2.clamp(e / c));
            return Double.isNaN(best[0]) ? null : new PointPair(this.pointAtUnchecked(best[0]), other.pointAtUnchecked(best[1]));
        }
    }

    private static void requireNonZero(Vec3 dir) {
        if (VecMath.isZero(dir)) {
            throw new IllegalArgumentException("Direction should be not zero, actual: " + dir);
        }
    }

    private static void addInRange(DoubleList list, ParamRange range, double value) {
        if (value >= range.getMin() - EPS && value <= range.getMax() + EPS) {
            list.add(value);
        }
    }

    private static boolean strictlyInside(double t, double a, double b) {
        if (!Double.isFinite(t)) {
            return false;
        }
        boolean gtA = !Double.isFinite(a) || t > a + EPS;
        boolean ltB = !Double.isFinite(b) || t < b - EPS;
        return gtA && ltB;
    }

    private static double pickSamplePoint(double a, double b) {
        if (Double.isFinite(a) && Double.isFinite(b)) {
            return a < b - EPS ? (a + b) * 0.5 : Double.NaN;
        }
        if (Double.isFinite(a)) {
            return a + 1.0;
        }
        return Double.isFinite(b) ? b - 1.0 : 0.0;
    }

    private static void evalInterval(
        AxisAlignedBB box,
        ParamRange range,
        double a,
        double b,
        Vec3 origin,
        Vec3 dir,
        DoubleConsumer consumer
    ) {
        a = Math.max(a, range.getMin());
        b = Math.min(b, range.getMax());
        double mid = pickSamplePoint(a, b);
        if (Double.isNaN(mid)) {
            return;
        }
        Vec3 sample = VecMath.fma(origin, mid, dir);
        double quad = 0.0;
        double lin = 0.0;
        for (EnumFacing.Axis axis : EnumFacing.Axis.values()) {
            double sv = VecMath.getAxis(sample, axis);
            double dv = VecMath.getAxis(dir, axis);
            double ov = VecMath.getAxis(origin, axis);
            double minV = VecMath.getMin(box, axis);
            double maxV = VecMath.getMax(box, axis);
            if (sv < minV) {
                quad += dv * dv;
                lin += dv * (ov - minV);
            } else if (sv > maxV) {
                quad += dv * dv;
                lin += dv * (ov - maxV);
            }
        }
        if (Math.abs(quad) <= EPS) {
            consumer.accept(mid);
        } else {
            double opt = -lin / quad;
            if (strictlyInside(opt, a, b)) {
                consumer.accept(opt);
            }
        }
    }

    private static void testPair(
        double[] best,
        ParamRange r1,
        ParamRange r2,
        Vec3 d1,
        Vec3 d2,
        double wx,
        double wy,
        double wz,
        double s,
        double t
    ) {
        s = r1.validate(s);
        t = r2.validate(t);
        if (!Double.isNaN(s) && !Double.isNaN(t)) {
            double dx = wx + d1.xCoord * s - d2.xCoord * t;
            double dy = wy + d1.yCoord * s - d2.yCoord * t;
            double dz = wz + d1.zCoord * s - d2.zCoord * t;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (Double.isNaN(best[0]) || distSq < best[2] - EPS) {
                best[0] = s;
                best[1] = t;
                best[2] = distSq;
            }
        }
    }

    public static final class Line implements LineLike {
        public final Vec3 position;
        public final Vec3 direction;

        public Line(Vec3 position, Vec3 direction) {
            requireNonZero(direction);
            this.position = position;
            this.direction = direction;
        }

        @Override
        public Vec3 getOrigin() {
            return this.position;
        }

        @Override
        public Vec3 getDirection() {
            return this.direction;
        }

        @Override
        public ParamRange getRange() {
            return ParamRange.UNBOUNDED;
        }
    }

    public static final class LineSegment implements LineLike {
        public final Vec3 start;
        public final Vec3 end;

        public LineSegment(Vec3 start, Vec3 end) {
            if (VecMath.isZero(VecMath.sub(end, start))) {
                throw new IllegalArgumentException("Line segment must not have zero length: " + start + " -> " + end);
            }
            this.start = start;
            this.end = end;
        }

        @Override
        public Vec3 getOrigin() {
            return this.start;
        }

        @Override
        public Vec3 getDirection() {
            return VecMath.sub(this.end, this.start);
        }

        @Override
        public ParamRange getRange() {
            return ParamRange.SEGMENT_01;
        }
    }

    public static final class Plane {
        private final Vec3 point;
        private final Vec3 normal;

        public Plane(Vec3 point, Vec3 normal) {
            this.point = point;
            this.normal = VecMath.ensureNormalized(normal);
        }

        public static Plane fromPointAndVectors(Vec3 point, Vec3 u, Vec3 v) {
            Vec3 n = u.crossProduct(v).normalize();
            if (VecMath.isZero(n)) {
                throw new IllegalArgumentException("Points must not be on the same line");
            }
            return new Plane(point, n);
        }

        public Double intersectParam(LineLike line) {
            double d = this.point.dotProduct(this.normal);
            double denom = line.getDirection().dotProduct(this.normal);
            if (approxEquals(denom, 0.0)) {
                return null;
            }
            return (d - line.getOrigin().dotProduct(this.normal)) / denom;
        }

        public Vec3 intersect(LineLike line) {
            Double t = this.intersectParam(line);
            return t == null ? null : line.pointAt(t);
        }
    }

    public static final class Face {
        private final Vec3 from;
        private final Vec3 to;

        public Face(Vec3 a, Vec3 b) {
            this.from = new Vec3(
                Math.min(a.xCoord, b.xCoord),
                Math.min(a.yCoord, b.yCoord),
                Math.min(a.zCoord, b.zCoord)
            );
            this.to = new Vec3(
                Math.max(a.xCoord, b.xCoord),
                Math.max(a.yCoord, b.yCoord),
                Math.max(a.zCoord, b.zCoord)
            );
        }

        public Vec3 getFrom() {
            return this.from;
        }

        public Vec3 getTo() {
            return this.to;
        }

        public Vec3 getDimensions() {
            return new Vec3(
                this.to.xCoord - this.from.xCoord,
                this.to.yCoord - this.from.yCoord,
                this.to.zCoord - this.from.zCoord
            );
        }

        public double getArea() {
            Vec3 dim = this.getDimensions();
            return dim.xCoord * dim.yCoord + dim.yCoord * dim.zCoord + dim.xCoord * dim.zCoord;
        }

        public Face nonEmptyOrNull() {
            return approxEquals(this.getArea(), 0.0) ? null : this;
        }

        public Vec3 getCenter() {
            return VecMath.lerp(this.from, this.to, 0.5);
        }

        public Vec3 randomPoint() {
            ThreadLocalRandom rnd = ThreadLocalRandom.current();
            double x = this.from.xCoord == this.to.xCoord ? this.from.xCoord : rnd.nextDouble(this.from.xCoord, this.to.xCoord);
            double y = this.from.yCoord == this.to.yCoord ? this.from.yCoord : rnd.nextDouble(this.from.yCoord, this.to.yCoord);
            double z = this.from.zCoord == this.to.zCoord ? this.from.zCoord : rnd.nextDouble(this.from.zCoord, this.to.zCoord);
            return new Vec3(x, y, z);
        }

        public Face offset(Vec3i v) {
            return new Face(
                VecMath.add(this.from, v.getX(), v.getY(), v.getZ()),
                VecMath.add(this.to, v.getX(), v.getY(), v.getZ())
            );
        }

        public Face offset(Vec3 v) {
            return new Face(VecMath.add(this.from, v), VecMath.add(this.to, v));
        }

        public Face clampMinY(double minY) {
            return new Face(
                new Vec3(this.from.xCoord, Math.max(this.from.yCoord, minY), this.from.zCoord),
                new Vec3(this.to.xCoord, Math.max(this.to.yCoord, minY), this.to.zCoord)
            );
        }

        public Face clampToBox(AxisAlignedBB box) {
            return new Face(VecMath.clampToBox(box, this.from), VecMath.clampToBox(box, this.to));
        }

        private Vec3[] getAxes() {
            Vec3 dim = this.getDimensions();
            if (approxEquals(dim.xCoord, 0.0)) {
                return new Vec3[]{new Vec3(0.0, dim.yCoord, 0.0), new Vec3(0.0, 0.0, dim.zCoord)};
            }
            if (approxEquals(dim.yCoord, 0.0)) {
                return new Vec3[]{new Vec3(dim.xCoord, 0.0, 0.0), new Vec3(0.0, 0.0, dim.zCoord)};
            }
            if (approxEquals(dim.zCoord, 0.0)) {
                return new Vec3[]{new Vec3(0.0, dim.yCoord, 0.0), new Vec3(dim.xCoord, 0.0, 0.0)};
            }
            throw new IllegalStateException("Face must be axis aligned. dimensions=" + dim);
        }

        public Plane toPlane() {
            Vec3[] axes = this.getAxes();
            return Plane.fromPointAndVectors(this.from, axes[0], axes[1]);
        }

        private List<LineSegment> getEdges() {
            List<LineSegment> edges = new ArrayList<>(4);
            Vec3[] axes = this.getAxes();
            if (!VecMath.isZero(axes[0])) {
                edges.add(new LineSegment(this.from, VecMath.add(this.from, axes[0])));
                edges.add(new LineSegment(this.to, VecMath.sub(this.to, axes[0])));
            }
            if (!VecMath.isZero(axes[1])) {
                edges.add(new LineSegment(this.from, VecMath.add(this.from, axes[1])));
                edges.add(new LineSegment(this.to, VecMath.sub(this.to, axes[1])));
            }
            return edges;
        }

        public Vec3 nearestPointToLine(LineLike line) {
            Vec3[] axes = this.getAxes();
            Plane plane = Plane.fromPointAndVectors(this.from, axes[0], axes[1]);
            List<LineSegment> edges = this.getEdges();
            Vec3 hit = plane.intersect(line);
            Vec3 center = this.getCenter();
            if (hit != null) {
                boolean inside = true;
                for (LineSegment edge : edges) {
                    Vec3 mid = edge.pointAtUnchecked(0.5);
                    Vec3 outward = VecMath.sub(mid, center);
                    if (VecMath.sub(mid, hit).dotProduct(outward) <= 0.0) {
                        inside = false;
                        break;
                    }
                }
                if (edges.isEmpty() || inside) {
                    return hit;
                }
            }

            Vec3 bestPoint = null;
            double bestDistSq = Double.POSITIVE_INFINITY;
            for (LineSegment edge : edges) {
                PointPair pair = edge.closestPoints(line);
                if (pair != null) {
                    double distSq = VecMath.distanceToSqr(pair.first, pair.second);
                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        bestPoint = pair.first;
                    }
                }
            }
            if (bestPoint != null) {
                return bestPoint;
            }
            return hit != null ? hit : center;
        }
    }
}
