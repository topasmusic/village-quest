package de.quest.kingdom;

import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.shrine.VillageIntroRequestService;
import java.util.UUID;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Optional local topics. The clickable fallback revalidates the current body and evidence. */
public final class LocalStoryConversations {
    private LocalStoryConversations() {}

    public static boolean canAbandon(ServerLevel world, ServerPlayer actor, String id) {
        var data = QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        if (!data.storyLanesWritable()) return false;
        return switch (id) {
            case "special:notice_post_story" -> NoticePostStory.canAbandon(data);
            case "special:regional_masons" -> RegionalMasonsStory.canAbandon(data);
            case "special:regional_road" -> RegionalRoadStory.canAbandon(data);
            case "special:regional_supply" -> RegionalSupplyStory.canAbandon(data);
            case "special:market_place" -> !VillageMarketStoryService.journal(world, actor).isEmpty();
            default -> false;
        };
    }

    public static boolean abandon(ServerLevel world, ServerPlayer actor, String id) {
        if (!canAbandon(world, actor, id)) return false;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        switch (id) {
            case "special:notice_post_story" -> NoticePostStory.abandon(data);
            case "special:regional_masons" -> RegionalMasonsStory.abandon(data);
            case "special:regional_road" -> RegionalRoadStory.abandon(data);
            case "special:regional_supply" -> RegionalSupplyStory.abandon(data);
            case "special:market_place" -> VillageMarketStoryService.abandon(data);
            default -> { return false; }
        }
        quests.setDirty();
        return true;
    }

    static Component invitation(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc, KingdomPersonRegistry.View person) {
        if (!local(world, actor, npc, person)) return null;
        var state = LivingKingdomsState.get(world.getServer());
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        var board = NoticePostStory.talk(world, state, data, person);
        var road = board == null ? RegionalRoadStory.talk(world, actor, state, quests, data, person) : null;
        var supply = RegionalSupplyStory.talk(world, actor, state, quests, data, person);
        var masons = RegionalMasonsStory.talk(world, actor, state, data, person);
        var topics = Component.empty();
        for (var option : de.quest.ferry.PhaseBAdventure.topics(actor,data,person.role(),person.village()))
            topics.append(link(npc,option.id(),option.title()));
        for (var option : de.quest.hall.HallService.topics(actor,data,person.role(),person.village()))
            topics.append(link(npc,option.id(),option.label()));
        if (board != null) topics.append(storyLink(npc,"board",NoticePostStory.t("ask"),
                board.next()!=null && board.next().complete() && !board.next().recalled()));
        if (road != null) topics.append(storyLink(npc,"road",RegionalRoadStory.t("ask"),road.next()!=null
                && (road.next().stage()==RegionalRoadStory.Stage.DONE_REPORT || road.next().stage()==RegionalRoadStory.Stage.DONE_FREIGHT)));
        if (supply != null) topics.append(storyLink(npc,"supply",RegionalSupplyStory.t("ask"),supply.mark()!=0));
        if (masons != null) topics.append(storyLink(npc,"masons",RegionalMasonsStory.t("ask"),
                masons.next()!=null && masons.next().stage()==RegionalMasonsStory.Stage.HEARD));
        for (var option : FerryCouncil.options(world, actor, data, person)) {
            var label = option.label().copy();
            if (!option.requirement().getString().isEmpty())
                label.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(option.requirement())));
            topics.append(link(npc, option.topic(), label));
        }
        return topics.getSiblings().isEmpty() ? null : topics;
    }

    private static Component link(KingdomNpcEntity npc, String topic, Component label) {
        return Component.literal(" ").append(label.copy().withStyle(s -> s.withColor(0x78B8CC)
                .withClickEvent(new ClickEvent.RunCommand("/vq local_story " + npc.getUUID() + " " + topic))));
    }

    private static Component storyLink(KingdomNpcEntity npc,String topic,Component label,boolean ready) {
        return ready?link(npc,topic+"_return",Component.translatable("screen.village-quest.questmaster.action.turn_in"))
                :link(npc,topic,label);
    }

    public static boolean command(ServerPlayer actor, String speaker) {
        return command(actor, speaker, "legacy");
    }

    public static boolean command(ServerPlayer actor, String speaker, String topic) {
        if (actor == null || !(actor.level() instanceof ServerLevel world) || !world.getServer().isSameThread()) return false;
        UUID id;
        try { id = UUID.fromString(speaker); }
        catch (IllegalArgumentException invalid) { return false; }
        if (!(world.getEntity(id) instanceof KingdomNpcEntity npc) || !id.equals(npc.getUUID())) return false;
        var person = KingdomNpcService.available(world, npc).orElse(null);
        if (topic.startsWith("lw2_")) return LivingWorldStories.command(world, actor, npc, person, topic);
        if (!local(world, actor, npc, person) || KingdomNpcService.refuses(world, actor, npc)) return false;
        var state = LivingKingdomsState.get(world.getServer());
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        if (topic.startsWith("hall_")) return de.quest.hall.HallService.discuss(actor,data,person.role(),person.village(),topic);
        if (topic.equals("phase_report") || topic.equals("phase_report_back")) {
            var available=de.quest.ferry.PhaseBAdventure.reportAvailable(actor,data,person.role(),person.village());
            if (!available) return false;
            if (topic.equals("phase_report_back")) {
                var menu=InnQuestChoices.menu(invitation(world,actor,npc,person),true);
                if (menu==null) return false;
                QuestActionDialogs.send(actor,menu,npc);
                return true;
            }
            var title=de.quest.ferry.PhaseBAdventure.tr("journey.kingdom");
            var dialogue=title.copy().append("\n").append(de.quest.ferry.PhaseBAdventure.tr("report.question"))
                    .append("\n").append(de.quest.ferry.PhaseBAdventure.tr("report.hint"))
                    .append("\n").append(de.quest.ferry.PhaseBAdventure.tr("report.reward"));
            if (CrownCompactsProgress.kingdom(data)!=null)
                dialogue.append("\n").append(de.quest.ferry.PhaseBAdventure.tr("report.share_info"));
            var choices=new java.util.ArrayList<de.quest.network.InnQuestChoicesPayload.Choice>();
            for (String idChoice:java.util.List.of("remembrance","vigilance","renewal")) {
                var label=de.quest.ferry.PhaseBAdventure.tr("choice."+idChoice).copy()
                        .withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(
                                de.quest.ferry.PhaseBAdventure.tr("choice."+idChoice+".detail"))));
                choices.add(new de.quest.network.InnQuestChoicesPayload.Choice(label,
                        "/vq local_story "+npc.getUUID()+" phase_decide_"+idChoice,false));
            }
            choices.add(new de.quest.network.InnQuestChoicesPayload.Choice(de.quest.ferry.PhaseBAdventure.tr("report.back"),
                    "/vq local_story "+npc.getUUID()+" phase_report_back",false,
                    de.quest.network.InnQuestChoicesPayload.Kind.INFO));
            QuestActionDialogs.send(actor,new de.quest.network.InnQuestChoicesPayload(npc.getDisplayName(),dialogue,
                    NpcPortrait.texture(npc),choices,true),npc);
            return true;
        }
        if (topic.startsWith("phase_")) {
            var town = state.village(person.village()).orElse(null);
            return town != null && de.quest.ferry.PhaseBAdventure.discuss(actor,person.role(),town.id(),town.arrival(),topic);
        }
        if (topic.startsWith("ferry.")) return FerryCouncil.discuss(world, actor, npc, person, data, topic);
        topic=switch (topic) {
            case "board_return", "road_return", "supply_return", "masons_return" -> topic.substring(0,topic.length()-7);
            default -> topic;
        };
        if (topic.equals("masons")) {
            var masons = RegionalMasonsStory.talk(world, actor, state, data, person);
            if (masons == null) return unavailable(actor);
            if (!NpcSpeechService.topic(world, actor, npc, masons.line())) return false;
            if (masons.next() != null) { RegionalMasonsStory.save(data, masons.next()); quests.setDirty(); }
            de.quest.reward.StoryRewardService.awardAtTurnIn(actor,de.quest.reward.StoryReward.MASONS_PLAQUE);
            return true;
        }
        if (topic.equals("supply")) {
            var supply = RegionalSupplyStory.talk(world, actor, state, quests, data, person);
            if (supply == null) return unavailable(actor);
            if (!NpcSpeechService.topic(world, actor, npc, supply.line())) return false;
            RegionalSupplyStory.heard(data, supply);
            if (supply.next() != null || supply.mark() != 0) quests.setDirty();
            return true;
        }
        var board = topic.equals("legacy") || topic.equals("board") ? NoticePostStory.talk(world, state, data, person) : null;
        if (board != null) {
            if (!NpcSpeechService.topic(world, actor, npc, board.line())) return false;
            if (board.next() != null) { NoticePostStory.save(data, board.next()); quests.setDirty(); }
            de.quest.reward.StoryRewardService.awardAtTurnIn(actor,de.quest.reward.StoryReward.HISTORIC_GUILD_SIGN);
            return true;
        }
        var road = topic.equals("legacy") || topic.equals("road") ? RegionalRoadStory.talk(world, actor, state, quests, data, person) : null;
        if (road == null) return unavailable(actor);
        if (!NpcSpeechService.topic(world, actor, npc, road.line())) return false;
        if (road.next() != null) { RegionalRoadStory.save(data, road.next()); quests.setDirty(); }
        de.quest.reward.StoryRewardService.awardAtTurnIn(actor,de.quest.reward.StoryReward.COURIER_PAY);
        return true;
    }

    private static boolean unavailable(ServerPlayer actor) {
        actor.sendSystemMessage(RegionalRoadStory.t("unavailable"));
        return false;
    }

    public static boolean local(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc, KingdomPersonRegistry.View person) {
        if (world != world.getServer().overworld() || !world.getServer().isSameThread() || actor.level() != world
                || person == null || person.visit() != null || person.guest() >= 0 || actor.isSpectator()
                || !actor.isAlive() || actor.isRemoved() || !npc.isAlive() || npc.isRemoved() || npc.isSleeping()
                || npc.hurtTime > 0 || npc.getTarget() != null || actor.distanceToSqr(npc) > 36 || !actor.hasLineOfSight(npc)
                || !world.hasChunkAt(npc.blockPosition()) || !world.isPositionEntityTicking(npc.blockPosition())
                || VillageIntroRequestService.blocksActions(world, actor.getUUID())) return false;
        var state = LivingKingdomsState.get(world.getServer());
        return !state.readOnly() && state.anchors().official(person.village(), person.role().anchor)
                .filter(a -> a.position().distSqr(npc.blockPosition()) <= 256 && world.hasChunkAt(a.position())
                        && state.anchors().mayContinue(a.id(), world.getGameTime())).isPresent();
    }
}
