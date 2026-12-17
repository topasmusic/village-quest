package de.quest.shrine;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class OrdinaryDeliveryInventoryTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var components=net.minecraft.core.component.DataComponentMap.builder()
                .set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE,64).build();
        Items.COAL.builtInRegistryHolder().bindComponents(components);
        Items.STONE.builtInRegistryHolder().bindComponents(components);
    }

    @Test void exactPlayerPostimageCanBeRefundedOnlyAgainstThePreviousQuestReceipt() {
        var owner = UUID.randomUUID();
        var id = UUID.randomUUID();
        String previous = UUID.randomUUID().toString();
        var registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var proof = new OrdinaryDeliveryInventory.Proof(owner, id, 1, previous, List.of(
                new OrdinaryDeliveryInventory.Change(2, new ItemStack(Items.COAL, 8), ItemStack.EMPTY)));
        var bag = new SimpleContainer(36);
        bag.setItem(1, new ItemStack(Items.STONE, 3));

        var reloaded = OrdinaryDeliveryInventory.Proof.decode(proof.encode(registries), registries, bag.getContainerSize());
        assertEquals(OrdinaryDeliveryInventory.Resolution.ACKNOWLEDGE, reloaded.resolve(owner, 1, id.toString(), bag));
        assertEquals(OrdinaryDeliveryInventory.Resolution.HELD, reloaded.resolve(owner, 1, UUID.randomUUID().toString(), bag));
        assertEquals(OrdinaryDeliveryInventory.Resolution.HELD, reloaded.resolve(UUID.randomUUID(), 1, previous, bag));
        assertEquals(OrdinaryDeliveryInventory.Resolution.HELD, reloaded.resolve(owner, 2, previous, bag));
        assertEquals(OrdinaryDeliveryInventory.Resolution.RESTORE, reloaded.resolve(owner, 1, previous, bag));
        reloaded.restore(bag);
        assertEquals(8, bag.getItem(2).getCount());
        assertEquals(3, bag.getItem(1).getCount());
        assertEquals(OrdinaryDeliveryInventory.Resolution.HELD, reloaded.resolve(owner, 1, previous, bag));
        assertEquals(OrdinaryDeliveryInventory.Resolution.ACKNOWLEDGE, reloaded.resolve(owner, 1, id.toString(), bag));
    }
}
