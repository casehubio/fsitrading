package io.casehub.fsitrading.app.risk;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.casehub.worker.api.PlannedAction;
import org.jspecify.annotations.Nullable;

public record FsiRiskMatchCriteria(
        @JsonProperty("action-type") @Nullable String actionType,
        @JsonProperty("portfolio-ratio-above") @Nullable Double portfolioRatioAbove,
        @JsonProperty("notional-above") @Nullable Double notionalAbove,
        @JsonProperty("volatility-sigma-above") @Nullable Double volatilitySigmaAbove) {

    public boolean matches(PlannedAction action) {
        if (actionType != null && !actionType.equals(action.actionType())) return false;
        if (portfolioRatioAbove != null && extractDouble(action, "portfolioRatio") <= portfolioRatioAbove) return false;
        if (notionalAbove != null && extractDouble(action, "notionalValue") <= notionalAbove) return false;
        if (volatilitySigmaAbove != null && extractDouble(action, "volatilitySigma") <= volatilitySigmaAbove) return false;
        return true;
    }

    private static double extractDouble(PlannedAction action, String key) {
        Object val = action.parameters().get(key);
        if (val instanceof Number n) return n.doubleValue();
        return 0.0;
    }
}
