package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.shrine.VillageIntroRequestService;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Local conversations about a village's market and its recorded outcome. */
public final class VillageMarketStoryService {
    private static final String TEXT = "message.village-quest.market_story.";
    private static final String FOLLOWED = "market_story.followed";
    private static final int OFFER = 4, UPDATE = 5;

    record Dialogue(Component line, Component action, int marker) {}

    private VillageMarketStoryService() {}

    static Dialogue dialogue(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc,
                             KingdomPersonRegistry.View person, PlayerQuestData data) {
        var state = LivingKingdomsState.get(world.getServer());
        if (!local(world, actor, npc, state, person)) return null;
        var village = person.village();
        var episode = state.marketStory().get(village);
        if (episode != null && episode.outcome() != VillageMarketStory.Outcome.OPEN) {
            int marker = person.role().ordinal();
            if (heard(data, village, marker)) return null;
            var role = person.role().name().toLowerCase(Locale.ROOT);
            return new Dialogue(episode.outcome() == VillageMarketStory.Outcome.MARKET
                    ? t("market." + role) : t("supply." + role, cargoName(episode.cargo())), null, marker);
        }
        if (person.role() == KingdomPersonRegistry.Role.LEADER) return null;
        boolean open = episode != null;
        int marker = open ? UPDATE : OFFER;
        if (heard(data, village, marker) && !actor.isShiftKeyDown()) return null;
        if (open) return new Dialogue(nextStep(state, data, actor.getUUID(), village), action(npc, false), marker);
        if (!canOffer(state, data, actor.getUUID(), village)) return null;
        return new Dialogue(t("hint"), action(npc, false), marker);
    }

    public static boolean discuss(ServerPlayer actor, String speaker, boolean follow) {
        if (actor == null || !(actor.level() instanceof ServerLevel world) || !world.getServer().isSameThread()) return false;
        UUID id;
        try { id = UUID.fromString(speaker); }
        catch (IllegalArgumentException invalid) { return false; }
        if (!(world.getEntity(id) instanceof KingdomNpcEntity npc) || !id.equals(npc.getUUID())) return false;
        var person = KingdomNpcService.available(world, npc).orElse(null);
        var state = LivingKingdomsState.get(world.getServer());
        if (!local(world, actor, npc, state, person) || person.role() == KingdomPersonRegistry.Role.LEADER
                || KingdomNpcService.refuses(world, actor, npc)) return false;
        var village = person.village();
        var story = state.marketStory();
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(actor.getUUID());
        boolean open = story.open(village);
        if (!open && !canOffer(state, data, actor.getUUID(), village)) {
            actor.sendSystemMessage(t("changed"));
            return false;
        }
        if (follow && !open && !story.start(village)) return false;
        if ((follow || open) && !village.toString().equals(data.getTradeRouteString(FOLLOWED))) {
            data.setTradeRouteString(FOLLOWED, village.toString());
            quests.setDirty();
        }
        if (follow && !open) actor.sendSystemMessage(t("started"));
        actor.sendSystemMessage(nextStep(state, data, actor.getUUID(), village));
        if (!open && !follow) actor.sendSystemMessage(action(npc, true));
        return true;
    }

    static void abandon(PlayerQuestData data) { data.setTradeRouteString(FOLLOWED,""); }

    public static List<JournalActiveQuest> journal(ServerLevel world, ServerPlayer actor) {
        var server = world.getServer();
        var data = QuestState.get(server).getPlayerData(actor.getUUID());
        UUID village;
        try { village = UUID.fromString(data.getTradeRouteString(FOLLOWED)); }
        catch (IllegalArgumentException invalid) { return List.of(); }
        var state = LivingKingdomsState.get(server);
        var town = state.village(village).orElse(null);
        if (town == null || state.readOnly() || !state.marketStory().open(village)) return List.of();
        var goal = t("journal_goal", town.name());
        return List.of(new JournalActiveQuest(new TrackerEntry("special:market_place", "special", t("title"), goal),
                List.of(goal, nextStep(state, data, actor.getUUID(), village), t("journal_return")), -1));
    }

    private static boolean local(ServerLevel world, ServerPlayer actor, KingdomNpcEntity npc,
                                 LivingKingdomsState state, KingdomPersonRegistry.View person) {
        if (person == null || person.visit() != null || person.guest() >= 0
                || person.role() == KingdomPersonRegistry.Role.MARKET_TRADER || state.readOnly()
                || !world.getServer().isSameThread() || actor.level() != world || !world.dimension().equals(Level.OVERWORLD)
                || actor.isSpectator() || !actor.isAlive() || actor.isRemoved() || !npc.isAlive() || npc.isRemoved()
                || npc.isSleeping() || npc.hurtTime > 0 || npc.getTarget() != null
                || actor.distanceToSqr(npc) > 36 || !actor.hasLineOfSight(npc) || !world.hasChunkAt(npc.blockPosition())
                || !world.isPositionEntityTicking(npc.blockPosition())
                || VillageIntroRequestService.blocksActions(world, actor.getUUID())) return false;
        return state.anchors().official(person.village(), person.role().anchor)
                .filter(anchor -> anchor.position().distSqr(npc.blockPosition()) <= 16 * 16 && world.hasChunkAt(anchor.position())
                        && state.anchors().mayContinue(anchor.id(), world.getServer().overworld().getGameTime()))
                .isPresent();
    }

    private static boolean canManage(LivingKingdomsState state, PlayerQuestData data, UUID actor, UUID village) {
        return data.hasMilestoneFlag(KingdomBuildingService.BUILDINGS_UNLOCK)
                && state.canManageVillage(actor, village);
    }

    private static boolean canOffer(LivingKingdomsState state, PlayerQuestData data, UUID actor, UUID village) {
        return !state.marketPlaces().readOnly() && state.marketStory().canStart(village)
                && canManage(state, data, actor, village)
                && state.anchors().official(village, BuildingScanner.Role.MARKET)
                        .map(market -> state.marketPlaces().assigned(market.id()).isEmpty()).orElse(true);
    }

    private static Component nextStep(LivingKingdomsState state, PlayerQuestData data, UUID actor, UUID village) {
        if (!canManage(state, data, actor, village)) return t("waiting");
        return t(state.anchors().official(village, BuildingScanner.Role.MARKET).isEmpty() ? "build" : "assign");
    }

    static boolean heard(PlayerQuestData data, UUID village, int marker) {
        return (data.getTradeRouteInt("market_story.heard." + village) & (1 << marker)) != 0;
    }

    static String rewardProof(LivingKingdomsState state, PlayerQuestData data) {
        var village = StoryRewardEvidence.parse(data.getTradeRouteString(FOLLOWED));
        if (village == null || state.readOnly()) return "";
        var episode = state.marketStory().get(village);
        return episode != null && episode.outcome() != VillageMarketStory.Outcome.OPEN && episode.proof() != null
                ? village.toString() : "";
    }

    static void remember(PlayerQuestData data, UUID village, int marker) {
        var key = "market_story.heard." + village;
        data.setTradeRouteInt(key, data.getTradeRouteInt(key) | (1 << marker));
    }

    private static Component action(KingdomNpcEntity npc, boolean follow) {
        var command = "/vq market_story " + (follow ? "follow " : "ask ") + npc.getUUID();
        return t(follow ? "follow" : "ask").copy()
                .withStyle(style -> style.withColor(ChatFormatting.AQUA).withClickEvent(new ClickEvent.RunCommand(command)));
    }

    private static Component cargoName(String cargo) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(cargo))
                .<Component>map(item -> new ItemStack(item).getHoverName()).orElse(t("cargo"));
    }

    private static Component t(String key, Object... args) { return Component.translatable(TEXT + key, args); }
}
