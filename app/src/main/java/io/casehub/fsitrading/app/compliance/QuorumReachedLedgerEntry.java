package io.casehub.fsitrading.app.compliance;

import io.casehub.ledger.jpa.JpaLedgerEntry;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Entity
@Table(name = "quorum_reached_ledger_entry")
@DiscriminatorValue("QUORUM_REACHED")
public class QuorumReachedLedgerEntry extends JpaLedgerEntry {

    @Column(name = "gate_id", nullable = false)
    public UUID gateId;

    @Column(name = "required_approvers", nullable = false)
    public int requiredApprovers;

    @Column(name = "actual_approvers", nullable = false)
    public int actualApprovers;

    @Column(name = "outcome", nullable = false, length = 20)
    public String outcome;

    @Override
    protected byte[] domainContentBytes() {
        return String.join("|",
                gateId != null ? gateId.toString() : "",
                String.valueOf(requiredApprovers),
                String.valueOf(actualApprovers),
                outcome != null ? outcome : ""
        ).getBytes(StandardCharsets.UTF_8);
    }
}
