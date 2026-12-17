package de.quest.quest;

import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import de.quest.network.JournalArchivePayload;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.pilgrim.PilgrimContractType;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.weekly.WeeklyQuestGenerator;
import de.quest.quest.weekly.WeeklyQuestService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;

/** Display history recorded alongside authoritative completion. It never unlocks or pays a quest. */
public final class QuestCompletionHistory {
    private static final String PREFIX=PersonalResetReceipts.PREFIX+"journal.completed.";
    private QuestCompletionHistory() {}

    public static void record(PlayerQuestData data,String id) {
        if (!TrackerEntry.validId(id)) throw new IllegalArgumentException("Invalid quest identity");
        String key=PREFIX+id;
        int count=data.getTradeRouteInt(key);
        if (count<Integer.MAX_VALUE) data.setTradeRouteInt(key,count+1);
    }

    public static String key(String family,Enum<?> type) {
        return family+":"+type.name().toLowerCase(Locale.ROOT);
    }

    public static int count(PlayerQuestData data,String id) { return data.getTradeRouteInt(PREFIX+id); }

    static List<JournalArchivePayload.Entry> entries(PlayerQuestData data) {
        var entries=new ArrayList<JournalArchivePayload.Entry>();
        for (var type:DailyQuestService.DailyQuestType.values()) {
            add(entries,data,key("daily",type),DailyQuestService.journalTitle(type),
                    data.getDailyChoice()==type && data.getLastRewardDay()!=PlayerQuestData.UNSET_DAY
                            && data.getDailyChoiceDay()==data.getLastRewardDay());
            add(entries,data,key("daily:bonus",type),DailyQuestService.journalTitle(type),
                    data.getBonusChoice()==type && data.getBonusRewardDay()!=PlayerQuestData.UNSET_DAY
                            && data.getBonusChoiceDay()==data.getBonusRewardDay());
        }
        for (var type:WeeklyQuestService.WeeklyQuestType.values()) {
            var definition=WeeklyQuestGenerator.definition(type);
            if (definition!=null)
                add(entries,data,key("weekly",type),definition.title(),data.getWeeklyCompleted().contains(type.name()));
        }
        for (var type:PilgrimContractType.values())
            add(entries,data,key("pilgrim",type),PilgrimContractService.title(type),PilgrimContractService.recordedCompletion(data,type));
        for (var arc:de.quest.quest.story.StoryArcType.values())
            for (int chapter=1;chapter<=arc.chapterCount();chapter++) {
                String id="story:"+arc.id()+":"+chapter;
                boolean saved=data.getStoryChapterProgress(arc.id())>=chapter;
                if (!saved && count(data,id)==0) continue;
                var title=arc==de.quest.quest.story.StoryArcType.FERRY_ROAD
                        ? de.quest.ferry.FerryDiscovery.text("title") : Component.translatable("quest.village-quest.story."+arc.id()+".title");
                add(entries,data,id,Component.translatable("screen.village-quest.journal.archived_chapter",title,chapter),saved);
            }
        add(entries,data,"special:friend:simon_herbs",
                Component.translatable("quest.village-quest.friends.simon.herbs.title"),false);
        for (var story:de.quest.guildtown.GuildTownStory.values())
            add(entries,data,"story:local:"+story.key(),story.title(),de.quest.guildtown.GuildTownProgress.storyCompleted(data,story));
        for (var commission:de.quest.guildtown.GuildTownCommission.values())
            add(entries,data,"story:commission:"+commission.key(),commission.title(),
                    de.quest.guildtown.GuildTownProgress.commissionCompleted(data,commission));
        return List.copyOf(entries);
    }

    private static void add(List<JournalArchivePayload.Entry> entries,PlayerQuestData data,
                            String id,Component title,boolean legacyProof) {
        int count=count(data,id);
        if (count>0 || legacyProof) entries.add(new JournalArchivePayload.Entry(id,title,count));
    }
}
