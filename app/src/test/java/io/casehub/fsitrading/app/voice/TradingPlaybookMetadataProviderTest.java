package io.casehub.fsitrading.app.voice;

import io.casehub.platform.api.playbook.TriggerType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TradingPlaybookMetadataProviderTest {

    private final TradingPlaybookMetadataProvider provider = new TradingPlaybookMetadataProvider();

    @Test
    void allFivePlaybooksAvailable() {
        assertEquals(5, provider.availablePlaybooks().size());
    }

    @Test
    void voiceCommandExamplesIncluded() {
        for (var playbook : provider.availablePlaybooks()) {
            assertFalse(playbook.voiceCommands().isEmpty(),
                "Playbook " + playbook.name() + " should have voice command examples");
        }
    }

    @Test
    void namespacesAreAllFsitrading() {
        assertTrue(provider.availablePlaybooks().stream()
            .allMatch(p -> "fsitrading".equals(p.namespace())));
    }

    @Test
    void triggerTypesIncludeVoiceEventSchedule() {
        var types = provider.availablePlaybooks().stream()
            .map(p -> p.triggerType())
            .distinct()
            .toList();
        assertTrue(types.contains(TriggerType.VOICE));
        assertTrue(types.contains(TriggerType.EVENT));
        assertTrue(types.contains(TriggerType.SCHEDULE));
    }

    @Test
    void activeInstancesEmptyByDefault() {
        assertTrue(provider.activeInstances().isEmpty());
    }
}
