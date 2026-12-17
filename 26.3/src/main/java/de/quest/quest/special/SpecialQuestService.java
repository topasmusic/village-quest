package de.quest.quest.special;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.PilgrimEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import java.util.UUID;

public final class SpecialQuestService {
    public static final int TOTAL_SPECIAL_QUESTS = 15;

    private SpecialQuestService() {}

    public static java.util.List<de.quest.network.JournalArchivePayload.Entry> archive(ServerLevel world,UUID player) {
        var result=new java.util.ArrayList<de.quest.network.JournalArchivePayload.Entry>();
        archived(result,"special:relic","special.shards.title",ShardRelicQuestService.isCompleted(world,player));
        archived(result,"special:merchant_seal","special.merchant.title",MerchantSealQuestService.isCompleted(world,player));
        archived(result,"special:shepherd_flute","special.flute.title",ShepherdFluteQuestService.isCompleted(world,player));
        archived(result,"special:apiarist_smoker","special.apiarist_smoker.title",ApiaristSmokerQuestService.isCompleted(world,player));
        archived(result,"special:surveyor_compass","special.surveyor_compass.title",SurveyorCompassQuestService.isCompleted(world,player));
        archived(result,"special:raphael","raphael.title",RaphaelQuestService.progress(world,player).earned());
        var friends=FriendsQuestService.progress(world,player);
        for(String who:java.util.List.of("simon","lutte","marius"))
            for(int stage=1;stage<=Math.min(3,friends.stage(who));stage++)
                archived(result,"special:friend:"+who+":"+stage,"friends."+who+"."+stage+".title",true);
        return java.util.List.copyOf(result);
    }

    private static void archived(java.util.List<de.quest.network.JournalArchivePayload.Entry> entries,
                                 String id,String title,boolean completed) {
        if(completed) entries.add(new de.quest.network.JournalArchivePayload.Entry(id,
                net.minecraft.network.chat.Component.translatable("quest.village-quest."+title)));
    }

    public static java.util.List<de.quest.quest.JournalActiveQuest> journalEntries(ServerLevel world,UUID player) {
        var entries=new java.util.ArrayList<de.quest.quest.JournalActiveQuest>();
        add(entries,"relic",ShardRelicQuestService.openStatus(world,player));
        add(entries,"merchant_seal",MerchantSealQuestService.openStatus(world,player));
        add(entries,"shepherd_flute",ShepherdFluteQuestService.openStatus(world,player));
        add(entries,"apiarist_smoker",ApiaristSmokerQuestService.openStatus(world,player));
        add(entries,"surveyor_compass",SurveyorCompassQuestService.openStatus(world,player));
        var friends=FriendsQuestService.progress(world,player);
        for (int guest=0;guest<3;guest++) {
            String who=FriendsQuestUiService.who(guest);
            if (!friends.active(who)) continue;
            var online=world.getServer().getPlayerList().getPlayer(player);
            int stage=friends.stage(who);
            String quest=who+"."+(stage+1);
            var title=FriendsQuestService.tr(quest+".title");
            var details=new java.util.ArrayList<>(FriendsQuestService.lines(world,online,friends,who));
            details.add(guestGiver(guest));
            details.add(Component.translatable("screen.village-quest.questmaster.rewards"));
            boolean paid=de.quest.data.PersonalResetReceipts.friendPaid(data(world,player),who,stage);
            details.add(paid?Component.translatable("message.village-quest.personal_reset.replay"):FriendsQuestService.tr(quest+".reward"));
            if (!paid && !(who.equals("lutte") && stage==2))
                for (var item:FriendsQuestRewards.create(world.registryAccess(),who,stage+1,false,player).items())
                    details.add(de.quest.reward.StoryRewardService.itemPreview(item));
            entries.add(new de.quest.quest.JournalActiveQuest(new de.quest.quest.TrackerEntry("special:friend:"+who,"special",title,
                    FriendsQuestService.shortObjective(online,friends,who)),details,-1));
        }
        if(friends.number("simon.herbs")==1) entries.add(new de.quest.quest.JournalActiveQuest(new de.quest.quest.TrackerEntry(
                "special:friend:simon_herbs","special",net.minecraft.network.chat.Component.translatable("quest.village-quest.friends.simon.herbs.title"),
                FriendsQuestService.shortObjective(world.getServer().getPlayerList().getPlayer(player),friends,"simon")),
                java.util.List.of(FriendsQuestService.tr("simon.herbs.objective"),guestGiver(1),
                        Component.translatable("screen.village-quest.questmaster.rewards"),
                        FriendsQuestService.tr("simon.herbs.reward"),de.quest.reward.StoryRewardService.itemPreview(
                                FriendsQuestRewards.create(world.registryAccess(),"simon",3,true,player).items().getFirst())),-1));
        var raphael = RaphaelQuestService.journal(world, player);
        if (raphael != null) entries.add(raphael);
        return java.util.List.copyOf(entries);
    }
    public static boolean canAbandon(ServerLevel world, ServerPlayer player, String id) {
        var data = data(world, player.getUUID());
        return switch (id) {
            case "special:relic" -> ShardRelicQuestService.canAbandon(world, player);
            case "special:merchant_seal" -> unfinished(data.getMerchantSealQuestStage());
            case "special:shepherd_flute" -> unfinished(data.getShepherdFluteQuestStage());
            case "special:apiarist_smoker" -> unfinished(data.getApiaristSmokerQuestStage());
            case "special:surveyor_compass" -> unfinished(data.getSurveyorCompassQuestStage());
            default -> false;
        };
    }

    private static boolean unfinished(RelicQuestStage stage) {
        return stage == RelicQuestStage.ACTIVE || stage == RelicQuestStage.READY;
    }

    public static boolean abandon(ServerLevel world, ServerPlayer player, String id) {
        if (!canAbandon(world, player, id)) return false;
        var data = data(world, player.getUUID());
        switch (id) {
            case "special:relic" -> { return ShardRelicQuestService.abandon(world, player); }
            case "special:merchant_seal" -> data.resetMerchantSealQuest();
            case "special:shepherd_flute" -> ShepherdFluteQuestService.abandon(data);
            case "special:apiarist_smoker" -> data.resetApiaristSmokerQuest();
            case "special:surveyor_compass" -> SurveyorCompassQuestService.abandon(world, player, data);
            default -> { return false; }
        }
        QuestState.get(world.getServer()).setDirty();
        de.quest.questmaster.QuestMasterUiService.refreshIfOpen(world, player);
        return true;
    }

    static Component guestGiver(int guest) {
        return Component.translatable("screen.village-quest.journal.quest_giver",
                de.quest.caravan.NpcNames.guest(de.quest.caravan.NpcNames.GUESTS.get(guest)));
    }

    private static void add(java.util.List<de.quest.quest.JournalActiveQuest> entries,String id,SpecialQuestStatus status) {
        if(status!=null) {
            String prefix=switch(id) {
                case "relic" -> "shards";case "merchant_seal" -> "merchant";case "shepherd_flute" -> "flute";
                default -> id;
            };
            var details=new java.util.ArrayList<net.minecraft.network.chat.Component>(status.lines());
            var reward=switch (id) {
                case "relic" -> de.quest.registry.ModItems.STARREACH_RING;
                case "merchant_seal" -> de.quest.registry.ModItems.MERCHANT_SEAL;
                case "shepherd_flute" -> de.quest.registry.ModItems.SHEPHERD_FLUTE;
                case "apiarist_smoker" -> de.quest.registry.ModItems.APIARISTS_SMOKER;
                default -> de.quest.registry.ModItems.SURVEYORS_COMPASS;
            };
            details.add(net.minecraft.network.chat.Component.translatable("screen.village-quest.journal.quest_giver",
                    net.minecraft.network.chat.Component.translatable("entity.village-quest.quest_master")));
            details.add(de.quest.reward.StoryRewardService.itemPreview(new ItemStack(reward)));
            details.add(net.minecraft.network.chat.Component.translatable("quest.village-quest.special."+prefix+".completed.2"));
            entries.add(new de.quest.quest.JournalActiveQuest(new de.quest.quest.TrackerEntry("special:"+id,"special",status.title(),
                    de.quest.quest.QuestShortObjective.current(status.lines())),details,-1));
        }
    }

    private static PlayerQuestData data(ServerLevel world, UUID playerId) {
        return QuestState.get(world.getServer()).getPlayerData(playerId);
    }

    public static boolean hasPendingOffer(ServerLevel world, UUID playerId) {
        return world != null
                && playerId != null
                && data(world, playerId).getPendingSpecialOfferKind() != null;
    }

    public static boolean handleQuestMasterInteraction(ServerLevel world, ServerPlayer player, boolean skipOffers) {
        return ShardRelicQuestService.handleQuestMasterInteraction(world, player, skipOffers)
                || MerchantSealQuestService.handleQuestMasterInteraction(world, player, skipOffers)
                || ShepherdFluteQuestService.handleQuestMasterInteraction(world, player, skipOffers)
                || ApiaristSmokerQuestService.handleQuestMasterInteraction(world, player, skipOffers)
                || SurveyorCompassQuestService.handleQuestMasterInteraction(world, player, skipOffers);
    }

    public static boolean acceptPendingOffer(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return false;
        }
        UUID playerId = player.getUUID();
        if (ShardRelicQuestService.consumePendingSpecialOffer(world, playerId)) {
            return ShardRelicQuestService.acceptSpecialQuest(world, player);
        }
        if (data(world, playerId).getPendingSpecialOfferKind() == SpecialQuestKind.MERCHANT_SEAL) {
            return MerchantSealQuestService.acceptQuest(world, player);
        }
        if (data(world, playerId).getPendingSpecialOfferKind() == SpecialQuestKind.SHEPHERD_FLUTE) {
            return ShepherdFluteQuestService.acceptQuest(world, player);
        }
        if (data(world, playerId).getPendingSpecialOfferKind() == SpecialQuestKind.APIARIST_SMOKER) {
            return ApiaristSmokerQuestService.acceptQuest(world, player);
        }
        if (data(world, playerId).getPendingSpecialOfferKind() == SpecialQuestKind.SURVEYOR_COMPASS) {
            return SurveyorCompassQuestService.acceptQuest(world, player);
        }
        return false;
    }

    public static int discoveredCount(ServerLevel world, UUID playerId) {
        int count = 0;
        if (ShardRelicQuestService.isDiscovered(world, playerId)) {
            count++;
        }
        if (MerchantSealQuestService.isDiscovered(world, playerId)) {
            count++;
        }
        if (ShepherdFluteQuestService.isDiscovered(world, playerId)) {
            count++;
        }
        if (ApiaristSmokerQuestService.isDiscovered(world, playerId)) {
            count++;
        }
        if (SurveyorCompassQuestService.isDiscovered(world, playerId)) {
            count++;
        }
        if (RaphaelQuestService.progress(world, playerId).state() > 0) count++;
        return count + FriendsQuestService.discovered(FriendsQuestService.progress(world, playerId));
    }

    public static int completedCount(ServerLevel world, UUID playerId) {
        int count = 0;
        if (ShardRelicQuestService.isCompleted(world, playerId)) {
            count++;
        }
        if (MerchantSealQuestService.isCompleted(world, playerId)) {
            count++;
        }
        if (ShepherdFluteQuestService.isCompleted(world, playerId)) {
            count++;
        }
        if (ApiaristSmokerQuestService.isCompleted(world, playerId)) {
            count++;
        }
        if (SurveyorCompassQuestService.isCompleted(world, playerId)) {
            count++;
        }
        if (RaphaelQuestService.progress(world, playerId).state() == 2) count++;
        return count + FriendsQuestService.completed(FriendsQuestService.progress(world, playerId));
    }

    public static int activeCount(ServerLevel world, UUID playerId) {
        int count = 0;
        if (ShardRelicQuestService.isActive(world, playerId)) {
            count++;
        }
        if (MerchantSealQuestService.isActive(world, playerId)) {
            count++;
        }
        if (ShepherdFluteQuestService.isActive(world, playerId)) {
            count++;
        }
        if (ApiaristSmokerQuestService.isActive(world, playerId)) {
            count++;
        }
        if (SurveyorCompassQuestService.isActive(world, playerId)) {
            count++;
        }
        if (RaphaelQuestService.progress(world, playerId).active()) count++;
        return count + FriendsQuestService.active(FriendsQuestService.progress(world, playerId));
    }

    public static SpecialQuestStatus openStatus(ServerLevel world, UUID playerId) {
        SpecialQuestStatus status = ShardRelicQuestService.openStatus(world, playerId);
        if (status != null) {
            return status;
        }
        status = MerchantSealQuestService.openStatus(world, playerId);
        if (status != null) {
            return status;
        }
        status = ShepherdFluteQuestService.openStatus(world, playerId);
        if (status != null) {
            return status;
        }
        status = ApiaristSmokerQuestService.openStatus(world, playerId);
        if (status != null) {
            return status;
        }
        status = SurveyorCompassQuestService.openStatus(world, playerId);
        return status != null ? status : FriendsQuestService.openStatus(world, playerId);
    }

    public static void onServerTick(MinecraftServer server) {
        FriendsQuestService.onServerTick(server);
        ShardRelicQuestService.onServerTick(server);
        ShepherdFluteQuestService.onServerTick(server);
        ApiaristSmokerQuestService.onServerTick(server);
        SurveyorCompassQuestService.onServerTick(server);
    }

    public static InteractionResult onUseBlock(ServerLevel world, ServerPlayer player, BlockPos pos) {
        return ShardRelicQuestService.onUseBlock(world, player, pos);
    }

    public static boolean allowBlockBreak(ServerLevel world, ServerPlayer player, BlockPos pos) {
        return ShardRelicQuestService.allowBlockBreak(world, player, pos);
    }

    public static void onBlockBreak(ServerLevel world, ServerPlayer player, BlockPos pos, BlockState state) {
        ShardRelicQuestService.onBlockBreak(world, player, pos, state);
        SurveyorCompassQuestService.onBlockBreak(world, player, pos, state);
    }

    public static void onTrackedItemPickup(ServerLevel world, ServerPlayer player, ItemStack stack, int count) {
        ShardRelicQuestService.onTrackedItemPickup(world, player, stack, count);
        ShepherdFluteQuestService.onTrackedItemPickup(world, player, stack, count);
        SurveyorCompassQuestService.onTrackedItemPickup(world, player, stack, count);
    }

    public static InteractionResult onUseEntity(ServerLevel world, ServerPlayer player, InteractionHand hand, Entity entity, ItemStack stack) {
        if (entity instanceof PilgrimEntity pilgrim) {
            InteractionResult sealResult = MerchantSealQuestService.tryUseOnPilgrim(world, player, pilgrim, stack);
            if (sealResult != InteractionResult.PASS) {
                return sealResult;
            }
        }
        if (entity instanceof WanderingTrader trader) {
            InteractionResult sealResult = MerchantSealQuestService.tryUseOnWanderingTrader(world, player, trader, stack);
            if (sealResult != InteractionResult.PASS) {
                return sealResult;
            }
        }
        return ShepherdFluteQuestService.onEntityUse(world, player, entity, stack);
    }

    public static void onVillagerTrade(ServerLevel world, ServerPlayer player, ItemStack stack) {
        MerchantSealQuestService.onVillagerTrade(world, player, stack);
    }

    public static void onAnimalLove(ServerLevel world, ServerPlayer player, Animal animal) {
        ShepherdFluteQuestService.onAnimalLove(world, player, animal);
        ApiaristSmokerQuestService.onAnimalLove(world, player, animal);
    }

    public static void onAnimalTamed(ServerLevel world, ServerPlayer player, TamableAnimal animal) {
        ShepherdFluteQuestService.onAnimalTamed(world, player, animal);
    }

    public static void onBeeNestInteract(ServerLevel world, ServerPlayer player, BlockState state, ItemStack stack) {
        ApiaristSmokerQuestService.onBeeNestInteract(world, player, state, stack);
    }

    public static void onPilgrimPurchase(ServerLevel world, ServerPlayer player, String offerId) {
        MerchantSealQuestService.onPilgrimPurchase(world, player, offerId);
    }

}
