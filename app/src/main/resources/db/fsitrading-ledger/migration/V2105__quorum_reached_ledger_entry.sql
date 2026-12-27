-- V2105: quorum_reached_ledger_entry — aggregate quorum outcome
-- Extends ledger_entry (JOINED inheritance). Records the overall
-- quorum decision (APPROVED or EXPIRED) with approval counts.

CREATE TABLE quorum_reached_ledger_entry (
    id                  UUID            NOT NULL,
    gate_id             UUID            NOT NULL,
    required_approvers  INT             NOT NULL,
    actual_approvers    INT             NOT NULL,
    outcome             VARCHAR(20)     NOT NULL,
    CONSTRAINT pk_quorum_reached_ledger PRIMARY KEY (id),
    CONSTRAINT fk_quorum_reached_ledger FOREIGN KEY (id) REFERENCES ledger_entry(id)
);

CREATE INDEX idx_qrle_gate_id ON quorum_reached_ledger_entry (gate_id);
