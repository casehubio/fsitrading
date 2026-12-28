package io.casehub.fsitrading.app.voice;

import io.casehub.agency.speech.briefing.*;
import io.cloudevents.CloudEvent;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Optional;

@ApplicationScoped
public class SlaBreachBriefingProvider implements VoiceBriefingProvider {

    private static final String EVENT_TYPE = "io.casehub.fsitrading.sla-breach";

    @Override
    public boolean handles(CloudEvent event) {
        return EVENT_TYPE.equals(event.getType());
    }

    @Override
    public BriefingContent assemble(CloudEvent event, BriefingContext ctx) {
        return new BriefingContent(
                "SLA breach detected. Response deadline exceeded.",
                BriefingPriority.INTERRUPT,
                Optional.empty());
    }
}
