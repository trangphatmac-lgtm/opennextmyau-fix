package myau.util.rotation.augustus.unoise3;

@FunctionalInterface
public interface MouseSimulationStepCallback {
    void onStep(int substepIndex, double totalNoisyX, double totalNoisyY);
}
