package io.casehub.fsitrading.app.voice;

import io.casehub.agency.speech.briefing.*;
import io.cloudevents.CloudEvent;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.Optional;

@ApplicationScoped
public class RiskLimitBriefingProvider implements VoiceBriefingProvider {

    private static final String EVENT_TYPE = "io.casehub.fsitrading.risk-limit-approached";

    @Override
    public boolean handles(CloudEvent event) {
        return EVENT_TYPE.equals(event.getType());
    }

    @Override
    public BriefingContent assemble(CloudEvent event, BriefingContext ctx) {
        return new BriefingContent(
                "Risk limit approaching. Current utilisation is elevated.",
                BriefingPriority.QUEUE,
                Optional.empty());
    }
}
