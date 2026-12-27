package io.casehub.fsitrading.app.compliance;

import io.casehub.ledger.jpa.JpaLedgerEntry;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gate_approval_ledger_entry")
@DiscriminatorValue("GATE_APPROVAL")
public class GateApprovalLedgerEntry extends JpaLedgerEntry {

    @Column(name = "approver_actor_id", nullable = false)
    public String approverActorId;

    @Column(name = "approver_group")
    public String approverGroup;

    @Column(name = "approver_timestamp", nullable = false)
    public Instant approverTimestamp;

    @Column(name = "decision", nullable = false, length = 20)
    public String decision;

    @Column(name = "gate_id", nullable = false)
    public UUID gateId;

    @Override
    protected byte[] domainContentBytes() {
        return String.join("|",
                approverActorId != null ? approverActorId : "",
                approverGroup != null ? approverGroup : "",
                approverTimestamp != null ? approverTimestamp.toString() : "",
                decision != null ? decision : "",
                gateId != null ? gateId.toString() : ""
        ).getBytes(StandardCharsets.UTF_8);
    }
}
