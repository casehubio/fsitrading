package io.casehub.fsitrading.app.voice;

import io.casehub.agency.interception.*;
import io.casehub.fsitrading.app.voice.TradingRiskInterceptor.RiskLevel;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class TradingRiskInterceptorTest {

    @Test
    void lowRisk_returnsPassThrough() {
        var interceptor = new TradingRiskInterceptor((intent, ctx) -> RiskLevel.LOW);
        var ctx = context("show-positions");

        var result = interceptor.intercept(ctx);
        assertInstanceOf(InterceptResult.PassThrough.class, result);
    }

    @Test
    void mediumRisk_returnsGateConfirmation() {
        var interceptor = new TradingRiskInterceptor((intent, ctx) -> RiskLevel.MEDIUM);
        var ctx = context("halt-orders");

        var result = interceptor.intercept(ctx);
        assertInstanceOf(InterceptResult.Gate.class, result);
        assertEquals(GateType.CONFIRMATION, ((InterceptResult.Gate) result).type());
    }

    @Test
    void highRisk_returnsGateDualApproval() {
        var interceptor = new TradingRiskInterceptor((intent, ctx) -> RiskLevel.HIGH);
        var ctx = context("trigger-flash-crash-response");

        var result = interceptor.intercept(ctx);
        assertInstanceOf(InterceptResult.Gate.class, result);
        assertEquals(GateType.DUAL_APPROVAL, ((InterceptResult.Gate) result).type());
    }

    @Test
    void priorityIs150() {
        var interceptor = new TradingRiskInterceptor((intent, ctx) -> RiskLevel.LOW);
        assertEquals(150, interceptor.priority());
    }

    @Test
    void nonFsitradingNamespace_returnsPassThrough() {
        var interceptor = new TradingRiskInterceptor((intent, ctx) -> RiskLevel.HIGH);
        var ctx = new InterceptContext("test", "trader-1", List.of("other-app"),
            Map.of("resolvedIntent", "some-intent"));

        var result = interceptor.intercept(ctx);
        assertInstanceOf(InterceptResult.PassThrough.class, result);
    }

    @Test
    void gateConfirmed_bypasses_riskCheck() {
        var interceptor = new TradingRiskInterceptor((intent, ctx) -> RiskLevel.HIGH);
        var metadata    = new java.util.HashMap<String, Object>();
        metadata.put("resolvedIntent", "trigger-flash-crash-response");
        metadata.put("gateConfirmed", Boolean.TRUE);
        var ctx = new InterceptContext("test", "trader-1", List.of("fsitrading"), metadata);

        var result = interceptor.intercept(ctx);
        assertInstanceOf(InterceptResult.PassThrough.class, result);
    }


    private static InterceptContext context(String intentName) {
        return new InterceptContext("test", "trader-1", List.of("fsitrading"),
            Map.of("resolvedIntent", intentName));
    }
}
