package io.casehub.fsitrading.app.voice;

import io.casehub.agency.speech.briefing.*;
import io.cloudevents.CloudEvent;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;

@ApplicationScoped
public class RegimeShiftBriefingProvider implements VoiceBriefingProvider {

    private static final String EVENT_TYPE = "io.casehub.fsitrading.regime-shift-detected";

    @Override
    public boolean handles(CloudEvent event) {
        return EVENT_TYPE.equals(event.getType());
    }

    @Override
    public BriefingContent assemble(CloudEvent event, BriefingContext ctx) {
        var prompt = new ActionPrompt(
                "Shall I run the market regime shift playbook?",
                "confirm-market-regime-shift",
                Map.of("file", "playbooks/market-regime-shift.yaml"),
                Duration.ofSeconds(60));

        return new BriefingContent(
                "Market regime shift detected. Volatility pattern indicates structural change.",
                BriefingPriority.QUEUE,
                Optional.of(prompt));
    }
}
