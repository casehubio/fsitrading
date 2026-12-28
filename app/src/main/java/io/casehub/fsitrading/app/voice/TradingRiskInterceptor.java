package io.casehub.fsitrading.app.voice;

import io.casehub.agency.interception.*;

import java.util.Map;

public class TradingRiskInterceptor implements AgentInterceptor {

    public enum RiskLevel { LOW, MEDIUM, HIGH }

    @FunctionalInterface
    public interface RiskEvaluator {
        RiskLevel evaluate(String intentName, InterceptContext ctx);
    }

    private final RiskEvaluator evaluator;

    public TradingRiskInterceptor(RiskEvaluator evaluator) {
        this.evaluator = evaluator;
    }

    @Override
    public InterceptResult intercept(InterceptContext ctx) {
        if (!ctx.namespaces().contains(TradingIntentRegistrar.NAMESPACE)) {
            return new InterceptResult.PassThrough();
        }

        var intentName = (String) ctx.metadata().get("resolvedIntent");
        if (intentName == null) {
            return new InterceptResult.PassThrough();
        }

        if (Boolean.TRUE.equals(ctx.metadata().get("gateConfirmed"))) {
            return new InterceptResult.PassThrough();
        }

        return switch (evaluator.evaluate(intentName, ctx)) {
            case LOW -> new InterceptResult.PassThrough();
            case MEDIUM -> new InterceptResult.Gate(
                GateType.CONFIRMATION,
                "Medium-risk operation: " + intentName + ". Confirm to proceed.",
                Map.of("intent", intentName, "riskLevel", "MEDIUM"));
            case HIGH -> new InterceptResult.Gate(
                GateType.DUAL_APPROVAL,
                "High-risk operation: " + intentName + ". Requires dual approval.",
                Map.of("intent", intentName, "riskLevel", "HIGH"));
        };
    }

    @Override
    public int priority() {
        return 150;
    }
}
