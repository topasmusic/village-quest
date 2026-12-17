package de.quest.quest.special;

import de.quest.archive.GuildArchiveService;
import de.quest.archive.GuildArchiveService.ArchiveItem;
import de.quest.reward.StoryRewardService;
import de.quest.reward.VanillaRewardService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

final class RelicQuestCompletion {
    private RelicQuestCompletion() {}

    static Optional<List<ItemStack>> queue(ServerLevel world,ServerPlayer player,ArchiveItem type,ItemStack relic,ItemStack extra) {
        var data=de.quest.data.QuestState.get(world.getServer()).getPlayerData(player.getUUID());
        boolean issued=GuildArchiveService.wasIssued(data,type);
        int count=(issued?0:1)+(extra.isEmpty()?0:1);
        if (count==0) return Optional.of(List.of());
        if (!VanillaRewardService.state(world,player.getUUID()).canEnqueue(count)) {
            player.sendSystemMessage(Component.translatable("quest.village-quest.reward.queue_full"),true);
            return Optional.empty();
        }
        var goods=new ArrayList<ItemStack>(count);
        if (!issued) goods.add(GuildArchiveService.issueInitial(world,player,type,relic));
        if (!extra.isEmpty()) goods.add(extra);
        if (!FriendsQuestService.enqueue(world,player,goods)) return Optional.empty();
        return Optional.of(List.copyOf(goods));
    }

    static void finish(ServerLevel world,ServerPlayer player,Component title,String key,List<ItemStack> goods) {
        if (goods.isEmpty()) {
            StoryRewardService.present(player,Component.translatable("quest.village-quest.reward.quest_complete",title),
                    List.of(Component.translatable("quest.village-quest.reward.already_earned")),List.of(),true);
            return;
        }
        var delivery=VanillaRewardService.deliverQuestItems(world,player,goods.size());
        var rows=new ArrayList<>(StoryRewardService.queuedRows(delivery,Component.empty()));
        if (!rows.isEmpty()) {
            var first=rows.getFirst();
            if (first.icon().getItem() != net.minecraft.world.item.Items.NETHERITE_INGOT)
                rows.set(0,StoryRewardService.rewardRow(first.icon(),
                        Component.translatable("quest.village-quest.special."+key+".completed.2"),first.delivered()));
        }
        present(player,title,key,rows);
    }

    static void present(ServerPlayer player,Component title,String key,List<de.quest.network.StoryRewardOverviewPayload.RewardRow> rows) {
        StoryRewardService.present(player,Component.translatable("quest.village-quest.reward.quest_complete",title),
                List.of(Component.translatable("quest.village-quest.special."+key+".completed.1")),rows,true);
    }
}
