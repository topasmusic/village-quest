package de.quest.reward;

import static org.junit.jupiter.api.Assertions.*;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

final class RaphaelRecordDeliveryTest {
    @Test
    void oldWorldSnapshotAcceptsOnlyOneSuccessorAndNewestReceiptRejectsRetiredRecord() {
        var beforeReplacement = RaphaelRecordDelivery.Receipt.read("1200");
        var legacy = RaphaelRecordDelivery.Copy.read(new CompoundTag());
        var replacement = new RaphaelRecordDelivery.Copy(UUID.randomUUID().toString(), legacy.token());
        var sibling = new RaphaelRecordDelivery.Copy(UUID.randomUUID().toString(), legacy.token());
        assertTrue(beforeReplacement.accepts(legacy));
        assertTrue(beforeReplacement.accepts(replacement));
        var afterReplacement = RaphaelRecordDelivery.Receipt.read(replacement.receipt(7200));
        assertTrue(afterReplacement.accepts(replacement));
        assertFalse(afterReplacement.accepts(legacy));
        assertFalse(afterReplacement.accepts(sibling));
        assertEquals(7200, afterReplacement.issuedAt());
    }

    @Test
    void firstSavedCopyCanRecoverItsReceiptAndOnlyItsTokenRemainsPlayable() {
        var missingWorldReceipt = RaphaelRecordDelivery.Receipt.read("");
        var first = new RaphaelRecordDelivery.Copy(UUID.randomUUID().toString(), "");
        var other = new RaphaelRecordDelivery.Copy(UUID.randomUUID().toString(), "");
        assertTrue(missingWorldReceipt.accepts(first));
        var saved = RaphaelRecordDelivery.Receipt.read(first.receipt(30));
        assertFalse(saved.accepts(other));
        assertNull(RaphaelRecordDelivery.Receipt.read("malformed"));
    }
}
