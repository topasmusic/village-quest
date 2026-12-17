package de.quest.reward;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import de.quest.data.QuestState;
import de.quest.shrine.OrdinaryDeliveryInventory;
import net.minecraft.resources.Identifier;

/** Only the pending queue owns the claim. The combined player save proves which items left it. */
final class RewardItemDelivery {
    private static final String KEY = "village-quest:reward_item_delivery";
    private static final class Attachment {
        static final AttachmentType<CompoundTag> TYPE = AttachmentRegistry.create(Identifier.parse(KEY),
                builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());
    }
    interface Storage {
        CompoundTag proof();
        void proof(CompoundTag value);
        boolean saveQuests();
        boolean savePlayer();
    }
    record Result(int delivered, boolean held, List<Integer> perClaim) {
        int deliveredAt(int index) { return index < perClaim.size() ? perClaim.get(index) : 0; }
    }
    static final Result HELD = new Result(0, true, List.of());
    static final Result NONE = new Result(0, false, List.of());

    private RewardItemDelivery() {}

    static void register() { var type = Attachment.TYPE; }

    static Result deliver(ServerPlayer player, QuestState quests, int firstClaim, int endClaim, IntConsumer acquiredRods) {
        if (!(player instanceof AttachmentTarget target)) return HELD;
        var inventory = player.getInventory();
        var storage = new Storage() {
            public CompoundTag proof() { return target.getAttached(Attachment.TYPE); }
            public void proof(CompoundTag value) { target.setAttached(Attachment.TYPE, value); }
            public boolean saveQuests() { return OrdinaryDeliveryInventory.persistSavedData(player, QuestState.TYPE, quests); }
            public boolean savePlayer() { return OrdinaryDeliveryInventory.persistPlayerWithAttachment(player, KEY); }
        };
        return deliver(quests.getPlayerData(player.getUUID()).vanillaRewards(), player.getUUID(), inventory,
                player.registryAccess(), inventory::add, storage, acquiredRods,firstClaim,endClaim);
    }

    static Result deliver(PlayerRewardState state, UUID actor, Container inventory, HolderLookup.Provider registries,
                          Consumer<ItemStack> insert, Storage storage, IntConsumer acquiredRods) {
        return deliver(state,actor,inventory,registries,insert,storage,acquiredRods,0,Integer.MAX_VALUE);
    }

    static Result deliver(PlayerRewardState state, UUID actor, Container inventory, HolderLookup.Provider registries,
                          Consumer<ItemStack> insert, Storage storage, IntConsumer acquiredRods,int firstClaim,int endClaim) {
        if (!state.writable()) return HELD;
        var pending = state.pending();
        if (pending.isEmpty()) return NONE;
        var attempt = state.delivery();
        String id = attempt.getStringOr("id", "");
        var previousProof = storage.proof();
        if (previousProof != null) {
            if (previousProof.getIntOr("version", -1) != 1
                    || !actor.toString().equals(previousProof.getStringOr("actor", ""))) return HELD;
            String saved = previousProof.getStringOr("id", "");
            if (!id.isEmpty() && id.equals(saved)) {
                return finish(state, id, pending, attempt.getIntOr("entries", 0), previousProof,
                        registries, storage, acquiredRods);
            }
            if (saved.isEmpty() || !saved.equals(state.lastDelivery())) return HELD;
        } else if (!state.lastDelivery().isEmpty()) return HELD;

        int end = Math.min(endClaim,pending.size());
        if (firstClaim>=end) return NONE;
        // A previous attempt without a matching player proof did not commit any items.
        if (id.isEmpty() || endClaim!=Integer.MAX_VALUE && attempt.getIntOr("entries",0)<end) {
            var next = UUID.randomUUID();
            state.startDelivery(next, pending.size());
            id = next.toString();
            attempt = state.delivery();
        }
        // The authoritative queue and the payment must be durable before a player can acquire anything.
        if (!storage.saveQuests()) return HELD;
        int entries = attempt.getIntOr("entries", 0);
        var before = new ArrayList<ItemStack>(inventory.getContainerSize());
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) before.add(inventory.getItem(slot).copy());
        var counts = new int[entries];
        boolean inserted = false;
        var proof = new CompoundTag();
        boolean saved = false;
        try {
            for (int i = firstClaim; i < Math.min(entries,end); i++) {
                var stack = decode(registries, pending, i);
                if (stack.isEmpty()) continue;
                int original = stack.getCount();
                int inBag = count(inventory, stack);
                var identity = stack.copyWithCount(1);
                insert.accept(stack);
                // Creative Inventory.add can discard leftovers. Credit only stacks actually acquired.
                counts[i] = count(inventory, identity) - inBag;
                if (counts[i] < 0 || counts[i] > original) throw new IllegalStateException("Inventory insertion changed other goods");
                inserted |= counts[i] > 0;
            }
            if (!inserted) return NONE;
            proof.putInt("version", 1);
            proof.putString("actor", actor.toString());
            proof.putString("id", id);
            proof.putIntArray("counts", counts);
            storage.proof(proof);
            saved = storage.savePlayer();
        } catch (RuntimeException unavailable) {
            // Roll back before releasing control to gameplay. The disk holds either whole player image.
        }
        if (saved) return finish(state, id, pending, entries, proof, registries, storage, acquiredRods);
        for (int slot = 0; slot < before.size(); slot++) inventory.setItem(slot, before.get(slot));
        storage.proof(previousProof);
        return HELD;
    }

    private static Result finish(PlayerRewardState state, String id, ListTag pending, int entries, CompoundTag proof,
                                 HolderLookup.Provider registries, Storage storage, IntConsumer acquiredRods) {
        int[] counts = proof.getIntArray("counts").orElseGet(() -> new int[0]);
        if (entries <= 0 || entries > pending.size() || counts.length != entries) return HELD;
        var remaining = new ListTag();
        int delivered = 0;
        int rods = 0;
        for (int i = 0; i < pending.size(); i++) {
            int amount = i < entries ? counts[i] : 0;
            if (amount < 0) return HELD;
            if (amount == 0) {
                remaining.add(pending.get(i).copy());
                continue;
            }
            var stack = decode(registries, pending, i);
            if (stack.isEmpty() || amount > stack.getCount()) return HELD;
            delivered += amount;
            if (stack.is(Items.BLAZE_ROD)) rods += amount;
            stack.shrink(amount);
            if (!stack.isEmpty()) remaining.add(RewardItems.encode(registries, List.of(stack)).getFirst());
        }
        if (delivered == 0) return HELD;
        state.finishDelivery(id, remaining);
        if (rods > 0) acquiredRods.accept(rods);
        return new Result(delivered, !storage.saveQuests(), java.util.Arrays.stream(counts).boxed().toList());
    }

    private static ItemStack decode(HolderLookup.Provider registries, ListTag pending, int index) {
        try {
            return RewardItems.decode(registries, pending.get(index));
        } catch (RuntimeException unavailable) {
            return ItemStack.EMPTY;
        }
    }

    private static int count(Container inventory, ItemStack identity) {
        int amount = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (ItemStack.isSameItemSameComponents(stack, identity)) amount += stack.getCount();
        }
        return amount;
    }
}
