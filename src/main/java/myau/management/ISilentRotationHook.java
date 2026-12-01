package myau.management;

public interface ISilentRotationHook {
    void myau$applyDynamicSilentRotation(float yaw, float pitch, float moveYaw, int priority);
}
