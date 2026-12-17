package de.quest.reward;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class RewardItemDeliveryTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Items.GOLDEN_CARROT.builtInRegistryHolder().bindComponents(
                DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build());
    }

    private static final class Slot extends SimpleContainer {
        Slot() { super(1); }
        void insert(ItemStack stack) { stack.setCount(addItem(stack).getCount()); }
    }

    private static final class Storage implements RewardItemDelivery.Storage {
        final UUID actor = UUID.randomUUID();
        final RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        final Slot inventory = new Slot();
        PlayerRewardState state = new PlayerRewardState();
        CompoundTag proof, quests = new CompoundTag(), player = new CompoundTag();
        int crashAt, boundaries;
        boolean losePlayerSaveConfirmation;

        Storage() {
            state.pending(RewardItems.encode(registries, List.of(new ItemStack(Items.GOLDEN_CARROT, 12))));
            inventory.setItem(0, new ItemStack(Items.GOLDEN_CARROT, 60));
            saveQuests();
            savePlayer();
            boundaries = 0;
        }

        public CompoundTag proof() { return proof; }
        public void proof(CompoundTag value) { proof = value; }
        public boolean saveQuests() {
            if (++boundaries == crashAt) throw new AbruptStop();
            quests = state.toNbt();
            return true;
        }
        public boolean savePlayer() {
            if (++boundaries == crashAt) throw new AbruptStop();
            var saved = new CompoundTag();
            saved.put("bag", ItemStack.OPTIONAL_CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries),
                    inventory.getItem(0)).getOrThrow());
            if (proof != null) saved.put("proof", proof.copy());
            player = saved;
            return !losePlayerSaveConfirmation;
        }
        int claim() {
            return RewardItemDelivery.deliver(state, actor, inventory, registries, inventory::insert, this, rods -> fail()).delivered();
        }
        void reload() {
            state = PlayerRewardState.fromNbt(quests);
            proof = player.getCompound("proof").map(CompoundTag::copy).orElse(null);
            inventory.setItem(0, ItemStack.OPTIONAL_CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, registries),
                    player.getCompoundOrEmpty("bag")).getOrThrow());
            crashAt = 0;
        }
    }

    private static final class AbruptStop extends Error {}

    @Test void anUnconfirmedPlayerWriteDoesNotExposeItemsAndItsDurableReceiptIsReconciledOnReload() {
        var storage = new Storage();
        storage.losePlayerSaveConfirmation = true;
        assertEquals(0, storage.claim());
        assertEquals(60, storage.inventory.getItem(0).getCount());
        assertEquals(12, RewardItems.decode(storage.registries, storage.state.pending().getFirst()).getCount());

        storage.reload();
        storage.losePlayerSaveConfirmation = false;
        assertEquals(4, storage.claim());
        assertEquals(64, storage.inventory.getItem(0).getCount());
        assertEquals(8, RewardItems.decode(storage.registries, storage.state.pending().getFirst()).getCount());
        assertEquals(0, storage.claim());
    }

    @Test void interruptionAtEverySeparateSaveKeepsLegacyClaimAndPartialDeliveryExactlyOnce() {
        for (int boundary = 1; boundary <= 3; boundary++) {
            var storage = new Storage();
            storage.crashAt = boundary;
            assertThrows(AbruptStop.class, storage::claim);
            storage.reload();
            storage.claim();
            assertEquals(64, storage.inventory.getItem(0).getCount());
            var remaining = storage.state.pending();
            assertEquals(8, RewardItems.decode(storage.registries, remaining.getFirst()).getCount());
            assertEquals(0, storage.claim(), "Full inventory must leave the remainder claimable");
            storage.inventory.setItem(0, ItemStack.EMPTY);
            assertEquals(8, storage.claim());
            storage.reload();
            assertEquals(8, storage.inventory.getItem(0).getCount());
            assertTrue(storage.state.pending().isEmpty());
            assertEquals(0, storage.claim());
        }
    }

    @Test void equalStacksKeepTheirOwnDeliveryAmountsAndSurviveReload() {
        var storage = new Storage();
        storage.state.pending(RewardItems.encode(storage.registries,List.of(
                new ItemStack(Items.GOLDEN_CARROT,2),new ItemStack(Items.GOLDEN_CARROT,12))));
        var result=RewardItemDelivery.deliver(storage.state, storage.actor, storage.inventory, storage.registries,
                storage.inventory::insert, storage, rods -> fail());
        assertEquals(2,result.deliveredAt(0));
        assertEquals(2,result.deliveredAt(1));
        storage.reload();
        assertEquals(10,RewardItems.decode(storage.registries,storage.state.pending().getFirst()).getCount());
        assertEquals(0,storage.claim());
    }

    @Test void newTurnInUsesLimitedSpaceAndKeepsOlderClaimAcrossReload() {
        var storage=new Storage();
        storage.state.pending(RewardItems.encode(storage.registries,List.of(
                new ItemStack(Items.GOLDEN_CARROT,12),new ItemStack(Items.GOLDEN_CARROT,5))));
        var result=RewardItemDelivery.deliver(storage.state,storage.actor,storage.inventory,storage.registries,
                storage.inventory::insert,storage,rods -> fail(),1,2);
        assertEquals(0,result.deliveredAt(0));
        assertEquals(4,result.deliveredAt(1));
        storage.reload();
        assertEquals(64,storage.inventory.getItem(0).getCount());
        assertEquals(List.of(12,1),storage.state.pending().stream()
                .map(item -> RewardItems.decode(storage.registries,item).getCount()).toList());
        assertEquals(0,storage.claim());
        storage.inventory.setItem(0,ItemStack.EMPTY);
        assertEquals(13,storage.claim());
        assertEquals(0,storage.claim());
    }
}
