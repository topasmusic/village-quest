package de.quest.reward;

import de.quest.data.PersonalResetReceipts;
import de.quest.data.QuestState;
import de.quest.shrine.OrdinaryDeliveryInventory;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** A single marked stack per request. Recognizes a prior delivery in the player's inventory after a save interruption. */
public final class PersonalKeepsakeDelivery {
    public enum Result { ISSUED, HELD, FULL, WAIT, ALREADY_ISSUED, RECOVERY_REQUIRED }
    static final int REPLACEMENT_DELAY = 6_000;
    static final String MARKER = "villageQuestKeepsake";

    private PersonalKeepsakeDelivery() {}

    public static boolean pending(de.quest.data.PlayerQuestData data, String id) {
        return data.getTradeRouteString(receiptKey(id)).isEmpty();
    }

    private static String receiptKey(String id) { return PersonalResetReceipts.PREFIX + "keepsake." + id; }

    public static Result issue(ServerLevel world, ServerPlayer player, String id, ItemStack stack, boolean replacement) {
        if (!OrdinaryDeliveryInventory.recover(player)) return Result.RECOVERY_REQUIRED;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(player.getUUID());
        String key = receiptKey(id);
        String marker = player.getUUID() + "/" + id;
        long now = world.getServer().overworld().getGameTime();
        var inventory = player.getInventory();
        String last = data.getTradeRouteString(key);
        boolean held = matches(player.getOffhandItem(), stack, marker);
        for (int slot = 0; !held && slot < inventory.getContainerSize(); slot++) {
            held = matches(inventory.getItem(slot), stack, marker);
        }
        if (held) {
            if (last.isEmpty()) {
                data.setTradeRouteString(key, Long.toString(now));
                quests.setDirty();
            }
            return Result.HELD;
        }
        if (!last.isEmpty()) {
            if (!replacement) return Result.ALREADY_ISSUED;
            try {
                if (now - Long.parseLong(last) < REPLACEMENT_DELAY) return Result.WAIT;
            } catch (NumberFormatException invalid) {
                return Result.WAIT;
            }
        } else if (replacement) return Result.ALREADY_ISSUED;
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putString(MARKER, marker));
        return saveGrant(player, stack, () -> data.setTradeRouteString(key, Long.toString(now)));
    }

    /** Save the item image before committing the issuing quest receipt. */
    static Result saveGrant(ServerPlayer player, ItemStack stack, Runnable record) {
        UUID delivery = UUID.randomUUID();
        var prepared = OrdinaryDeliveryInventory.begin(player, delivery, () -> player.getInventory().add(stack));
        if (prepared == OrdinaryDeliveryInventory.Result.MISSING) return Result.FULL;
        if (prepared != OrdinaryDeliveryInventory.Result.READY) return Result.RECOVERY_REQUIRED;
        record.run();
        return OrdinaryDeliveryInventory.commit(player, delivery) ? Result.ISSUED : Result.RECOVERY_REQUIRED;
    }

    private static boolean matches(ItemStack present, ItemStack issued, String marker) {
        return present.is(issued.getItem()) && marker.equals(present.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getStringOr(MARKER, ""));
    }
}
