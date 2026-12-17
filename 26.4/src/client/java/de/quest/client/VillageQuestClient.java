package de.quest.client;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.ClientModCompat;
import de.quest.client.config.VillageQuestClientConfig;
import de.quest.client.network.ClientQuestNetworking;
import de.quest.client.hud.QuestTrackerHud;
import de.quest.client.hud.TradeRouteMinimapHud;
import de.quest.client.render.CaravanMerchantEntityRenderer;
import de.quest.client.render.KingdomNpcEntityRenderer;
import de.quest.client.render.PilgrimEntityRenderer;
import de.quest.client.render.QuestMasterEntityRenderer;
import de.quest.client.render.TraitorEntityRenderer;
import de.quest.client.render.WayshrineCrystalRenderer;
import de.quest.client.ui.InventoryJournalTutorialState;
import de.quest.registry.ModEntities;
import de.quest.registry.ModBlockEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.WritableRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.DonkeyRenderer;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.resources.model.EquipmentClientInfo;

public class VillageQuestClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        VillageQuestClientConfig.bootstrap();
        de.quest.client.config.GameplayStats.init();
        ClientModCompat.bootstrap();
        ModelLayerRegistry.registerModelLayer(
                PilgrimEntityRenderer.PILGRIM_LAYER,
                PilgrimEntityRenderer::createModelData
        );
        ModelLayerRegistry.registerModelLayer(
                QuestMasterEntityRenderer.QUEST_MASTER_LAYER,
                QuestMasterEntityRenderer::createModelData
        );
        ModelLayerRegistry.registerModelLayer(
                CaravanMerchantEntityRenderer.CARAVAN_MERCHANT_LAYER,
                CaravanMerchantEntityRenderer::createModelData
        );
        ModelLayerRegistry.registerModelLayer(
                TraitorEntityRenderer.TRAITOR_LAYER,
                TraitorEntityRenderer::createModelData
        );
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.PILGRIM, PilgrimEntityRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.QUEST_MASTER, QuestMasterEntityRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.CARAVAN_MERCHANT, CaravanMerchantEntityRenderer::new);
        ModelLayerRegistry.registerModelLayer(de.quest.client.render.AmbientAdventurerEntityRenderer.LAYER,CaravanMerchantEntityRenderer::createModelData);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.AMBIENT_ADVENTURER,de.quest.client.render.AmbientAdventurerEntityRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.CARAVAN_PACK_MULE, context -> new DonkeyRenderer<>(
                context, EquipmentClientInfo.LayerType.MULE_SADDLE, ModelLayers.MULE_SADDLE,
                DonkeyRenderer.Type.MULE, DonkeyRenderer.Type.MULE_BABY));
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.TRAITOR, TraitorEntityRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.COMPACT_RAIDER, TraitorEntityRenderer::new);
        ModelLayerRegistry.registerModelLayer(KingdomNpcEntityRenderer.LAYER,CaravanMerchantEntityRenderer::createModelData);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.KINGDOM_NPC,KingdomNpcEntityRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.CONSTRUCTION_WORKER,KingdomNpcEntityRenderer::new);
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.COMPACT_MESSENGER, KingdomNpcEntityRenderer::new);
        BlockEntityRenderers.register((WritableRegistry<BlockEntityRendererProvider<?, ?>>) BuiltInClientRegistries.BLOCK_ENTITY_RENDERER,
                ModBlockEntities.GUILD_WAYSHRINE, WayshrineCrystalRenderer::new);
        ClientQuestNetworking.register();
        QuestTrackerHud.register();
        de.quest.client.hud.NpcSpeechHud.register();
        TradeRouteMinimapHud.register();
        InventoryJournalTutorialState.bootstrap();
        var journalKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.village-quest.journal_quests", InputConstants.KEY_J, TradeRouteMinimapHud.keyCategory()));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            boolean open = false;
            while (journalKey.consumeClick()) open = true;
            if (open && client.player != null && client.gui.screen() == null && !journalKey.same(client.options.keyInventory))
                de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.JOURNAL_QUESTS);
        });
    }
}
