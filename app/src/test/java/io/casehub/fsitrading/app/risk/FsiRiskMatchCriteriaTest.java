package io.casehub.fsitrading.app.risk;

import io.casehub.worker.api.PlannedAction;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FsiRiskMatchCriteriaTest {

    @Test
    void actionTypeOnly_matches() {
        var criteria = new FsiRiskMatchCriteria("full-liquidation", null, null, null);
        var action = PlannedAction.of("Liquidate", "full-liquidation", Map.of());
        assertTrue(criteria.matches(action));
    }

    @Test
    void actionTypeOnly_doesNotMatch() {
        var criteria = new FsiRiskMatchCriteria("full-liquidation", null, null, null);
        var action = PlannedAction.of("Close", "close-position", Map.of());
        assertFalse(criteria.matches(action));
    }

    @Test
    void portfolioRatioOnly_matchesAbove() {
        var criteria = new FsiRiskMatchCriteria(null, 0.15, null, null);
        var action = PlannedAction.of("Close", "close-position",
                                       Map.of("portfolioRatio", 0.20));
        assertTrue(criteria.matches(action));
    }

    @Test
    void portfolioRatioOnly_doesNotMatchAtBoundary() {
        var criteria = new FsiRiskMatchCriteria(null, 0.15, null, null);
        var action = PlannedAction.of("Close", "close-position",
                                       Map.of("portfolioRatio", 0.15));
        assertFalse(criteria.matches(action));
    }

    @Test
    void notionalOnly_matchesAbove() {
        var criteria = new FsiRiskMatchCriteria(null, null, 500_000.0, null);
        var action = PlannedAction.of("Close", "close-position",
                                       Map.of("notionalValue", 1_000_000.0));
        assertTrue(criteria.matches(action));
    }

    @Test
    void volatilityOnly_matchesAbove() {
        var criteria = new FsiRiskMatchCriteria(null, null, null, 1.5);
        var action = PlannedAction.of("Close", "close-position",
                                       Map.of("volatilitySigma", 2.5));
        assertTrue(criteria.matches(action));
    }

    @Test
    void allCriteriaSet_allSatisfied_matches() {
        var criteria = new FsiRiskMatchCriteria("close-position", 0.10, 500_000.0, 1.5);
        var action = PlannedAction.of("Close", "close-position",
                                       Map.of("portfolioRatio", 0.20,
                                              "notionalValue", 1_000_000.0,
                                              "volatilitySigma", 2.5));
        assertTrue(criteria.matches(action));
    }

    @Test
    void allCriteriaSet_oneFails_doesNotMatch() {
        var criteria = new FsiRiskMatchCriteria("close-position", 0.10, 500_000.0, 1.5);
        var action = PlannedAction.of("Close", "close-position",
                                       Map.of("portfolioRatio", 0.20,
                                              "notionalValue", 100_000.0,
                                              "volatilitySigma", 2.5));
        assertFalse(criteria.matches(action));
    }

    @Test
    void noCriteriaSet_matchesEverything() {
        var criteria = new FsiRiskMatchCriteria(null, null, null, null);
        var action = PlannedAction.of("Anything", "whatever", Map.of());
        assertTrue(criteria.matches(action));
    }

    @Test
    void portfolioRatioAndNotional_bothMustMatch() {
        var criteria = new FsiRiskMatchCriteria(null, 0.10, 500_000.0, null);
        var action = PlannedAction.of("Close", "close-position",
                                       Map.of("portfolioRatio", 0.20,
                                              "notionalValue", 100_000.0));
        assertFalse(criteria.matches(action));
    }

    @Test
    void boundaryPlusEpsilon_matches() {
        var criteria = new FsiRiskMatchCriteria(null, 0.15, null, null);
        var action = PlannedAction.of("Close", "close-position",
                                       Map.of("portfolioRatio", 0.150001));
        assertTrue(criteria.matches(action));
    }
}
