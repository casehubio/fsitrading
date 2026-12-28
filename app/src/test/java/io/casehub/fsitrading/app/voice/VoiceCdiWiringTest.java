package io.casehub.fsitrading.app.voice;

import io.casehub.agency.interception.InterceptContext;
import io.casehub.agency.interception.InterceptResult;
import io.casehub.agency.interception.InterceptorChain;
import io.casehub.agency.interception.standard.IntentExecutionInterceptor;
import io.casehub.agency.interception.standard.IntentResolutionInterceptor;
import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.IntentRegistry;
import io.casehub.platform.api.nlp.IntentResolution;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.ToolMapping;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class VoiceCdiWiringTest {

    private final List<AtomicIntent> registeredIntents = new ArrayList<>();
    private final List<ToolMapping> registeredMappings = new ArrayList<>();

    private final IntentRegistry intentRegistry = new IntentRegistry() {
        @Override public void register(AtomicIntent intent) { registeredIntents.add(intent); }
        @Override public Optional<AtomicIntent> resolve(String name, String namespace) { return Optional.empty(); }
        @Override public Set<AtomicIntent> allIntents(String namespace) { return Set.of(); }
    };

    private final ToolMappingRegistry toolRegistry = new ToolMappingRegistry() {
        @Override public void register(ToolMapping mapping) { registeredMappings.add(mapping); }
        @Override public Optional<ToolMapping> resolve(String intentName, String namespace) { return Optional.empty(); }
        @Override public Set<ToolMapping> allMappings(String namespace) { return Set.of(); }
    };

    private final IntentNormaliser noOpNormaliser = (text, namespace) -> new IntentResolution.Unresolved(text);

    private TradingVoiceBeans beans;

    @BeforeEach
    void setUp() {
        beans = new TradingVoiceBeans();
    }

    @Test
    void interceptorChainContainsAllThreeInterceptors() {
        var resolution = beans.resolutionInterceptor(noOpNormaliser);
        var execution = beans.executionInterceptor(toolRegistry);
        var risk = beans.tradingRiskInterceptor();
        var chain = InterceptorChain.of(List.of(resolution, risk, execution));
        assertNotNull(chain);
        assertTrue(resolution instanceof IntentResolutionInterceptor);
        assertTrue(execution instanceof IntentExecutionInterceptor);
        assertTrue(risk instanceof TradingRiskInterceptor);
    }

    @Test
    void resolutionInterceptorHasPriority100() {
        assertEquals(100, beans.resolutionInterceptor(noOpNormaliser).priority());
    }

    @Test
    void executionInterceptorHasPriority200() {
        assertEquals(200, beans.executionInterceptor(toolRegistry).priority());
    }

    @Test
    void tradingRiskInterceptorHasPriority150() {
        assertEquals(150, beans.tradingRiskInterceptor().priority());
    }

    @Test
    void riskInterceptorClassifiesPlaybookTriggersAsHigh() {
        var risk = beans.tradingRiskInterceptor();
        var ctx = new InterceptContext("test", "trader-1", List.of("fsitrading"),
                Map.of("resolvedIntent", "trigger-flash-crash-response"));
        assertInstanceOf(InterceptResult.Gate.class, risk.intercept(ctx));
    }

    @Test
    void riskInterceptorClassifiesReadOpsAsLow() {
        var risk = beans.tradingRiskInterceptor();
        var ctx = new InterceptContext("test", "trader-1", List.of("fsitrading"),
                Map.of("resolvedIntent", "show-positions"));
        assertInstanceOf(InterceptResult.PassThrough.class, risk.intercept(ctx));
    }

    @Test
    void riskInterceptorClassifiesOrderOpsAsMedium() {
        var risk = beans.tradingRiskInterceptor();
        var ctx = new InterceptContext("test", "trader-1", List.of("fsitrading"),
                Map.of("resolvedIntent", "halt-orders"));
        assertInstanceOf(InterceptResult.Gate.class, risk.intercept(ctx));
    }

    @Test
    void intentRegistrarRegistersAllTenIntents() {
        var registrar = new TradingIntentRegistrar(intentRegistry, toolRegistry);
        registrar.registerAll();
        assertEquals(10, registeredIntents.size());
        assertEquals(10, registeredMappings.size());
    }

    @Test
    void tradingPlaybookMetadataProviderReturnsFivePlaybooks() {
        assertEquals(5, new TradingPlaybookMetadataProvider().availablePlaybooks().size());
    }

    @Test
    void allFiveBriefingProvidersInstantiable() {
        assertDoesNotThrow(() -> new FlashCrashBriefingProvider());
        assertDoesNotThrow(() -> new OvernightGapBriefingProvider());
        assertDoesNotThrow(() -> new RiskLimitBriefingProvider());
        assertDoesNotThrow(() -> new SlaBreachBriefingProvider());
        assertDoesNotThrow(() -> new RegimeShiftBriefingProvider());
    }
}
