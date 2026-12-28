package io.casehub.fsitrading.app.voice;

import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.IntentRegistry;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class TradingIntentRegistrar {

    static final String NAMESPACE = "fsitrading";

    static final List<IntentDefinition> PLAYBOOK_INTENTS = List.of(
            new IntentDefinition("trigger-flash-crash-response",
                                 "casehub:step-file", Map.of("file", "playbooks/flash-crash-response.yaml"),
                                 Set.of("handle the flash crash", "execute flash crash protocol", "run flash crash playbook")),
            new IntentDefinition("trigger-market-regime-shift",
                                 "casehub:step-file", Map.of("file", "playbooks/market-regime-shift.yaml"),
                                 Set.of("market regime shift", "regime change detected", "switch to regime playbook")),
            new IntentDefinition("trigger-risk-escalation",
                                 "casehub:step-file", Map.of("file", "playbooks/risk-escalation.yaml"),
                                 Set.of("escalate risk", "risk limit breach", "run risk escalation")),
            new IntentDefinition("trigger-overnight-incident",
                                 "casehub:step-file", Map.of("file", "playbooks/overnight-incident.yaml"),
                                 Set.of("overnight incident", "handle overnight gap", "run overnight playbook")),
            new IntentDefinition("trigger-strategy-evaluation-cycle",
                                 "casehub:step-file", Map.of("file", "playbooks/strategy-evaluation-cycle.yaml"),
                                 Set.of("evaluate strategies", "strategy evaluation", "run strategy cycle"))
                                                                  );

    static final List<IntentDefinition> OPERATION_INTENTS = List.of(
            new IntentDefinition("approve-order",
                                 "fsitrading:approve-order", Map.of(),
                                 Set.of("approve order", "approve the order", "approve pending order")),
            new IntentDefinition("show-positions",
                                 "fsitrading:show-positions", Map.of(),
                                 Set.of("show positions", "show my positions", "what are my positions")),
            new IntentDefinition("halt-orders",
                                 "fsitrading:halt-orders", Map.of(),
                                 Set.of("halt orders", "halt new orders", "stop taking orders")),
            new IntentDefinition("resume-trading",
                                 "fsitrading:resume-trading", Map.of(),
                                 Set.of("resume trading", "start taking orders again", "resume order flow")),
            new IntentDefinition("check-risk-level",
                                 "fsitrading:check-risk-level", Map.of(),
                                 Set.of("check risk level", "what's the risk level", "risk status"))
                                                                   );

    private final IntentRegistry      intentRegistry;
    private final ToolMappingRegistry toolMappingRegistry;

    @Inject
    public TradingIntentRegistrar(IntentRegistry intentRegistry,
                                  ToolMappingRegistry toolMappingRegistry) {
        this.intentRegistry      = intentRegistry;
        this.toolMappingRegistry = toolMappingRegistry;
    }

    void onStart(@Observes StartupEvent event) {
        registerAll();
    }

    public void registerAll() {
        for (var def : PLAYBOOK_INTENTS) {register(def);}
        for (var def : OPERATION_INTENTS) {register(def);}
    }

    private void register(IntentDefinition def) {
        intentRegistry.register(new AtomicIntent(def.name(), NAMESPACE, def.variations()));
        toolMappingRegistry.register(new ToolMapping(def.name(), NAMESPACE,
                                                     def.toolName(), def.fieldMappings()));
    }

    record IntentDefinition(
            String name,
            String toolName,
            Map<String, String> fieldMappings,
            Set<String> variations
    ) {}
}
