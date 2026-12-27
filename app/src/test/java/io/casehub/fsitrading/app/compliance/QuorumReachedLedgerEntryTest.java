package io.casehub.fsitrading.app.compliance;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuorumReachedLedgerEntryTest {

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
        var entry = new QuorumReachedLedgerEntry();
        entry.gateId = gateId;
        entry.requiredApprovers = 2;
        entry.actualApprovers = 2;
        entry.outcome = "APPROVED";

        var content = new String(entry.domainContentBytes(), StandardCharsets.UTF_8);
        assertTrue(content.contains(gateId.toString()));
        assertTrue(content.contains("2"));
        assertTrue(content.contains("APPROVED"));
    }

    @Test
    void domainContentBytesPipeDelimited() {
        var entry = createEntry("APPROVED");
        var content = new String(entry.domainContentBytes(), StandardCharsets.UTF_8);
        assertEquals(3, content.chars().filter(c -> c == '|').count());
    }

    @Test
    void domainContentBytesHandlesNullFields() {
        var entry = new QuorumReachedLedgerEntry();
        var content = new String(entry.domainContentBytes(), StandardCharsets.UTF_8);
        assertEquals("|0|0|", content);
    }

    @Test
    void domainContentBytesDiffersForApprovedVsExpired() {
        var approved = createEntry("APPROVED");
        var expired = createEntry("EXPIRED");
        var approvedContent = new String(approved.domainContentBytes(), StandardCharsets.UTF_8);
        var expiredContent = new String(expired.domainContentBytes(), StandardCharsets.UTF_8);
        assertTrue(!approvedContent.equals(expiredContent));
    }

    @Test
    void discriminatorValueIsQuorumReached() {
        var dv = QuorumReachedLedgerEntry.class
                .getAnnotation(jakarta.persistence.DiscriminatorValue.class);
        assertNotNull(dv);
        assertEquals("QUORUM_REACHED", dv.value());
    }

    private QuorumReachedLedgerEntry createEntry(String outcome) {
        var entry = new QuorumReachedLedgerEntry();
        entry.gateId = UUID.randomUUID();
        entry.requiredApprovers = 2;
        entry.actualApprovers = 2;
        entry.outcome = outcome;
        return entry;
    }
}
