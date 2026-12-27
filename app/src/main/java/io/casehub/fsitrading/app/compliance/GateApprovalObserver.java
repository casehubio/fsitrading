package io.casehub.fsitrading.app.compliance;

// TODO: ActionGateApprovedEvent is in io.casehub.engine.common.internal.event
// (not public API). Filed engine issue requesting either:
// (a) promote to io.casehub.api.spi.event, or
// (b) add approvedBy to EventLog metadata.
// Until resolved, depending on internal event type.
import io.casehub.engine.common.internal.event.ActionGateApprovedEvent;
import io.casehub.ledger.api.model.LedgerEntryType;
import io.casehub.ledger.api.spi.LedgerEntryRepository;
import io.casehub.platform.api.identity.ActorType;
import io.casehub.platform.api.identity.TenancyConstants;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.UUID;

@ApplicationScoped
public class GateApprovalObserver {

    private static final Logger LOG = Logger.getLogger(GateApprovalObserver.class);

    @Inject LedgerEntryRepository ledgerRepository;

    void onGateApproved(@Observes ActionGateApprovedEvent event) {
        try {
            var entry = createEntry(event);
            ledgerRepository.save(entry, event.tenancyId() != null
                    ? event.tenancyId() : TenancyConstants.DEFAULT_TENANT_ID);
            LOG.infof("Recorded gate approval: gate=%d approver=%s decision=%s",
                    event.gateId(), event.approvedBy(), event.workItemResolution());
        } catch (Exception e) {
            LOG.errorf(e, "Failed to record gate approval for gate %d", event.gateId());
        }
    }

    GateApprovalLedgerEntry createEntry(ActionGateApprovedEvent event) {
        var entry = new GateApprovalLedgerEntry();
        entry.id = UUID.randomUUID();
        entry.subjectId = event.caseId();
        // sequenceNumber: ledger repo assigns monotonic sequence per subject on save
        entry.sequenceNumber = 0;
        entry.entryType = LedgerEntryType.EVENT;
        entry.actorId = event.approvedBy() != null ? event.approvedBy() : "unknown";
        entry.actorType = ActorType.HUMAN;
        entry.actorRole = "gate-approver";
        entry.occurredAt = Instant.now();
        entry.approverActorId = event.approvedBy() != null ? event.approvedBy() : "unknown";
        entry.approverGroup = null;
        entry.approverTimestamp = Instant.now();
        entry.decision = event.workItemResolution() != null ? event.workItemResolution() : "UNKNOWN";
        // ActionGateApprovedEvent.gateId() is a long; store as UUID with zero MSB for correlation
        entry.gateId = new UUID(0, event.gateId());
        return entry;
    }

    // TODO: QuorumReachedLedgerEntry observer — blocked by engine#1471
    // (ActionGateQuorumReachedEvent). Currently no way to distinguish individual
    // approval events from group-level quorum completion events. The entity,
    // table (V2105), and tests exist; this observer populates them once
    // the engine fires a dedicated quorum event.
}
