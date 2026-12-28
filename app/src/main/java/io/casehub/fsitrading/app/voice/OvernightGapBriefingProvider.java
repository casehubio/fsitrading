package io.casehub.fsitrading.app.voice;

import io.casehub.agency.speech.briefing.*;
import io.cloudevents.CloudEvent;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class OvernightGapBriefingProvider implements VoiceBriefingProvider {

    private static final String EVENT_TYPE = "io.casehub.fsitrading.overnight-gap-detected";

    @Override
    public boolean handles(CloudEvent event) {
        return EVENT_TYPE.equals(event.getType());
    }

    @Override
    public BriefingContent assemble(CloudEvent event, BriefingContext ctx) {
        var prompt = new ActionPrompt(
                "Shall I run the overnight incident playbook?",
                "confirm-overnight-incident",
                Map.of("file", "playbooks/overnight-incident.yaml"),
                Duration.ofSeconds(60));

        return new BriefingContent(
                "Overnight gap detected. Market opened with significant deviation from previous close.",
                BriefingPriority.INTERRUPT,
                Optional.of(prompt));
    }
}
