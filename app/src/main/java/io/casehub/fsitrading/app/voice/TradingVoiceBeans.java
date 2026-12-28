package io.casehub.fsitrading.app.voice;

import io.casehub.agency.interception.AgentInterceptor;
import io.casehub.agency.interception.InterceptorChain;
import io.casehub.agency.interception.standard.ReflexInterceptor;
import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;

import java.util.stream.StreamSupport;

@ApplicationScoped
public class TradingVoiceBeans {

    @Produces
    @ApplicationScoped
    InterceptorChain interceptorChain(Instance<AgentInterceptor> interceptors) {
        var list = StreamSupport.stream(interceptors.spliterator(), false)
                .map(i -> (AgentInterceptor) i)
                .toList();
        return InterceptorChain.of(list);
    }

    @Produces
    @ApplicationScoped
    ReflexInterceptor reflexInterceptor(IntentNormaliser normaliser, ToolMappingRegistry toolRegistry) {
        return new ReflexInterceptor(normaliser, toolRegistry);
    }

    @Produces
    @ApplicationScoped
    TradingRiskInterceptor tradingRiskInterceptor() {
        return new TradingRiskInterceptor((intentName, ctx) -> {
            if (intentName.startsWith("trigger-")) {
                return TradingRiskInterceptor.RiskLevel.HIGH;
            }
            return switch (intentName) {
                case "approve-order", "halt-orders", "resume-trading" -> TradingRiskInterceptor.RiskLevel.MEDIUM;
                default -> TradingRiskInterceptor.RiskLevel.LOW;
            };
        });
    }
}
