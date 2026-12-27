package io.casehub.fsitrading.app.cbr;

import io.casehub.api.spi.routing.EnsembleConsensus;
import io.casehub.fsitrading.model.IncidentRecord;
import io.casehub.fsitrading.spi.IncidentStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.cbr.AdaptedPlan;
import io.casehub.neocortex.memory.cbr.AdaptedStep;
import io.casehub.neocortex.memory.cbr.AdaptationAction;
import io.casehub.neocortex.memory.cbr.CbrMatch;
import io.casehub.neocortex.memory.cbr.CbrPlanEnsembleAnalyzer;
import io.casehub.neocortex.memory.cbr.CbrPlanRecord;
import io.casehub.neocortex.memory.cbr.CbrQuery;
import io.casehub.neocortex.memory.cbr.CbrRecordStore;
import io.casehub.neocortex.memory.cbr.EnsemblePlan;
import io.casehub.neocortex.memory.cbr.FeatureValue;
import io.casehub.api.spi.routing.AgreementLevel;
import io.casehub.api.spi.routing.ConsensusScope;
import io.casehub.api.spi.routing.StepConsensusEntry;
import io.casehub.platform.api.path.Path;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Produces(MediaType.APPLICATION_JSON)
@io.casehub.platform.api.mcp.HandWrittenEndpoint("pending @McpDomain migration")
@jakarta.ws.rs.Path("/api/incidents/{id}/cbr-ensemble")
public class CbrEnsembleResource {

    private static final Logger LOG = Logger.getLogger(CbrEnsembleResource.class);

    private final IncidentStore incidentStore;
    private final CbrRecordStore cbrStore;
    private final FsiFeatureExtractor featureExtractor;
    private final CbrPlanEnsembleAnalyzer ensembleAnalyzer;

    @Inject
    public CbrEnsembleResource(IncidentStore incidentStore,
                                CbrRecordStore cbrStore,
                                FsiFeatureExtractor featureExtractor,
                                CbrPlanEnsembleAnalyzer ensembleAnalyzer) {
        this.incidentStore = incidentStore;
        this.cbrStore = cbrStore;
        this.featureExtractor = featureExtractor;
        this.ensembleAnalyzer = ensembleAnalyzer;
    }

    @GET
    public Response getEnsemble(@PathParam("id") String id) {
        UUID caseId;
        try {
            caseId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            return Response.status(Response.Status.BAD_REQUEST).build();
        }

        IncidentRecord incident = incidentStore.findByCaseId(caseId);
        if (incident == null) {
            return Response.status(Response.Status.NOT_FOUND).build();
        }

        try {
            Map<String, Object> snapshot = buildSnapshot(incident);
            Map<String, Object> rawFeatures = featureExtractor.extractFromSnapshot(
                    snapshot, incident.createdAt());
            Map<String, FeatureValue> features = FeatureValue.toFeatureMap(rawFeatures);

            CbrQuery query = CbrQuery.of("default", new MemoryDomain("fsitrading"),
                            Path.root(), CbrPlanRecord.CBR_TYPE, features, 5)
                    .withMinSimilarity(0.3);
            List<CbrMatch<CbrPlanRecord>> matches = cbrStore.retrieveSimilar(query, CbrPlanRecord.class);

            if (matches.size() < 2) {
                return Response.noContent().build();
            }

            List<AdaptedPlan> rawPlans = matches.stream()
                    .map(m -> new AdaptedPlan(m.cbrRecord().cbrPlanStep().stream()
                            .map(s -> new AdaptedStep(s.bindingName(), s.capabilityName(),
                                    s.workerName(), s.stepOutcome(), s.priority(),
                                    s.parameters(), AdaptationAction.RETAINED, null))
                            .toList()))
                    .toList();

            EnsemblePlan plan = ensembleAnalyzer.analyze(
                    CbrPlanRecord.CBR_TYPE, matches, rawPlans, features);

            if (plan == null || plan.inputPlanCount() < 2) {
                return Response.noContent().build();
            }

            EnsembleConsensus consensus = mapEnsemblePlan(plan);
            return Response.ok(EnsembleConsensusResponse.from(consensus)).build();
        } catch (Exception e) {
            LOG.warnf(e, "CBR ensemble retrieval failed for incident %s", id);
            return Response.noContent().build();
        }
    }

    private EnsembleConsensus mapEnsemblePlan(EnsemblePlan plan) {
        List<StepConsensusEntry> entries = plan.stepAnalysis().stream()
                .map(sc -> new StepConsensusEntry(
                        sc.bindingName(), sc.capabilityName(),
                        sc.occurrenceCount(), sc.totalPlans(),
                        sc.workerDistribution(), sc.outcomeDistribution(),
                        sc.priorityDistribution(), sc.contributingCaseIds(),
                        AgreementLevel.valueOf(sc.agreement().name())))
                .toList();
        List<String> caseIds = plan.sourceCaseIds() != null ? plan.sourceCaseIds() : List.of();
        return new EnsembleConsensus(ConsensusScope.STEP_LEVEL, entries,
                plan.ensembleConfidence(), plan.inputPlanCount(), caseIds);
    }

    private static Map<String, Object> buildSnapshot(IncidentRecord incident) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("instrument", incident.instruments().isEmpty()
                ? "UNKNOWN" : incident.instruments().getFirst());
        snapshot.put("eventType", incident.eventType().name());
        snapshot.put("sector", "EQUITY");
        snapshot.put("severity", incident.severity().name());
        snapshot.put("detectedAt", incident.createdAt().toString());
        return snapshot;
    }
}
