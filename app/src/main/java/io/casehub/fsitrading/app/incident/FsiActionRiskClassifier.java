package io.casehub.fsitrading.app.incident;

import io.casehub.api.spi.ActionRiskClassifier;
import io.casehub.api.spi.ClassificationContext;
import io.casehub.api.spi.QuorumConfig;
import io.casehub.api.spi.RiskDecision;
import io.casehub.api.spi.routing.StaticSetStrategy;
import io.casehub.worker.api.PlannedAction;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;

@ApplicationScoped
public class FsiActionRiskClassifier implements ActionRiskClassifier {

    static final double PORTFOLIO_THRESHOLD  = 0.25;
    static final double NOTIONAL_THRESHOLD   = 1_000_000.0;
    static final double VOLATILITY_THRESHOLD = 2.0;

    private static final RiskDecision AUTONOMOUS = new RiskDecision.Autonomous();

    @Override
    public RiskDecision classify(PlannedAction action, ClassificationContext context) {
        String actionType = action.actionType();

        if ("new-position".equals(actionType)) {
            return AUTONOMOUS;
        }

        if ("counterparty-close".equals(actionType) || "full-liquidation".equals(actionType)) {
            return dualGate("Action type '" + actionType + "' requires dual approval");
        }

        double ratio = extractDouble(action, "portfolioRatio");
        if (ratio > PORTFOLIO_THRESHOLD) {
            return dualGate("Close > 25% portfolio: " + String.format("%.1f%%", ratio * 100));
        }

        double notional = extractDouble(action, "notionalValue");
        if (notional > NOTIONAL_THRESHOLD) {
            return singleGate("Notional > $1M: " + String.format("$%.0f", notional));
        }

        double sigma = extractDouble(action, "volatilitySigma");
        if (sigma > VOLATILITY_THRESHOLD) {
            return singleGate("Volatility > 2σ: " + String.format("%.2fσ", sigma));
        }

        return AUTONOMOUS;
    }

    private RiskDecision.GateRequired singleGate(String reason) {
        return new RiskDecision.GateRequired(reason, false,
                StaticSetStrategy.of("fsi-oncall"),
                Duration.ofMinutes(15), "fsitrading", null, null);
    }

    private RiskDecision.GateRequired dualGate(String reason) {
        return new RiskDecision.GateRequired(reason, false,
                StaticSetStrategy.of("risk-officer", "portfolio-manager"),
                Duration.ofMinutes(30), "fsitrading", null,
                QuorumConfig.unanimous(2));
    }

    private static double extractDouble(PlannedAction action, String key) {
        Object val = action.parameters().get(key);
        if (val instanceof Number n) return n.doubleValue();
        return 0.0;
    }
}
