package io.casehub.fsitrading.app.risk;

import io.casehub.api.spi.ClassificationContext;
import io.casehub.api.spi.RiskClassifier;
import io.casehub.api.spi.RiskDecision;
import io.casehub.fsitrading.app.incident.FsiActionRiskClassifier;
import io.casehub.worker.api.PlannedAction;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class FsiRiskPolicyCompositeClassifierTest {

    @Test
    void allAutonomous_returnsAutonomous() {
        var composite = createComposite("risk-policies/test-global.yaml");
        var action = PlannedAction.of("Small trade", "new-position",
                Map.of("notionalValue", 100.0));
        assertInstanceOf(RiskDecision.Autonomous.class, composite.classify(action, testContext()));
    }

    @Test
    void javaGateOnly_returnsThatGate() {
        var composite = createComposite("risk-policies/test-global.yaml");
        var action = PlannedAction.of("High notional", "close-position",
                Map.of("notionalValue", 2_000_000.0, "portfolioRatio", 0.10));
        assertInstanceOf(RiskDecision.GateRequired.class,
                composite.classify(action, testContext()));
    }

    @Test
    void javaSingleGate_yamlDualGate_dualGateWins() {
        var composite = createComposite("risk-policies/test-global.yaml");
        var action = PlannedAction.of("Very large trade", "close-position",
                Map.of("notionalValue", 6_000_000.0, "portfolioRatio", 0.10));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                composite.classify(action, testContext()));
        assertNotNull(gate.quorum(), "YAML dual gate should win over Java single gate");
    }

    @Test
    void yamlGateOnly_returnsYamlGate() {
        var composite = createComposite("risk-policies/test-global.yaml");
        var action = PlannedAction.of("Huge trade below Java thresholds", "close-position",
                Map.of("notionalValue", 6_000_000.0,
                       "volatilitySigma", 1.0,
                       "portfolioRatio", 0.05));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                composite.classify(action, testContext()));
        assertNotNull(gate.quorum());
    }

    @Test
    void singleNonAutonomous_returnedDirectly_noResolution() {
        var composite = createComposite();
        var action = PlannedAction.of("High notional", "close-position",
                Map.of("notionalValue", 2_000_000.0, "portfolioRatio", 0.10));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                composite.classify(action, testContext()));
        assertNull(gate.quorum());
    }

    @Test
    void compositeHasRiskClassifierAnnotation() {
        assertNotNull(FsiRiskPolicyCompositeClassifier.class.getAnnotation(RiskClassifier.class));
    }

    @Test
    void javaClassifierLacksRiskClassifierAnnotation() {
        assertNull(FsiActionRiskClassifier.class.getAnnotation(RiskClassifier.class));
    }

    private FsiRiskPolicyCompositeClassifier createComposite(String... yamlPaths) {
        return new FsiRiskPolicyCompositeClassifier(
                new FsiActionRiskClassifier(),
                new FsiRiskPolicyRegistry(yamlPaths));
    }

    private ClassificationContext testContext() {
        return new ClassificationContext("worker-1", UUID.randomUUID(),
                "default", "incident", "trading", "respond");
    }
}
