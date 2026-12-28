package io.casehub.fsitrading.app.voice;

import io.casehub.agency.speech.briefing.*;
import io.cloudevents.CloudEvent;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class FlashCrashBriefingProvider implements VoiceBriefingProvider {

    private static final String EVENT_TYPE = "io.casehub.fsitrading.flash-crash-detected";

    @Override
    public boolean handles(CloudEvent event) {
        return EVENT_TYPE.equals(event.getType());
    }

    @Override
    public BriefingContent assemble(CloudEvent event, BriefingContext ctx) {
        var data = extractData(event);
        var text = String.format("Flash crash detected on %s. Down %s percent in %s seconds. Exposure is %s.",
                                 data.getOrDefault("instrument", "unknown"),
                                 data.getOrDefault("dropPercent", "?"),
                                 data.getOrDefault("durationSeconds", "?"),
                                 data.getOrDefault("exposure", "unknown"));

        var prompt = new ActionPrompt(
                "Shall I run the flash crash response playbook?",
                "confirm-flash-crash-response",
                Map.of("file", "playbooks/flash-crash-response.yaml",
                       "instrument", data.getOrDefault("instrument", "")),
                Duration.ofSeconds(60));

        return new BriefingContent(text, BriefingPriority.INTERRUPT, Optional.of(prompt));
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> extractData(CloudEvent event) {
        if (event.getData() == null) {return Map.of();}
        try {
            var bytes = event.getData().toBytes();
            var json  = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }
}
