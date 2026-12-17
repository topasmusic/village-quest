package de.quest.quest;

import de.quest.config.ClientPreferenceService;
import de.quest.data.PlayerQuestData;
import de.quest.ferry.FerryWizard;
import de.quest.ferry.PhaseBAdventure;
import de.quest.hall.HallService;
import de.quest.kingdom.LivingWorldStories;
import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryQuestService;
import de.quest.shrine.VillageIntroRequestService;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Supplemental one-time notices, sampled by the existing quest-availability notifier. */
public final class JourneyOpportunityNotifier {
    private static final String INITIALIZED = "journey.notice.baseline.v2";
    private static final String PREFIX = "journey.offer.";
    private static final List<StoryArcType> STORIES = List.of(StoryArcType.SHADOWS_ON_THE_TRADE_ROAD,
            StoryArcType.SHRINES_BETWEEN_ROADS, StoryArcType.CROWNS_AND_COMPACTS, StoryArcType.ARTIFACT_JOURNEY);

    private JourneyOpportunityNotifier() {}

    public record Offer(String id, Component title, Component next, boolean alreadyUnlocked, boolean available) {}
    record Update(boolean changed, List<Offer> notices) {}

    static boolean manages(StoryArcType arc) {
        return STORIES.contains(arc);
    }

    static boolean observe(ServerLevel world, ServerPlayer player, PlayerQuestData data) {
        if (!player.isAlive() || player.isSpectator() || !data.validProgressGeneration() || !data.storyLanesWritable()
                || VillageIntroRequestService.blocksActions(world, player.getUUID())) return false;
        var offers = new ArrayList<Offer>();
        for (var arc : STORIES) {
            var definition = StoryQuestService.definition(arc);
            boolean started = data.getStoryDiscovered().contains(arc.id()) || data.hasStoryCompleted(arc.id())
                    || StoryQuestService.isActive(world, player.getUUID(), arc);
            boolean unlocked = started || definition.isUnlocked(world, player.getUUID());
            boolean available = !started && unlocked
                    && StoryQuestService.acceptanceBlock(world, player, arc) == StoryQuestService.AcceptanceBlock.NONE;
            offers.add(new Offer(arc.id(), definition.title(), JourneyView.text("notice.questmaster"), unlocked, available));
        }
        FerryWizard.journeyOffers(world, player, data, offers);
        PhaseBAdventure.journeyOffers(player, data, offers);
        LivingWorldStories.journeyOffers(world, player, data, offers);
        HallService.journeyOffers(player, data, offers);

        var update = remember(data, offers, ClientPreferenceService.questAvailableChatNotifications(player));
        if (!update.notices().isEmpty()) player.sendSystemMessage(message(update.notices()), false);
        return update.changed();
    }

    static Update remember(PlayerQuestData data, List<Offer> offers, boolean enabled) {
        boolean baseline = !data.hasMilestoneFlag(INITIALIZED);
        if (baseline) data.setMilestoneFlag(INITIALIZED, true);
        boolean changed = baseline;
        var notices = new ArrayList<Offer>();
        for (var offer : offers) {
            String receipt = PREFIX + offer.id();
            if (data.hasMilestoneFlag(receipt) || !(baseline ? offer.alreadyUnlocked() : offer.available())) continue;
            data.setMilestoneFlag(receipt, true);
            changed = true;
            if (!baseline && enabled) notices.add(offer);
        }
        return new Update(changed, List.copyOf(notices));
    }

    static Component message(List<Offer> notices) {
        var message = JourneyView.text("notice.title").withStyle(ChatFormatting.GOLD);
        int displayed = Math.min(3, notices.size());
        for (int index = 0; index < displayed; index++) {
            var offer = notices.get(index);
            message.append("\n").append(JourneyView.text("notice.entry", offer.title(), offer.next()));
        }
        if (notices.size() > displayed) message.append("\n").append(JourneyView.text("notice.more", notices.size() - displayed));
        return message;
    }
}
