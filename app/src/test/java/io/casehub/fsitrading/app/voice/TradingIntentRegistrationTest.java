package io.casehub.fsitrading.app.voice;

import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.IntentRegistry;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class TradingIntentRegistrationTest {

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

    @BeforeEach
    void setUp() {
        new TradingIntentRegistrar(intentRegistry, toolRegistry).registerAll();
    }

    @Test
    void allTenIntentsRegisteredUnderFsitradingNamespace() {
        assertEquals(10, registeredIntents.size());
        assertTrue(registeredIntents.stream().allMatch(i -> "fsitrading".equals(i.namespace())));
    }

    @Test
    void playbookTriggersMapToStepFile() {
        var playbookMappings = registeredMappings.stream()
            .filter(m -> m.toolName().equals("casehub:step-file"))
            .toList();
        assertEquals(5, playbookMappings.size());
        assertTrue(playbookMappings.stream().allMatch(m -> m.fieldMappings().containsKey("file")));
    }

    @Test
    void routineOperationsMapToServiceMethods() {
        var opMappings = registeredMappings.stream()
            .filter(m -> m.toolName().startsWith("fsitrading:"))
            .toList();
        assertEquals(5, opMappings.size());
    }

    @Test
    void eachIntentHasVariationTemplates() {
        var allDefs = new ArrayList<>(TradingIntentRegistrar.PLAYBOOK_INTENTS);
        allDefs.addAll(TradingIntentRegistrar.OPERATION_INTENTS);
        for (var def : allDefs) {
            assertFalse(def.variations().isEmpty(),
                "Intent " + def.name() + " should have variation templates");
        }
    }

    @Test
    void eachIntentHasMatchingToolMapping() {
        for (var intent : registeredIntents) {
            assertTrue(registeredMappings.stream()
                .anyMatch(m -> m.intentName().equals(intent.name()) && m.namespace().equals(intent.namespace())),
                "Intent " + intent.name() + " should have a matching tool mapping");
        }
    }
}
