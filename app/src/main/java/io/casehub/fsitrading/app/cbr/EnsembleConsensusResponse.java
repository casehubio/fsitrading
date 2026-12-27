package io.casehub.fsitrading.app.cbr;

import io.casehub.api.spi.routing.EnsembleConsensus;
import io.casehub.api.spi.routing.StepConsensusEntry;

import java.util.List;
import java.util.Map;

public record EnsembleConsensusResponse(
        String consensusScope,
        double ensembleConfidence,
        int inputPlanCount,
        List<StepEntry> steps) {

    public record StepEntry(
            String bindingName,
            String capabilityName,
            int occurrenceCount,
            int totalPlans,
            String agreementLevel,
            Map<String, Integer> outcomeDistribution,
            Map<String, Integer> workerDistribution) {}

    public static EnsembleConsensusResponse from(EnsembleConsensus consensus) {
        List<StepEntry> steps = consensus.stepAnalysis().stream()
                .map(EnsembleConsensusResponse::mapStep)
                .toList();
        return new EnsembleConsensusResponse(
                consensus.scope().name(),
                consensus.ensembleConfidence(),
                consensus.inputCount(),
                steps);
    }

    private static StepEntry mapStep(StepConsensusEntry entry) {
        return new StepEntry(
                entry.bindingName(),
                entry.capabilityName(),
                entry.occurrenceCount(),
                entry.totalPlans(),
                entry.agreement().name(),
                entry.outcomeDistribution(),
                entry.workerDistribution());
    }
}
