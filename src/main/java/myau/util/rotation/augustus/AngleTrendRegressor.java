package myau.util.rotation.augustus;

import myau.util.rotation.augustus.math.DoubleSampleWindow;
import myau.util.rotation.augustus.math.McGeometryHelper;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

public final class AngleTrendRegressor {
    private AngleTrendRegressor() {
    }

    public static AnglePredictionSample[] predictAngleBounds(
        TargetTrajectoryPredictor predictor,
        EntityPlayerSP player,
        EntityLivingBase entity,
        int reactionTick,
        int targetTick,
        int windowSize,
        double padding,
        int boundIndex
    ) {
        DoubleSampleWindow window = new DoubleSampleWindow(windowSize);
        int startTick = reactionTick - windowSize + 1;
        double cumulative = 0.0;
        double prevAngle = 0.0;
        double baseAngle = 0.0;

        for (int tick = startTick; tick <= reactionTick; tick++) {
            Vec3 playerPos = predictor.getPredictedEntityPosition(player, reactionTick, tick);
            AxisAlignedBB targetBox = EntityBoundsUtil.getEntityBoundingBoxAt(
                entity,
                predictor.getPredictedEntityPosition(entity, reactionTick, tick),
                true
            );
            double angle = MathHelper.wrapAngleTo180_double(HitboxAngleUtil.getYawRange(playerPos, targetBox)[boundIndex]);
            if (tick == startTick) {
                prevAngle = angle;
                baseAngle = angle;
                window.add(0.0);
            } else {
                double delta = EntityBoundsUtil.getShortestSignedAngleDelta(prevAngle, angle);
                if (McGeometryHelper.isVecInside(targetBox, playerPos.xCoord, (targetBox.minY + targetBox.maxY) / 2.0, playerPos.zCoord)
                    || Math.abs(delta) > 90.0) {
                    break;
                }
                cumulative += delta;
                prevAngle = angle;
                window.add(cumulative);
            }
        }

        int horizon = targetTick - startTick;
        if (window.getSamples().size() < 2) {
            return null;
        }
        double[] reg = window.linearRegression();
        double absSlope = Math.abs(reg[0]);
        double absIntercept = Math.abs(reg[1]);
        return new AnglePredictionSample[]{
            new AnglePredictionSample(absSlope, absIntercept, MathHelper.wrapAngleTo180_double(absSlope * (double) horizon + absIntercept + baseAngle), baseAngle, horizon),
            new AnglePredictionSample(-absSlope, -absIntercept, MathHelper.wrapAngleTo180_double(-absSlope * (double) horizon - absIntercept + baseAngle), baseAngle, horizon)
        };
    }
}
