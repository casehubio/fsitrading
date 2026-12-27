package io.casehub.fsitrading.app.cbr;

import io.casehub.api.spi.routing.CbrRetrievalResult;
import io.casehub.fsitrading.model.IncidentRecord;
import io.casehub.fsitrading.spi.IncidentStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.cbr.CbrMatch;
import io.casehub.neocortex.memory.cbr.CbrPlanRecord;
import io.casehub.neocortex.memory.cbr.CbrQuery;
import io.casehub.neocortex.memory.cbr.CbrRecordStore;
import io.casehub.neocortex.memory.cbr.FeatureValue;
import io.casehub.platform.api.path.Path;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;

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

    @Inject
    public CbrEnsembleResource(IncidentStore incidentStore,
                                CbrRecordStore cbrStore,
                                FsiFeatureExtractor featureExtractor) {
        this.incidentStore = incidentStore;
        this.cbrStore = cbrStore;
        this.featureExtractor = featureExtractor;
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

            CbrRetrievalResult result = new CbrRetrievalResult(List.of(), null);
            if (result.ensemble() == null) {
                return Response.noContent().build();
            }

            return Response.ok(EnsembleConsensusResponse.from(result.ensemble())).build();
        } catch (Exception e) {
            LOG.warnf(e, "CBR ensemble retrieval failed for incident %s", id);
            return Response.noContent().build();
        }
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
