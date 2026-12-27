package io.casehub.fsitrading.app.compliance;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateApprovalLedgerEntryTest {

    @Test
    void domainContentBytesDeterministic() {
        var entry = createEntry("APPROVED");
        var bytes1 = entry.domainContentBytes();
        var bytes2 = entry.domainContentBytes();
        assertArrayEquals(bytes1, bytes2);
    }

    @Test
    void domainContentBytesIncludesAllFields() {
        var gateId = UUID.randomUUID();
        var entry = new GateApprovalLedgerEntry();
        entry.approverActorId = "risk-officer-1";
        entry.approverTimestamp = Instant.parse("2026-12-27T10:00:00Z");
        entry.decision = "APPROVED";
        entry.gateId = gateId;

        var content = new String(entry.domainContentBytes(), StandardCharsets.UTF_8);
        assertTrue(content.contains("risk-officer-1"));
        assertTrue(content.contains("APPROVED"));
        assertTrue(content.contains(gateId.toString()));
        assertTrue(content.contains("2026-12-27T10:00:00Z"));
    }

    @Test
    void domainContentBytesPipeDelimited() {
        var entry = createEntry("APPROVED");
        var content = new String(entry.domainContentBytes(), StandardCharsets.UTF_8);
        assertEquals(4, content.chars().filter(c -> c == '|').count());
    }

    @Test
    void domainContentBytesHandlesNullFields() {
        var entry = new GateApprovalLedgerEntry();
        var content = new String(entry.domainContentBytes(), StandardCharsets.UTF_8);
        assertEquals("||||", content);
    }

    @Test
    void domainContentBytesDiffersForApprovedVsRejected() {
        var approved = createEntry("APPROVED");
        var rejected = createEntry("REJECTED");
        var approvedContent = new String(approved.domainContentBytes(), StandardCharsets.UTF_8);
        var rejectedContent = new String(rejected.domainContentBytes(), StandardCharsets.UTF_8);
        assertTrue(!approvedContent.equals(rejectedContent));
    }

    @Test
    void discriminatorValueIsGateApproval() {
        var dv = GateApprovalLedgerEntry.class
                .getAnnotation(jakarta.persistence.DiscriminatorValue.class);
        assertNotNull(dv);
        assertEquals("GATE_APPROVAL", dv.value());
    }

    private GateApprovalLedgerEntry createEntry(String decision) {
        var entry = new GateApprovalLedgerEntry();
        entry.approverActorId = "risk-officer-1";
        entry.approverGroup = null;
        entry.approverTimestamp = Instant.now();
        entry.decision = decision;
        entry.gateId = UUID.randomUUID();
        return entry;
    }
}
