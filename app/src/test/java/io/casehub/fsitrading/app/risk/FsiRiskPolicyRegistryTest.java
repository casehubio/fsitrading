package io.casehub.fsitrading.app.risk;

import io.casehub.agency.deliberation.normative.NormDecision;
import io.casehub.agency.deliberation.normative.NormSpecificity;
import io.casehub.api.spi.ClassificationContext;
import io.casehub.api.spi.RiskDecision;
import io.casehub.worker.api.PlannedAction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FsiRiskPolicyRegistryTest {

    @Test
    void loadsPoliciesFromClasspath() {
        var registry = createRegistry("risk-policies/test-global.yaml");
        assertFalse(registry.policies().isEmpty());
    }

    @Test
    void evaluateReturnsEmptyWhenNoMatch() {
        var registry = createRegistry("risk-policies/test-global.yaml");
        var action = PlannedAction.of("Small trade", "close-position",
                Map.of("notionalValue", 100_000.0));
        assertTrue(registry.evaluate(action, testContext()).isEmpty());
    }

    @Test
    void evaluateReturnsNormDecisionWhenRuleMatches() {
        var registry = createRegistry("risk-policies/test-global.yaml");
        var action = PlannedAction.of("Large trade", "close-position",
                Map.of("notionalValue", 10_000_000.0));
        List<NormDecision<RiskDecision>> decisions = registry.evaluate(action, testContext());
        assertEquals(1, decisions.size());
    }

    @Test
    void normDecisionHasCorrectSourceAndSpecificity() {
        var registry = createRegistry("risk-policies/test-global.yaml");
        var action = PlannedAction.of("Large trade", "close-position",
                Map.of("notionalValue", 10_000_000.0));
        var decision = registry.evaluate(action, testContext()).getFirst();
        assertEquals("test-global-policy", decision.source());
        assertEquals(NormSpecificity.UNIVERSAL, decision.specificity());
        assertNotNull(decision.establishedAt());
    }

    @Test
    void normDecisionWrapsCorrectRiskDecision() {
        var registry = createRegistry("risk-policies/test-global.yaml");
        var action = PlannedAction.of("Large trade", "close-position",
                Map.of("notionalValue", 10_000_000.0));
        var decision = registry.evaluate(action, testContext()).getFirst();
        var gate = (RiskDecision.GateRequired) decision.decision();
        assertNotNull(gate.quorum());
        assertEquals(2, gate.quorum().instances());
    }

    @Test
    void emptyRegistryReturnsEmptyEvaluation() {
        var registry = createRegistry();
        var action = PlannedAction.of("Any trade", "close-position",
                Map.of("notionalValue", 10_000_000.0));
        assertTrue(registry.evaluate(action, testContext()).isEmpty());
    }

    private FsiRiskPolicyRegistry createRegistry(String... yamlPaths) {
        return new FsiRiskPolicyRegistry(yamlPaths);
    }

    private ClassificationContext testContext() {
        return new ClassificationContext("worker-1", UUID.randomUUID(),
                "default", "incident", "trading", "respond");
    }
}
