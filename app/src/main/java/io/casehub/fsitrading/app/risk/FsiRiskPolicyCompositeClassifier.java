package io.casehub.fsitrading.app.risk;

import io.casehub.agency.deliberation.normative.MostRestrictiveResolution;
import io.casehub.agency.deliberation.normative.NormDecision;
import io.casehub.agency.deliberation.normative.NormSpecificity;
import io.casehub.api.spi.ActionRiskClassifier;
import io.casehub.api.spi.ClassificationContext;
import io.casehub.api.spi.RiskClassifier;
import io.casehub.api.spi.RiskDecision;
import io.casehub.fsitrading.app.incident.FsiActionRiskClassifier;
import io.casehub.worker.api.PlannedAction;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@ApplicationScoped
@RiskClassifier
public class FsiRiskPolicyCompositeClassifier implements ActionRiskClassifier {

    private static final MostRestrictiveResolution RESOLUTION = new MostRestrictiveResolution();
    private static final RiskDecision AUTONOMOUS = new RiskDecision.Autonomous();

    private final FsiActionRiskClassifier javaClassifier;
    private final FsiRiskPolicyRegistry registry;

    @Inject
    FsiRiskPolicyCompositeClassifier(FsiActionRiskClassifier javaClassifier,
                                     FsiRiskPolicyRegistry registry) {
        this.javaClassifier = javaClassifier;
        this.registry = registry;
    }

    @Override
    public RiskDecision classify(PlannedAction action, ClassificationContext context) {
        List<NormDecision<RiskDecision>> allDecisions = new ArrayList<>();

        RiskDecision javaResult = javaClassifier.classify(action, context);
        allDecisions.add(new NormDecision<>(
                "fsi-action-classifier",
                javaResult,
                0,
                NormSpecificity.UNIVERSAL,
                Instant.now()));

        allDecisions.addAll(registry.evaluate(action, context));

        List<NormDecision<RiskDecision>> nonAutonomous = allDecisions.stream()
                .filter(d -> d.decision() instanceof RiskDecision.GateRequired)
                .toList();

        if (nonAutonomous.isEmpty()) {
            return AUTONOMOUS;
        }

        if (nonAutonomous.size() == 1) {
            return nonAutonomous.getFirst().decision();
        }

        return RESOLUTION.resolve(nonAutonomous).winner().decision();
    }
}
