-- V2104: gate_approval_ledger_entry — per-approver MiFID II Art.17 audit
-- Extends ledger_entry (JOINED inheritance). Records each individual
-- approver's decision in a multi-party gate for compliance attribution.

CREATE TABLE gate_approval_ledger_entry (
    id                  UUID            NOT NULL,
    approver_actor_id   VARCHAR(255)    NOT NULL,
    approver_group      VARCHAR(255),
    approver_timestamp  TIMESTAMP       NOT NULL,
    decision            VARCHAR(20)     NOT NULL,
    gate_id             UUID            NOT NULL,
    CONSTRAINT pk_gate_approval_ledger PRIMARY KEY (id),
    CONSTRAINT fk_gate_approval_ledger FOREIGN KEY (id) REFERENCES ledger_entry(id)
);

CREATE INDEX idx_gale_gate_id ON gate_approval_ledger_entry (gate_id);
CREATE INDEX idx_gale_approver ON gate_approval_ledger_entry (approver_actor_id);
