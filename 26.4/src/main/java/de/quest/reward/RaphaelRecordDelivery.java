package de.quest.reward;

import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.registry.ModItems;
import de.quest.shrine.OrdinaryDeliveryInventory;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import de.quest.reward.PersonalKeepsakeDelivery.Result;

/** The saved receipt and the copy's predecessor make replacement and save-order recovery exclusive. */
public final class RaphaelRecordDelivery {
    private static final String ID = "raphael.melody";
    private static final String RECEIPT = PersonalResetReceipts.PREFIX + "keepsake." + ID;
    private static final String COPY = "villageQuestRecordCopy";
    private static final String PREDECESSOR = "villageQuestRecordPredecessor";
    private static final String LEGACY = "legacy";
    private static final String UNISSUED = "";

    private RaphaelRecordDelivery() {}

    record Receipt(long issuedAt, String token) {
        static Receipt read(String encoded) {
            if (encoded.isEmpty()) return new Receipt(0, UNISSUED);
            String[] parts = encoded.split("/", -1);
            try {
                if (parts.length == 1) return new Receipt(Long.parseLong(parts[0]), LEGACY);
                if (parts.length == 2) return new Receipt(Long.parseLong(parts[0]), UUID.fromString(parts[1]).toString());
            } catch (IllegalArgumentException malformed) {
                // An unknown receipt is preserved and blocks grants and recovery.
            }
            return null;
        }

        boolean accepts(Copy copy) {
            return token.equals(copy.token()) || token.equals(copy.predecessor());
        }
    }

    record Copy(String token, String predecessor) {
        static Copy read(CompoundTag tag) {
            if (!tag.contains(COPY)) return new Copy(LEGACY, UNISSUED);
            try {
                String token = UUID.fromString(tag.getStringOr(COPY, "")).toString();
                String predecessor = tag.getStringOr(PREDECESSOR, UNISSUED);
                if (!predecessor.isEmpty() && !predecessor.equals(LEGACY))
                    predecessor = UUID.fromString(predecessor).toString();
                return token.equals(predecessor) ? null : new Copy(token, predecessor);
            } catch (IllegalArgumentException malformed) {
                return null;
            }
        }

        String receipt(long now) { return token.equals(LEGACY) ? Long.toString(now) : now + "/" + token; }
    }

    public static Result issue(ServerLevel world, ServerPlayer player, boolean replacement) {
        if (!OrdinaryDeliveryInventory.recover(player)) return Result.RECOVERY_REQUIRED;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(player.getUUID());
        if (!PersonalResetReceipts.has(data, ID)) return Result.ALREADY_ISSUED;
        long now = world.getServer().overworld().getGameTime();
        String mark = player.getUUID() + "/" + ID;
        var receipt = Receipt.read(data.getTradeRouteString(RECEIPT));
        if (receipt == null) return replacement ? Result.WAIT : Result.ALREADY_ISSUED;
        var inventory = player.getInventory();
        Copy held = ownedCopy(player.getOffhandItem(), mark, receipt);
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var copy = ownedCopy(inventory.getItem(slot), mark, receipt);
            if (copy != null && (held == null || !copy.token().equals(receipt.token()))) held = copy;
        }
        if (held != null) {
            recover(quests, data, receipt, held, now);
            return Result.HELD;
        }
        boolean issued = !receipt.token().isEmpty();
        if (issued != replacement) return Result.ALREADY_ISSUED;
        if (issued && now - receipt.issuedAt() < PersonalKeepsakeDelivery.REPLACEMENT_DELAY) return Result.WAIT;

        var copy = new Copy(UUID.randomUUID().toString(), receipt.token());
        var stack = new ItemStack(ModItems.RAPHAEL_MUSIC_DISC);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.putString(PersonalKeepsakeDelivery.MARKER, mark);
            tag.putString(COPY, copy.token());
            tag.putString(PREDECESSOR, copy.predecessor());
        });
        return PersonalKeepsakeDelivery.saveGrant(player, stack,
                () -> data.setTradeRouteString(RECEIPT, copy.receipt(now)));
    }

    public static boolean unclaimed(PlayerQuestData data) {
        var receipt=Receipt.read(data.getTradeRouteString(RECEIPT));
        return PersonalResetReceipts.has(data,ID) && receipt!=null && receipt.token().isEmpty();
    }

    private static Copy ownedCopy(ItemStack stack, String marker, Receipt receipt) {
        if (!stack.is(ModItems.RAPHAEL_MUSIC_DISC)) return null;
        var tag = metadata(stack);
        if (!marker.equals(tag.getStringOr(PersonalKeepsakeDelivery.MARKER, ""))) return null;
        var copy = Copy.read(tag);
        return copy != null && receipt.accepts(copy) ? copy : null;
    }

    public static boolean mayPlay(ServerLevel world, ItemStack stack) {
        if (!stack.is(ModItems.RAPHAEL_MUSIC_DISC)) return true;
        var tag = metadata(stack);
        String marker = tag.getStringOr(PersonalKeepsakeDelivery.MARKER, "");
        if (marker.isEmpty()) return !tag.contains(COPY); // Administrative copies without a quest receipt.
        String suffix = "/" + ID;
        if (!marker.endsWith(suffix)) return false;
        UUID owner;
        try {
            owner = UUID.fromString(marker.substring(0, marker.length() - suffix.length()));
        } catch (IllegalArgumentException malformed) {
            return false;
        }
        var quests = QuestState.get(world.getServer());
        var copy = Copy.read(tag);
        if (copy == null) return false;
        var data = quests.getPlayerData(owner);
        var receipt = Receipt.read(data.getTradeRouteString(RECEIPT));
        if (receipt == null || !receipt.accepts(copy)) return false;
        recover(quests, data, receipt, copy, world.getServer().overworld().getGameTime());
        return true;
    }

    public static boolean exhibitionProof(ServerPlayer actor, ItemStack stack) {
        var data = QuestState.get(actor.level().getServer()).getPlayerData(actor.getUUID());
        var receipt = Receipt.read(data.getTradeRouteString(RECEIPT));
        return receipt != null && !receipt.token().isEmpty() && PersonalResetReceipts.has(data, ID)
                && (stack == null || ownedCopy(stack, actor.getUUID() + "/" + ID, receipt) != null);
    }

    private static CompoundTag metadata(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    private static void recover(QuestState quests, PlayerQuestData data, Receipt receipt, Copy copy, long now) {
        if (receipt.token().equals(copy.token())) return;
        data.setTradeRouteString(RECEIPT, copy.receipt(now));
        quests.setDirty();
    }
}
