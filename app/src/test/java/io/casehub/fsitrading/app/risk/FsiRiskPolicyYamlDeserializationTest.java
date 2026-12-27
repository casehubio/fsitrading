package io.casehub.fsitrading.app.risk;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import io.casehub.agency.deliberation.normative.NormSpecificity;
import io.casehub.api.spi.RiskDecision;
import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class FsiRiskPolicyYamlDeserializationTest {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    @Test
    void globalYaml_deserializesWithUniversalScope() throws Exception {
        var policy = loadPolicy("risk-policies/test-global.yaml");
        assertEquals(NormSpecificity.UNIVERSAL, policy.scope());
        assertEquals("test-global-policy", policy.source());
        assertFalse(policy.rules().isEmpty());
    }

    @Test
    void decisionWithQuorum_deserializesCorrectly() throws Exception {
        var policy = loadPolicy("risk-policies/test-global.yaml");
        var decision = policy.rules().getFirst().decision();
        assertNotNull(decision.quorum());
        assertEquals(2, decision.quorum().instances());
        assertEquals(2, decision.quorum().required());
    }

    @Test
    void decisionMapsToGateRequiredWithQuorum() throws Exception {
        var policy = loadPolicy("risk-policies/test-global.yaml");
        var riskDecision = policy.rules().getFirst().decision().toRiskDecision();
        var gate = assertInstanceOf(RiskDecision.GateRequired.class, riskDecision);
        assertNotNull(gate.quorum());
        assertEquals(2, gate.quorum().instances());
        assertEquals(2, gate.quorum().required());
        assertNotNull(gate.candidateGroups());
    }

    @Test
    void matchCriteria_deserializesNotionalAbove() throws Exception {
        var policy = loadPolicy("risk-policies/test-global.yaml");
        var match = policy.rules().getFirst().match();
        assertNotNull(match.notionalAbove());
        assertEquals(5_000_000.0, match.notionalAbove());
        assertNull(match.actionType());
        assertNull(match.portfolioRatioAbove());
        assertNull(match.volatilitySigmaAbove());
    }

    @Test
    void decisionExpiresIn_deserializesToDuration() throws Exception {
        var policy = loadPolicy("risk-policies/test-global.yaml");
        var riskDecision = policy.rules().getFirst().decision().toRiskDecision();
        var gate = assertInstanceOf(RiskDecision.GateRequired.class, riskDecision);
        assertNotNull(gate.expiresIn());
        assertEquals(30, gate.expiresIn().toMinutes());
    }

    @Test
    void autonomousDecision_mapsCorrectly() {
        var spec = new FsiRiskDecisionSpec("autonomous", null, null, null, null);
        assertInstanceOf(RiskDecision.Autonomous.class, spec.toRiskDecision());
    }

    @Test
    void gateWithoutQuorum_mapsWithNullQuorum() {
        var spec = new FsiRiskDecisionSpec("gate-required", "test reason",
                java.util.List.of("test-group"), "PT15M", null);
        var gate = assertInstanceOf(RiskDecision.GateRequired.class, spec.toRiskDecision());
        assertNull(gate.quorum());
        assertEquals("test reason", gate.reason());
    }

    private FsiRiskPolicy loadPolicy(String classpath) throws Exception {
        try (InputStream is = getClass().getClassLoader().getResourceAsStream(classpath)) {
            assertNotNull(is, "Test resource not found: " + classpath);
            return YAML.readValue(is, FsiRiskPolicy.class);
        }
    }
}
