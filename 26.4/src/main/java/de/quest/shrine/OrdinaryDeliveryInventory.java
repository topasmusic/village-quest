package de.quest.shrine;

import de.quest.data.QuestState;
import de.quest.mixin.MarketPlayerSaveInvoker;
import de.quest.mixin.MarketSavedDataFileInvoker;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Ordinary deliveries save the exact consumed stacks with the player before paying or applying world support. */
public final class OrdinaryDeliveryInventory {
    static final String COMMITTED = "delivery_inventory.committed";
    private static final String PROOF_KEY = "village-quest:delivery_inventory";

    private static final class Attachment {
        static final AttachmentType<net.minecraft.nbt.Tag> TYPE = AttachmentRegistry.create(Identifier.parse(PROOF_KEY),
                builder -> builder.persistent(VillageIntroRequestService.PROOF_CODEC).copyOnDeath());
    }

    public enum Result { READY, MISSING, HELD }
    enum Resolution { ACKNOWLEDGE, RESTORE, HELD }
    record Change(int slot, ItemStack before, ItemStack after) {}
    record Proof(UUID actor, UUID receipt, int generation, String previous, List<Change> changes) {
        Resolution resolve(UUID owner, int currentGeneration, String committed, Container inventory) {
            if (!actor.equals(owner) || generation != currentGeneration) return Resolution.HELD;
            if (receipt.toString().equals(committed)) return Resolution.ACKNOWLEDGE;
            if (previous.equals(committed) && changes.stream()
                    .allMatch(change -> ItemStack.matches(inventory.getItem(change.slot), change.after))) return Resolution.RESTORE;
            return Resolution.HELD;
        }

        void restore(Container inventory) {
            for (var change : changes) inventory.setItem(change.slot, change.before.copy());
        }

        CompoundTag encode(HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            tag.putInt("schema", 1);
            tag.putString("actor", actor.toString());
            tag.putString("receipt", receipt.toString());
            tag.putInt("generation", generation);
            tag.putString("previous", previous);
            var rows = new ListTag();
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            for (var change : changes) {
                var row = new CompoundTag();
                row.putInt("slot", change.slot);
                row.put("before", ItemStack.OPTIONAL_CODEC.encodeStart(ops, change.before).getOrThrow());
                row.put("after", ItemStack.OPTIONAL_CODEC.encodeStart(ops, change.after).getOrThrow());
                rows.add(row);
            }
            tag.put("changes", rows);
            return tag;
        }

        static Proof decode(CompoundTag tag, HolderLookup.Provider registries, int inventorySize) {
            if (tag.getIntOr("schema", 0) != 1 || tag.getIntOr("generation", 0) < 1
                    || !(tag.get("changes") instanceof ListTag rows) || rows.isEmpty() || rows.size() > inventorySize)
                throw new IllegalArgumentException("Unknown delivery inventory proof");
            var receipt = id(tag.getStringOr("receipt", ""));
            var actor = id(tag.getStringOr("actor", ""));
            var previous = tag.getStringOr("previous", "");
            if (!previous.isEmpty()) id(previous);
            var ops = RegistryOps.create(NbtOps.INSTANCE, registries);
            var changes = new ArrayList<Change>();
            var slots = new java.util.BitSet(inventorySize);
            for (var raw : rows) {
                if (!(raw instanceof CompoundTag row)) throw new IllegalArgumentException("Invalid inventory slot");
                int slot = row.getIntOr("slot", -1);
                if (slot < 0 || slot >= inventorySize || slots.get(slot)) throw new IllegalArgumentException("Invalid inventory slot");
                slots.set(slot);
                var before = ItemStack.OPTIONAL_CODEC.parse(ops, row.getCompoundOrEmpty("before")).getOrThrow();
                var after = ItemStack.OPTIONAL_CODEC.parse(ops, row.getCompoundOrEmpty("after")).getOrThrow();
                changes.add(new Change(slot, before, after));
            }
            return new Proof(actor, receipt, tag.getIntOr("generation", 0), previous, List.copyOf(changes));
        }
    }

    private OrdinaryDeliveryInventory() {}

    public static void initializeAttachment() { var type = Attachment.TYPE; }

    /** Protect VQ writers while slot-based evidence is pending. Vanilla inventory remains usable. */
    public static boolean blocksInventoryMutation(ServerPlayer player) {
        if (player == null || player.level() == null || !(player instanceof AttachmentTarget target)) return false;
        return target.getAttached(Attachment.TYPE) != null
                || de.quest.kingdom.KingdomMarketTransferService.inventoryAwaitingRecovery(player);
    }

    public static Result begin(ServerPlayer player, UUID receipt, BooleanSupplier consume) {
        if (!recover(player) || receipt == null
                || de.quest.kingdom.KingdomMarketTransferService.inventoryAwaitingRecovery(player)) return Result.HELD;
        var data = QuestState.get(player.level().getServer()).getPlayerData(player.getUUID());
        if (!data.validProgressGeneration()) return Result.HELD;
        String previous = data.getTradeRouteString(COMMITTED);
        if (receipt.toString().equals(previous)) return Result.HELD;
        var inventory = player.getInventory();
        var before = new ArrayList<ItemStack>(inventory.getContainerSize());
        for (int i = 0; i < inventory.getContainerSize(); i++) before.add(inventory.getItem(i).copy());
        try {
            if (!consume.getAsBoolean()) return Result.MISSING;
        } catch (RuntimeException uncertain) {
            for (int i = 0; i < before.size(); i++) inventory.setItem(i, before.get(i));
            player.inventoryMenu.broadcastChanges();
            return Result.HELD;
        }
        var changes = new ArrayList<Change>();
        for (int i = 0; i < before.size(); i++) {
            var after = inventory.getItem(i);
            if (!ItemStack.matches(before.get(i), after)) changes.add(new Change(i, before.get(i), after.copy()));
        }
        if (changes.isEmpty()) return Result.MISSING;
        var proof = new Proof(player.getUUID(), receipt, data.progressGeneration(), previous, changes);
        try {
            ((AttachmentTarget) player).setAttached(Attachment.TYPE, proof.encode(player.registryAccess()));
        } catch (RuntimeException invalid) {
            proof.restore(inventory);
            player.inventoryMenu.broadcastChanges();
            return Result.HELD;
        }
        return persistPlayer(player) ? Result.READY : Result.HELD;
    }

    /** The caller installs all personal effects together with this receipt before applying world effects. */
    public static boolean commit(ServerPlayer player, UUID receipt) {
        var quests = QuestState.get(player.level().getServer());
        var data = quests.getPlayerData(player.getUUID());
        var target = (AttachmentTarget) player;
        if (!(target.getAttached(Attachment.TYPE) instanceof CompoundTag tag)
                || !receipt.toString().equals(tag.getStringOr("receipt", ""))
                || !player.getUUID().toString().equals(tag.getStringOr("actor", ""))
                || !data.getTradeRouteString(COMMITTED).equals(tag.getStringOr("previous", ""))
                || data.progressGeneration() != tag.getIntOr("generation", -1)) return false;
        data.setTradeRouteString(COMMITTED, receipt.toString());
        quests.setDirty();
        if (!persistQuests(player, quests)) return false;
        target.setAttached(Attachment.TYPE, null);
        return true;
    }

    public static boolean recover(ServerPlayer player) {
        if (player == null) return false;
        var server = player.level().getServer();
        if (!server.isSameThread() || server.isStopped() || server.isShutdown()) return false;
        var target = (AttachmentTarget) player;
        var saved = target.getAttached(Attachment.TYPE);
        if (saved == null) return NoticeDeliveryRecovery.recover(player);
        try {
            if (!(saved instanceof CompoundTag tag)) return false;
            var inventory = player.getInventory();
            var proof = Proof.decode(tag, player.registryAccess(), inventory.getContainerSize());
            var quests = QuestState.get(server);
            var data = quests.getPlayerData(player.getUUID());
            if (!data.validProgressGeneration()) return false;
            return switch (proof.resolve(player.getUUID(), data.progressGeneration(), data.getTradeRouteString(COMMITTED), inventory)) {
                case HELD -> false;
                case ACKNOWLEDGE -> {
                    if (!persistQuests(player, quests)) yield false;
                    target.setAttached(Attachment.TYPE, null);
                    yield NoticeDeliveryRecovery.recover(player);
                }
                case RESTORE -> {
                    proof.restore(inventory);
                    target.setAttached(Attachment.TYPE, null);
                    player.inventoryMenu.broadcastChanges();
                    if (persistPlayer(player)) yield NoticeDeliveryRecovery.recover(player);
                    // Preserve the applied image while its durable rollback is uncertain.
                    for (var change : proof.changes) inventory.setItem(change.slot, change.after.copy());
                    target.setAttached(Attachment.TYPE, tag);
                    player.inventoryMenu.broadcastChanges();
                    yield false;
                }
            };
        } catch (RuntimeException malformed) { return false; }
    }

    private static boolean persistQuests(ServerPlayer player, QuestState quests) {
        return persistSavedData(player, QuestState.TYPE, quests);
    }

    public static <T extends SavedData> boolean persistSavedData(ServerPlayer player, SavedDataType<T> type, T state) {
        try {
            var server = player.level().getServer();
            var expected = type.codec().encodeStart(RegistryOps.create(NbtOps.INSTANCE, player.registryAccess()), state).getOrThrow();
            var storage = server.overworld().getDataStorage();
            state.setDirty();
            storage.saveAndJoin();
            var files = (MarketSavedDataFileInvoker) storage;
            boolean verified = expected.equals(storage.readTagFromDisk(files.villageQuest$marketDataFile(type.id()),
                    type.dataFixType(), SharedConstants.getCurrentVersion().dataVersion().version()).getCompoundOrEmpty("data"));
            if (!verified) state.setDirty();
            return verified;
        } catch (IOException | RuntimeException uncertain) {
            state.setDirty();
            return false;
        }
    }

    private static boolean persistPlayer(ServerPlayer player) {
        return persistPlayerWithAttachment(player, PROOF_KEY);
    }

    public static boolean persistPlayerWithAttachment(ServerPlayer player, String attachmentKey) {
        try {
            var problems = new ProblemReporter.Collector();
            var output = TagValueOutput.createWithContext(problems, player.registryAccess());
            player.saveWithoutId(output);
            if (problems.hasAnyProblems()) return false;
            var expected = output.buildResult();
            var players = (MarketPlayerSaveInvoker) player.level().getServer().getPlayerList();
            players.villageQuest$saveMarketPlayer(player);
            var saved = players.villageQuest$marketPlayerStorage().load(player.nameAndId()).orElse(null);
            return saved != null && expected.get("Inventory") instanceof ListTag inventory && inventory.equals(saved.get("Inventory"))
                    && java.util.Objects.equals(expected.getCompoundOrEmpty(AttachmentTarget.NBT_ATTACHMENT_KEY).get(attachmentKey),
                    saved.getCompoundOrEmpty(AttachmentTarget.NBT_ATTACHMENT_KEY).get(attachmentKey));
        } catch (RuntimeException uncertain) { return false; }
    }

    private static UUID id(String raw) {
        var parsed = UUID.fromString(raw);
        if (!parsed.toString().equals(raw) || parsed.equals(new UUID(0, 0))) throw new IllegalArgumentException("Invalid receipt ID");
        return parsed;
    }
}
