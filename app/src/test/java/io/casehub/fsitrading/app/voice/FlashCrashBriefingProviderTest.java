package io.casehub.fsitrading.app.voice;

import io.casehub.agency.speech.briefing.BriefingContext;
import io.casehub.agency.speech.briefing.BriefingPriority;
import io.cloudevents.CloudEvent;
import io.cloudevents.core.builder.CloudEventBuilder;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class FlashCrashBriefingProviderTest {

    private final FlashCrashBriefingProvider provider = new FlashCrashBriefingProvider();

    @Test
    void handlesFlashCrashEvent() {
        var event = buildEvent("io.casehub.fsitrading.flash-crash-detected", "{}");
        assertTrue(provider.handles(event));
    }

    @Test
    void doesNotHandleOtherEvents() {
        var event = buildEvent("io.casehub.fsitrading.sla-breach", "{}");
        assertFalse(provider.handles(event));
    }

    @Test
    void assembleBriefingWithPayload() {
        var json = "{\"instrument\":\"AAPL\",\"dropPercent\":\"7.2\",\"durationSeconds\":\"90\",\"exposure\":\"$2.3M\"}";
        var event = buildEvent("io.casehub.fsitrading.flash-crash-detected", json);
        var ctx = new BriefingContext("trader-1", "session-1");

        var content = provider.assemble(event, ctx);

        assertTrue(content.spokenText().contains("AAPL"));
        assertTrue(content.spokenText().contains("7.2"));
        assertEquals(BriefingPriority.INTERRUPT, content.priority());
        assertTrue(content.prompt().isPresent());
        assertEquals("confirm-flash-crash-response", content.prompt().get().confirmIntentName());
    }

    @Test
    void actionPromptReferencesCorrectPlaybook() {
        var event = buildEvent("io.casehub.fsitrading.flash-crash-detected",
            "{\"instrument\":\"TSLA\"}");
        var ctx = new BriefingContext("trader-1", "session-1");

        var prompt = provider.assemble(event, ctx).prompt().orElseThrow();

        assertEquals("playbooks/flash-crash-response.yaml", prompt.toolArgs().get("file"));
    }

    private static CloudEvent buildEvent(String type, String data) {
        return CloudEventBuilder.v1()
            .withId("test-1")
            .withSource(URI.create("/test"))
            .withType(type)
            .withData("application/json", data.getBytes(StandardCharsets.UTF_8))
            .build();
    }
}
