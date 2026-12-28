package io.casehub.fsitrading.app.voice;

import io.casehub.platform.api.playbook.*;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class TradingPlaybookMetadataProvider implements PlaybookMetadataProvider {

    private static final List<PlaybookDescriptor> PLAYBOOKS = List.of(
            new PlaybookDescriptor("flash-crash-response", "fsitrading",
                                   "Flash Crash Response", "Automated response to flash crash events",
                                   TriggerType.VOICE,
                                   List.of(new PlaybookParameter("instrument", "string", null, true)),
                                   List.of("handle the flash crash", "execute flash crash protocol"),
                                   "playbooks/flash-crash-response.yaml"),
            new PlaybookDescriptor("market-regime-shift", "fsitrading",
                                   "Market Regime Shift", "Response to detected market regime changes",
                                   TriggerType.EVENT,
                                   List.of(),
                                   List.of("market regime shift", "regime change detected"),
                                   "playbooks/market-regime-shift.yaml"),
            new PlaybookDescriptor("risk-escalation", "fsitrading",
                                   "Risk Escalation", "Escalate risk limit breach to trading desk",
                                   TriggerType.EVENT,
                                   List.of(),
                                   List.of("escalate risk", "risk limit breach"),
                                   "playbooks/risk-escalation.yaml"),
            new PlaybookDescriptor("overnight-incident", "fsitrading",
                                   "Overnight Incident", "Handle overnight gap and after-hours incidents",
                                   TriggerType.EVENT,
                                   List.of(),
                                   List.of("overnight incident", "handle overnight gap"),
                                   "playbooks/overnight-incident.yaml"),
            new PlaybookDescriptor("strategy-evaluation-cycle", "fsitrading",
                                   "Strategy Evaluation Cycle", "Scheduled strategy performance evaluation",
                                   TriggerType.SCHEDULE,
                                   List.of(),
                                   List.of("evaluate strategies", "strategy evaluation"),
                                   "playbooks/strategy-evaluation-cycle.yaml")
                                                                     );

    @Override
    public List<PlaybookDescriptor> availablePlaybooks() {
        return PLAYBOOKS;
    }

    @Override
    public List<ActiveInstance> activeInstances() {
        return List.of();
    }
}
