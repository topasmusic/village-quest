package de.quest.hall;

import de.quest.hall.HallProjects.Project;
import de.quest.mixin.MarketPlayerSaveInvoker;
import de.quest.mixin.MarketSavedDataFileInvoker;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.TagValueOutput;

/** The player's inventory and its pending transfer share one saved player document. */
final class HallMaterials {
    private static final Identifier ID = Identifier.parse("village-quest:hall_material_transfer");
    private static final AttachmentType<CompoundTag> TRANSFER = AttachmentRegistry.create(ID,
            builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());

    private HallMaterials() {}

    static void install() {
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> {
                    if (de.quest.reward.StoryRewardService.canAct(handler.player))
                        reconcile(handler.player, HallProjects.get(server));
                }));
    }

    private record Transfer(UUID project, int sequence, Map<Identifier, Integer> materials, boolean refund, List<Integer> repair) {
        CompoundTag write() {
            var proof = new CompoundTag();
            proof.putString("project", project.toString());
            proof.putInt("sequence", sequence);
            proof.putBoolean("refund", refund);
            if (!repair.isEmpty()) proof.putIntArray("repair",repair.stream().mapToInt(Integer::intValue).toArray());
            if (refund) {
                var row = materials.entrySet().iterator().next();
                proof.putString("material", row.getKey().toString());
                proof.putInt("count", row.getValue());
            } else {
                var items = new CompoundTag();
                materials.forEach((item, count) -> items.putInt(item.toString(), count));
                proof.put("items", items);
            }
            return proof;
        }

        static Transfer read(CompoundTag proof) {
            int sequence = proof.getIntOr("sequence", 0);
            boolean refund = proof.getBooleanOr("refund", false);
            if (sequence <= 0) throw new IllegalArgumentException("Invalid transfer");
            var project = UUID.fromString(proof.getStringOr("project", ""));
            if (proof.contains("items")) {
                var items = proof.getCompound("items").orElseThrow();
                var repair=java.util.Arrays.stream(proof.getIntArray("repair").orElseGet(() -> new int[0])).boxed().toList();
                if (refund || items.size() > 36 || repair.size()>HallRestoration.LIMIT || items.isEmpty() && repair.isEmpty()
                        || repair.stream().distinct().count()!=repair.size()) throw new IllegalArgumentException("Invalid batch");
                var materials = new TreeMap<Identifier, Integer>();
                int total = 0;
                for (var item : items.keySet()) {
                    int count = items.getIntOr(item, 0);
                    if (count < 1 || count > 36 * 64 || (total += count) > 36 * 64)
                        throw new IllegalArgumentException("Invalid batch amount");
                    materials.put(Identifier.parse(item), count);
                }
                return new Transfer(project, sequence, materials, false, repair);
            }
            int count = proof.getIntOr("count", 0);
            if (count < 1 || count > 64) throw new IllegalArgumentException("Invalid transfer amount");
            return new Transfer(project, sequence, Map.of(Identifier.parse(proof.getStringOr("material", "")), count), refund,List.of());
        }

        boolean apply(Project site) {
            if (!repair.isEmpty()) return site.escrowRepair(sequence,repair,materials);
            if (!refund) return site.accept(sequence, materials);
            var row = materials.entrySet().iterator().next();
            return site.reimburse(sequence, row.getKey(), row.getValue());
        }
    }

    static boolean reconcile(ServerPlayer player, HallProjects ledger) {
        var carrier = (AttachmentTarget) player;
        var proof = carrier.getAttached(TRANSFER);
        if (proof == null) return true;
        if (!ledger.readable()) return false;
        try {
            var transfer = Transfer.read(proof);
            var project = ledger.project(transfer.project());
            if (project == null || !project.owner.equals(player.getUUID()) || !project.current() || !persistPlayer(player, proof)) return false;
            if (!transfer.apply(project) || !persistLedger(player.level().getServer(), ledger)) return false;
            carrier.setAttached(TRANSFER, null);
            return true;
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    static Set<Identifier> available(ServerPlayer player, Project project) {
        var plan = project.plan();
        var ids = new HashSet<Identifier>();
        for (int slot = 0; slot < 36; slot++) {
            var item = plainMaterial(player.getInventory().getItem(slot));
            var group = item == null ? null : plan.materialGroup(item);
            if (group != null && project.remaining(group) > 0) ids.add(group);
        }
        return ids;
    }

    static int deposit(ServerPlayer player, HallProjects ledger, Project project, Identifier selection) {
        if (de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)
                || !reconcile(player, ledger) || project.receipt == Integer.MAX_VALUE) return -1;
        if (project.mode != HallProjects.Mode.ACTIVE && project.mode != HallProjects.Mode.PAUSED) return 0;
        var inventory = player.getInventory();
        var plan = project.plan();
        var collected = new TreeMap<Identifier, Integer>();
        var byGroup = new TreeMap<Identifier, Integer>();
        for (int slot = 0; slot < 36; slot++) {
            var stack = inventory.getItem(slot);
            var item = plainMaterial(stack);
            var group = item == null ? null : plan.materialGroup(item);
            if (group == null || selection != null && !selection.equals(group)) continue;
            int amount = Math.min(stack.getCount(), project.remaining(group) - byGroup.getOrDefault(group, 0));
            if (amount <= 0) continue;
            inventory.setItem(slot, stack.copyWithCount(stack.getCount() - amount));
            collected.merge(item, amount, Integer::sum);
            byGroup.merge(group, amount, Integer::sum);
        }
        return finish(player, ledger, project, collected, false);
    }

    static Map<Identifier,Integer> repairAvailable(ServerPlayer player,HallPlan plan,Map<Identifier,Integer> cost) {
        var found=new TreeMap<Identifier,Integer>();
        for (int slot=0;slot<36;slot++) {
            var stack=player.getInventory().getItem(slot);
            var item=plainMaterial(stack);
            var group = item == null ? null : plan.materialGroup(item);
            if (group!=null && cost.containsKey(group)) found.merge(group,stack.getCount(),Integer::sum);
        }
        return found;
    }

    static boolean depositRepair(ServerPlayer player,HallProjects ledger,Project job,List<Integer> indices,Map<Identifier,Integer> cost) {
        if (de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)
                || !reconcile(player,ledger) || !job.repairs.isEmpty() || job.receipt==Integer.MAX_VALUE) return false;
        var plan=job.plan();
        var available=repairAvailable(player,plan,cost);
        if (cost.entrySet().stream().anyMatch(row -> available.getOrDefault(row.getKey(),0)<row.getValue())) return false;
        var remaining=new TreeMap<>(cost);
        var collected=new TreeMap<Identifier,Integer>();
        for (int slot=0;slot<36;slot++) {
            var stack=player.getInventory().getItem(slot);
            var item=plainMaterial(stack);
            var group=item==null?null:plan.materialGroup(item);
            if (group==null || !remaining.containsKey(group)) continue;
            int take=Math.min(stack.getCount(),remaining.get(group));
            if (take==0) continue;
            player.getInventory().setItem(slot,stack.copyWithCount(stack.getCount()-take));
            remaining.put(group,remaining.get(group)-take);
            collected.merge(item,take,Integer::sum);
        }
        recordAndReconcile(player,ledger,new Transfer(job.id,job.receipt+1,collected,false,indices));
        return ((AttachmentTarget)player).getAttached(TRANSFER)==null;
    }

    private static Identifier plainMaterial(ItemStack stack) {
        return !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, new ItemStack(stack.getItem()))
                ? BuiltInRegistries.ITEM.getKey(stack.getItem()) : null;
    }

    static int refund(ServerPlayer player, HallProjects ledger, Project project, Identifier item) {
        if (de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)
                || !reconcile(player, ledger) || project.receipt == Integer.MAX_VALUE
                || !persistLedger(player.level().getServer(), ledger)) return -1;
        int need = Math.min(64, project.refund.getOrDefault(item, 0));
        if (need <= 0) return 0;
        var stack = new ItemStack(BuiltInRegistries.ITEM.getValue(item));
        if (stack.isEmpty()) return 0;
        var inventory = player.getInventory();
        for (int i = 0; i < 36; i++) {
            var old = inventory.getItem(i);
            if (!old.isEmpty() && !ItemStack.isSameItemSameComponents(old, stack)) continue;
            int amount = Math.min(need, stack.getMaxStackSize() - old.getCount());
            if (amount <= 0) continue;
            inventory.setItem(i, stack.copyWithCount(old.getCount() + amount));
            return finish(player, ledger, project, Map.of(item, amount), true);
        }
        return 0;
    }

    private static int finish(ServerPlayer player, HallProjects ledger, Project project, Map<Identifier, Integer> materials, boolean refund) {
        if (materials.isEmpty()) return 0;
        int count = materials.values().stream().mapToInt(Integer::intValue).sum();
        var transfer = new Transfer(project.id, project.receipt + 1, materials, refund, List.of());
        return recordAndReconcile(player,ledger,transfer) ? count : -1;
    }

    private static boolean recordAndReconcile(ServerPlayer player,HallProjects ledger,Transfer transfer) {
        ((AttachmentTarget) player).setAttached(TRANSFER, transfer.write());
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        return reconcile(player, ledger);
    }

    private static boolean persistPlayer(ServerPlayer player, CompoundTag expectedProof) {
        var server = player.level().getServer();
        if (server.isStopped() || server.isShutdown()) return false;
        try {
            var problems = new ProblemReporter.Collector();
            var output = TagValueOutput.createWithContext(problems, player.registryAccess());
            player.saveWithoutId(output);
            if (problems.hasAnyProblems()) return false;
            var expected = output.buildResult();
            var players = (MarketPlayerSaveInvoker) server.getPlayerList();
            players.villageQuest$saveMarketPlayer(player);
            var saved = players.villageQuest$marketPlayerStorage().load(player.nameAndId()).orElse(null);
            return saved != null && expected.get("Inventory") != null
                    && Objects.equals(expected.get("Inventory"), saved.get("Inventory"))
                    && expectedProof.equals(saved.getCompoundOrEmpty(AttachmentTarget.NBT_ATTACHMENT_KEY).get(ID.toString()));
        } catch (RuntimeException failure) {
            return false;
        }
    }

    static boolean persistLedger(MinecraftServer server, HallProjects ledger) {
        if (server.isStopped() || server.isShutdown() || !ledger.readable()) return false;
        try {
            var storage = server.overworld().getDataStorage();
            var files = (MarketSavedDataFileInvoker) storage;
            ledger.setDirty();
            storage.saveAndJoin();
            var saved = storage.readTagFromDisk(files.villageQuest$marketDataFile(HallProjects.TYPE.id()),
                    HallProjects.TYPE.dataFixType(), SharedConstants.getCurrentVersion().dataVersion().version());
            return ledger.write().equals(saved.getCompoundOrEmpty("data"));
        } catch (java.io.IOException | RuntimeException failure) {
            ledger.setDirty();
            return false;
        }
    }
}
