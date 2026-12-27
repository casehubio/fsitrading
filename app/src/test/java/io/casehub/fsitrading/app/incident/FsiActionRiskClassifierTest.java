package io.casehub.fsitrading.app.incident;

import io.casehub.api.spi.ClassificationContext;
import io.casehub.api.spi.RiskDecision;
import io.casehub.worker.api.PlannedAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class FsiActionRiskClassifierTest {

    private FsiActionRiskClassifier classifier;
    private ClassificationContext   ctx;

    @BeforeEach
    void setUp() {
        classifier = new FsiActionRiskClassifier();
        ctx        = new ClassificationContext("worker-1", UUID.randomUUID(),
                                               "default", "overnight-incident", "trading", "respond");
    }

    // --- Tier 0: Autonomous ---

    @Test
    void newPosition_autonomous() {
        var action = PlannedAction.of("Open hedge position", "new-position",
                                      Map.of("portfolioRatio", 0.05));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void newPosition_autonomous_evenHighNotional() {
        var action = PlannedAction.of("Open large position", "new-position",
                                      Map.of("notionalValue", 5_000_000.0));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void closeSmallPosition_autonomous() {
        var action = PlannedAction.of("Close 5% of AAPL position", "close-position",
                                      Map.of("portfolioRatio", 0.05));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void closeBelowAllThresholds_autonomous() {
        var action = PlannedAction.of("Close small position", "close-position",
                                      Map.of("notionalValue", 500_000.0,
                                             "volatilitySigma", 1.5,
                                             "portfolioRatio", 0.10));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void unknownActionType_noParams_autonomous() {
        var action = PlannedAction.of("Some other action", "other", Map.of());
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    // --- Tier 0: Boundary ---

    @Test
    void closeNotionalExactlyOneMillion_autonomous() {
        var action = PlannedAction.of("Close at boundary", "close-position",
                                      Map.of("notionalValue", 1_000_000.0,
                                             "portfolioRatio", 0.10));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void closeVolatilityExactlyTwoSigma_autonomous() {
        var action = PlannedAction.of("Close at sigma boundary", "close-position",
                                      Map.of("volatilitySigma", 2.0,
                                             "portfolioRatio", 0.10));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void closeBoundaryPosition_25percent_autonomous() {
        var action = PlannedAction.of("Close exactly 25%", "close-position",
                                      Map.of("portfolioRatio", 0.25));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    // --- Tier 1: Single-approver gate ---

    @Test
    void closeHighNotional_singleApproverGate() {
        var action = PlannedAction.of("Close large position", "close-position",
                                      Map.of("notionalValue", 2_000_000.0,
                                             "portfolioRatio", 0.10));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                                    classifier.classify(action, ctx));
        assertNull(gate.quorum());
    }

    @Test
    void closeNotionalJustAboveOneMillion_singleGate() {
        var action = PlannedAction.of("Close just above boundary", "close-position",
                                      Map.of("notionalValue", 1_000_000.01,
                                             "portfolioRatio", 0.10));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                                    classifier.classify(action, ctx));
        assertNull(gate.quorum());
    }

    @Test
    void closeHighVolatility_singleApproverGate() {
        var action = PlannedAction.of("Close volatile position", "close-position",
                                      Map.of("volatilitySigma", 2.5,
                                             "portfolioRatio", 0.10));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                                    classifier.classify(action, ctx));
        assertNull(gate.quorum());
    }

    @Test
    void closeVolatilityJustAboveTwoSigma_singleGate() {
        var action = PlannedAction.of("Close at sigma boundary+", "close-position",
                                      Map.of("volatilitySigma", 2.01,
                                             "portfolioRatio", 0.10));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                                    classifier.classify(action, ctx));
        assertNull(gate.quorum());
    }

    // --- Tier 2: Dual-approver gate ---

    @Test
    void closeLargePortfolio_dualApproverGate() {
        var action = PlannedAction.of("Close 30% of portfolio", "close-position",
                                      Map.of("portfolioRatio", 0.30));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                                    classifier.classify(action, ctx));
        assertNotNull(gate.quorum());
        assertEquals(2, gate.quorum().instances());
        assertEquals(2, gate.quorum().required());
    }

    @Test
    void closeJustOver25percent_dualGate() {
        var action = PlannedAction.of("Close 25.1%", "close-position",
                                      Map.of("portfolioRatio", 0.251));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                                    classifier.classify(action, ctx));
        assertNotNull(gate.quorum());
    }

    @Test
    void fullLiquidation_dualApproverGate() {
        var action = PlannedAction.of("Full liquidation", "full-liquidation",
                                      Map.of("portfolioRatio", 1.0));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                                    classifier.classify(action, ctx));
        assertNotNull(gate.quorum());
        assertEquals(2, gate.quorum().instances());
        assertEquals(2, gate.quorum().required());
    }

    @Test
    void counterpartyClose_dualApproverGate() {
        var action = PlannedAction.of("Close counterparty exposure", "counterparty-close",
                                      Map.of("portfolioRatio", 0.02));
        var gate = assertInstanceOf(RiskDecision.GateRequired.class,
                                    classifier.classify(action, ctx));
        assertNotNull(gate.quorum());
        assertEquals(2, gate.quorum().instances());
        assertEquals(2, gate.quorum().required());
    }

    // --- Robustness ---

    @Test
    void missingNotionalValue_treatedAsZero() {
        var action = PlannedAction.of("Close position", "close-position",
                                      Map.of("portfolioRatio", 0.10));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void missingVolatilitySigma_treatedAsZero() {
        var action = PlannedAction.of("Close position", "close-position",
                                      Map.of("notionalValue", 500_000.0,
                                             "portfolioRatio", 0.10));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void nonNumericNotionalValue_treatedAsZero() {
        var action = PlannedAction.of("Close position", "close-position",
                                      Map.of("notionalValue", "1000000",
                                             "portfolioRatio", 0.10));
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }

    @Test
    void missingAllParams_autonomous() {
        var action = PlannedAction.of("Close positions", "close-position", Map.of());
        assertInstanceOf(RiskDecision.Autonomous.class, classifier.classify(action, ctx));
    }
}
