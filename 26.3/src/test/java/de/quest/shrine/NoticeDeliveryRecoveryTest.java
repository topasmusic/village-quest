package de.quest.shrine;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.quest.data.QuestState;
import de.quest.guild.VillageGuildState;
import de.quest.mixin.MarketSavedDataFileInvoker;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.NoticeDeliveryEffect;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class NoticeDeliveryRecoveryTest {
    private static final UUID ACTOR = new UUID(1, 1);
    private static final UUID OTHER = new UUID(1, 2);
    private static final UUID VILLAGE = new UUID(2, 1);
    private static final UUID RECEIPT = new UUID(3, 1);
    private static final String PENDING = "delivery_inventory.notice_pending";
    private static final String REGIONAL = "kingdoms.regional_supply.v1";
    private static final String TARIN = "kingdoms.living_world_ii.";
    private static RegistryAccess.Frozen registries;
    private static RegistryOps<Tag> ops;

    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var components=net.minecraft.core.component.DataComponentMap.builder()
                .set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE,64).build();
        Items.COAL.builtInRegistryHolder().bindComponents(components);
        Items.STONE.builtInRegistryHolder().bindComponents(components);
        registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        ops = RegistryOps.create(NbtOps.INSTANCE, registries);
        // Offline JUnit does not install Fabric's native attachment registration mixins.
        try (var attachments = mockStatic(AttachmentRegistry.class)) {
            attachments.when(() -> AttachmentRegistry.create(any(), any())).thenReturn(mock(AttachmentType.class));
            OrdinaryDeliveryInventory.initializeAttachment();
        }
    }

    @Test void committedPaidDeliveryRecoversSupplyWhenTheNetworkIsOlder() throws Exception {
        var initial = new Checkpoint();
        initial.stagePaidDelivery(initial.effect(null, null, ""));
        initial.saveQuest();
        var restarted = initial.reload(ACTOR);
        assertTrue(OrdinaryDeliveryInventory.recover(restarted.player));
        assertEquals(74, restarted.stock(ACTOR), "The paid delivery must reach the older network after reload");
        assertEquals(80, restarted.quests.getPlayerData(ACTOR).getCurrencyBalance());
        assertEquals(4, restarted.quests.getPlayerData(ACTOR).getTradeRouteInt(VillageBondService.villageKey(0, "completions")));
        for (int i = 0; i < 2; i++) {
            restarted = restarted.reload(ACTOR);
            assertTrue(OrdinaryDeliveryInventory.recover(restarted.player));
            assertEquals(74, restarted.stock(ACTOR));
        }
    }

    @Test void nativeCommitPathDeliversAndAcknowledgesThePreparedEffect() throws Exception {
        var run = new Checkpoint().reload(ACTOR);
        var effect = run.effect(null, null, "");
        var proof = inventoryProof();
        when(((AttachmentTarget) run.player).getAttached(any())).thenReturn(proof.encode(registries));
        run.stagePaidDelivery(effect);
        run.quests.getPlayerData(ACTOR).setTradeRouteString(OrdinaryDeliveryInventory.COMMITTED, "");
        assertTrue(OrdinaryDeliveryInventory.commit(run.player, RECEIPT));
        assertNotNull(NoticeDeliveryRecovery.complete(run.player));
        assertEquals(74, run.stock(ACTOR));
        assertTrue(run.reload(ACTOR).quests.getPlayerData(ACTOR).getTradeRouteString(PENDING).isEmpty());
    }

    @Test void playerPostimageWithoutPersonalCommitRestoresTheExactItems() throws Exception {
        var before = new Checkpoint();
        var running = before.reload(ACTOR);
        running.stagePaidDelivery(running.effect(null, null, ""));
        var playerFile = inventoryProof().encode(registries);
        var loaded = running.reload(ACTOR);
        var bag = new SimpleContainer(3);
        bag.setItem(1, new ItemStack(Items.STONE, 3));
        var proof = OrdinaryDeliveryInventory.Proof.decode(playerFile, registries, bag.getContainerSize());
        var data = loaded.quests.getPlayerData(ACTOR);
        assertEquals(OrdinaryDeliveryInventory.Resolution.RESTORE, proof.resolve(ACTOR, data.progressGeneration(),
                data.getTradeRouteString(OrdinaryDeliveryInventory.COMMITTED), bag));
        proof.restore(bag);
        assertEquals(8, bag.getItem(2).getCount());
        assertEquals(3, bag.getItem(1).getCount());
        assertTrue(OrdinaryDeliveryInventory.recover(loaded.player));
        assertEquals(0, data.getCurrencyBalance());
        assertEquals(50, loaded.stock(ACTOR));
    }

    @Test void olderQuestAcknowledgementCannotDoubleSupplyGuildRenownOrWayshrineCharge() throws Exception {
        var initial = new Checkpoint();
        initial.network.adminSetVillageSupport(ACTOR, 0, 90);
        var guild = initial.guilds.create(ACTOR, "Original Guild");
        initial.save(LivingVillageNetworkState.TYPE, initial.network);
        initial.save(VillageGuildState.TYPE, initial.guilds);
        initial.stagePaidDelivery(initial.effect(guild.id(), null, ""));
        var data = initial.quests.getPlayerData(ACTOR);
        data.setTradeRouteInt("bond_shrine_count", 1);
        data.setTradeRouteInt("bond_shrine_0_village", 1);
        initial.saveQuest();

        var beforeAck = initial.reload(ACTOR);
        beforeAck.holdQuestAcknowledgement = true;
        assertFalse(OrdinaryDeliveryInventory.recover(beforeAck.player));
        assertEquals(55, beforeAck.stock(ACTOR));
        assertEquals(8, beforeAck.guilds.guildFor(ACTOR).orElseThrow().renown());
        assertFalse(OrdinaryDeliveryInventory.recover(beforeAck.player));
        var restarted = beforeAck.reload(ACTOR);
        assertFalse(restarted.quests.getPlayerData(ACTOR).getTradeRouteString(PENDING).isEmpty());
        assertTrue(OrdinaryDeliveryInventory.recover(restarted.player));
        assertEquals(55, restarted.stock(ACTOR));
        assertEquals(1, restarted.network.snapshot(ACTOR, 0).orElseThrow().cyclesCompleted());
        assertEquals(8, restarted.guilds.guildFor(ACTOR).orElseThrow().renown());
        assertEquals(1, restarted.quests.getPlayerData(ACTOR).getTradeRouteInt("bond_shrine_0_charges"));
        assertTrue(OrdinaryDeliveryInventory.recover(restarted.reload(ACTOR).player));
    }

    @Test void storyUsesOnlyTheOriginalActorNeedAndTransactionAfterAnotherPlayersDelivery() throws Exception {
        var initial = new Checkpoint();
        var tarin = new UUID(4, 1);
        var otherTarin = new UUID(4, 2);
        var d = initial.quests.getPlayerData(ACTOR);
        var before = initial.network.snapshot(ACTOR, 0).orElseThrow();
        String bound = new UUID(5, 1) + "/" + new UUID(5, 2) + "/" + VILLAGE + "/" + before.need() + "/0";
        d.setTradeRouteString(REGIONAL, bound + "/OPEN");
        d.setTradeRouteInt(TARIN + tarin, 1);
        d.setTradeRouteInt(TARIN + otherTarin, 1);
        String receipt = "2/" + ACTOR + "/" + bound + "/NOTICE/" + RECEIPT + "/1";
        initial.stagePaidDelivery(initial.effect(null, tarin, receipt));
        initial.saveQuest();

        var other = initial.reload(OTHER);
        var otherBefore = other.network.ensureVillage(OTHER, 0, 10, 20, VillageBondType.FORGE);
        var otherEffect = new NoticeDeliveryEffect(OTHER, new UUID(3, 2), 1, VILLAGE, "minecraft:overworld", 0, 10, 20,
                VillageBondType.FORGE, otherBefore.need(), 0, 14, 6, false, 100, null, null, "");
        assertNotNull(other.network.applyNotice(otherEffect));
        other.save(LivingVillageNetworkState.TYPE, other.network);
        var recovered = other.reload(ACTOR);
        assertTrue(OrdinaryDeliveryInventory.recover(recovered.player));
        assertEquals(74, recovered.stock(ACTOR));
        assertEquals(64, recovered.stock(OTHER));
        d = recovered.quests.getPlayerData(ACTOR);
        assertEquals(bound + "/NOTICE", d.getTradeRouteString(REGIONAL));
        assertEquals(receipt, recovered.network.shortageReceipt(ACTOR));
        assertEquals("", recovered.network.shortageReceipt(OTHER));
        assertEquals(RECEIPT.toString(), d.getTradeRouteString(TARIN + tarin + ".delivery"));
        assertEquals("", d.getTradeRouteString(TARIN + otherTarin + ".delivery"));
    }

    @Test void existingSavesWithoutPendingWorldDataKeepTheLastOrdinaryReceipt() throws Exception {
        var initial = new Checkpoint();
        initial.quests.getPlayerData(ACTOR).setTradeRouteString(OrdinaryDeliveryInventory.COMMITTED, RECEIPT.toString());
        initial.saveQuest();
        var legacy = initial.reload(ACTOR);
        assertTrue(OrdinaryDeliveryInventory.recover(legacy.player));
        assertEquals(50, legacy.stock(ACTOR));
        assertEquals(RECEIPT.toString(), legacy.quests.getPlayerData(ACTOR).getTradeRouteString(OrdinaryDeliveryInventory.COMMITTED));
    }

    private static OrdinaryDeliveryInventory.Proof inventoryProof() {
        return new OrdinaryDeliveryInventory.Proof(ACTOR, RECEIPT, 1, "", List.of(
                new OrdinaryDeliveryInventory.Change(2, new ItemStack(Items.COAL, 8), ItemStack.EMPTY)));
    }

    private static final class Checkpoint {
        final QuestState quests;
        final LivingVillageNetworkState network;
        final VillageGuildState guilds;
        final HashMap<Path, Tag> files;
        final ServerPlayer player;
        boolean holdQuestAcknowledgement;

        Checkpoint() {
            quests = QuestState.TYPE.constructor().get();
            network = LivingVillageNetworkState.TYPE.constructor().get();
            guilds = VillageGuildState.TYPE.constructor().get();
            files = new HashMap<>();
            player = null;
            network.ensureVillage(ACTOR, 0, 10, 20, VillageBondType.FORGE);
            saveQuest();
            save(LivingVillageNetworkState.TYPE, network);
            save(VillageGuildState.TYPE, guilds);
        }

        Checkpoint(HashMap<Path, Tag> disk, UUID actor) throws Exception {
            files = new HashMap<>(disk);
            quests = load(QuestState.TYPE);
            network = load(LivingVillageNetworkState.TYPE);
            guilds = load(VillageGuildState.TYPE);
            var server = mock(MinecraftServer.class);
            var world = mock(ServerLevel.class);
            player = mock(ServerPlayer.class, withSettings().extraInterfaces(AttachmentTarget.class));
            var storage = mock(SavedDataStorage.class, withSettings().extraInterfaces(MarketSavedDataFileInvoker.class));
            when(player.getUUID()).thenReturn(actor);
            when(player.level()).thenReturn(world);
            when(player.registryAccess()).thenReturn(registries);
            when(server.isSameThread()).thenReturn(true);
            when(server.overworld()).thenReturn(world);
            when(world.getServer()).thenReturn(server);
            when(world.getDataStorage()).thenReturn(storage);
            when(storage.computeIfAbsent(QuestState.TYPE)).thenReturn(quests);
            when(storage.computeIfAbsent(LivingVillageNetworkState.TYPE)).thenReturn(network);
            when(storage.computeIfAbsent(VillageGuildState.TYPE)).thenReturn(guilds);
            var paths = (MarketSavedDataFileInvoker) storage;
            when(paths.villageQuest$marketDataFile(any())).thenAnswer(call -> Path.of(call.getArgument(0).toString().replace(':', '_')));
            doAnswer(call -> {
                if (!holdQuestAcknowledgement || !quests.getPlayerData(ACTOR).getTradeRouteString(PENDING).isEmpty())
                    saveQuest();
                save(LivingVillageNetworkState.TYPE, network);
                save(VillageGuildState.TYPE, guilds);
                return null;
            }).when(storage).saveAndJoin();
            when(storage.readTagFromDisk(any(), any(), anyInt())).thenAnswer(call -> {
                var root = new CompoundTag();
                root.put("data", files.get(call.getArgument(0)).copy());
                return root;
            });
        }

        Checkpoint reload(UUID actor) throws Exception { return new Checkpoint(files, actor); }

        int stock(UUID actor) { return network.snapshot(actor, 0).orElseThrow().support(); }

        NoticeDeliveryEffect effect(UUID guild, UUID tarin, String shortage) {
            var before = network.snapshot(ACTOR, 0).orElseThrow();
            return new NoticeDeliveryEffect(ACTOR, RECEIPT, 1, VILLAGE, "minecraft:overworld", 0, 10, 20,
                    VillageBondType.FORGE, before.need(), before.cyclesCompleted(), 24, 5, true, 100, guild, tarin, shortage);
        }

        void stagePaidDelivery(NoticeDeliveryEffect effect) {
            var d = quests.getPlayerData(ACTOR);
            d.setCurrencyBalance(80);
            d.setTradeRouteInt(VillageBondService.villageKey(0, "completions"), 4);
            d.setTradeRouteString(VillageBondService.villageKey(0, "canonical_id"), VILLAGE.toString());
            d.setTradeRouteString(VillageBondService.villageKey(0, "dimension"), "minecraft:overworld");
            d.setTradeRouteString(OrdinaryDeliveryInventory.COMMITTED, RECEIPT.toString());
            NoticeDeliveryRecovery.remember(d, effect);
        }

        void saveQuest() { save(QuestState.TYPE, quests); }

        <T extends SavedData> void save(SavedDataType<T> type, T data) {
            files.put(path(type), type.codec().encodeStart(ops, data).getOrThrow());
        }

        <T extends SavedData> T load(SavedDataType<T> type) {
            return type.codec().parse(ops, files.get(path(type))).getOrThrow();
        }

        private static Path path(SavedDataType<?> type) { return Path.of(type.id().toString().replace(':', '_')); }
    }
}
