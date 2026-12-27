package io.casehub.fsitrading.app.cbr;

import io.casehub.api.spi.routing.AgreementLevel;
import io.casehub.api.spi.routing.ConsensusScope;
import io.casehub.api.spi.routing.EnsembleConsensus;
import io.casehub.api.spi.routing.StepConsensusEntry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnsembleConsensusResponseTest {

    @Test
    void mapsConsensusScopeFromDomain() {
        var consensus = new EnsembleConsensus(ConsensusScope.STEP_LEVEL, List.of(), 0.85, 4, List.of());
        var response = EnsembleConsensusResponse.from(consensus);
        assertEquals("STEP_LEVEL", response.consensusScope());
    }

    @Test
    void mapsConfidenceAndPlanCount() {
        var consensus = new EnsembleConsensus(ConsensusScope.STEP_LEVEL, List.of(), 0.85, 4, List.of());
        var response = EnsembleConsensusResponse.from(consensus);
        assertEquals(0.85, response.ensembleConfidence());
        assertEquals(4, response.inputPlanCount());
    }

    @Test
    void emptyStepsMapsToEmptyArray() {
        var consensus = new EnsembleConsensus(ConsensusScope.OUTCOME_ONLY, List.of(), 0.5, 2, List.of());
        var response = EnsembleConsensusResponse.from(consensus);
        assertTrue(response.steps().isEmpty());
    }

    @Test
    void stepsMapCorrectFields() {
        var step = new StepConsensusEntry("volatility-hedge", "risk-mitigation",
                3, 4, Map.of("agent-a", 2, "agent-b", 1),
                Map.of("SUCCESS", 3), Map.of(),
                List.of("case-1", "case-2"),
                AgreementLevel.CONSENSUS);
        var consensus = new EnsembleConsensus(ConsensusScope.STEP_LEVEL, List.of(step), 0.85, 4, List.of());
        var response = EnsembleConsensusResponse.from(consensus);
        assertEquals(1, response.steps().size());
        var s = response.steps().getFirst();
        assertEquals("volatility-hedge", s.bindingName());
        assertEquals("risk-mitigation", s.capabilityName());
        assertEquals(3, s.occurrenceCount());
        assertEquals(4, s.totalPlans());
        assertEquals("CONSENSUS", s.agreementLevel());
        assertEquals(Map.of("SUCCESS", 3), s.outcomeDistribution());
        assertEquals(Map.of("agent-a", 2, "agent-b", 1), s.workerDistribution());
    }

    @Test
    void outcomeOnlyScope_mapsCorrectly() {
        var consensus = new EnsembleConsensus(ConsensusScope.OUTCOME_ONLY, List.of(), 0.65, 3, List.of());
        var response = EnsembleConsensusResponse.from(consensus);
        assertEquals("OUTCOME_ONLY", response.consensusScope());
    }
}
