package de.quest.commands;

import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.CommandNode;
import de.quest.data.QuestState;
import de.quest.caravan.TradeRouteService;
import de.quest.caravan.TradeGuildService;
import de.quest.caravan.TradeRouteEventType;
import de.quest.caravan.TradeRouteSpecialization;
import de.quest.caravan.TradeRouteUpgrade;
import de.quest.caravan.TradeRouteIncidentApproach;
import de.quest.economy.CurrencyService;
import de.quest.economy.ProsperityService;
import de.quest.party.QuestPartyService;
import de.quest.pilgrim.PilgrimContractService;
import de.quest.pilgrim.PilgrimService;
import de.quest.quest.QuestDropTracker;
import de.quest.quest.QuestHarvestTracker;
import de.quest.quest.QuestSoundFeedback;
import de.quest.quest.QuestTrackerService;
import de.quest.questmaster.QuestMasterService;
import de.quest.questmaster.QuestMasterUiService;
import de.quest.quest.QuestBookHelper;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.daily.FirstDailyChoiceService;
import de.quest.quest.special.MerchantSealQuestService;
import de.quest.quest.special.ShardRelicQuestService;
import de.quest.quest.special.SpecialQuestService;
import de.quest.quest.special.SurveyorCompassQuestService;
import de.quest.content.story.ShadowsTradeRoadEncounterService;
import de.quest.content.story.EmptyCaravanStoryService;
import de.quest.quest.story.StoryQuestService;
import de.quest.quest.story.VillageProjectService;
import de.quest.quest.story.VillageProjectType;
import de.quest.quest.weekly.WeeklyQuestService;
import de.quest.reputation.ReputationService;
import de.quest.shrine.VillageBondService;
import de.quest.shrine.VillageBondLevel;
import de.quest.village.LivingVillageNetworkState;
import de.quest.guild.VillageGuildState;
import de.quest.guildtown.GuildTownSharedState;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class QuestCommands {
    private static final SuggestionProvider<CommandSourceStack> QUEST_SUGGESTIONS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        builder.suggest("honey");
        builder.suggest("pet");
        builder.suggest("bakery");
        builder.suggest("kitchen");
        builder.suggest("workshop");
        builder.suggest("smith");
        builder.suggest("wool");
        builder.suggest("river");
        builder.suggest("harvest");
        builder.suggest("smelt");
        builder.suggest("stall");
        builder.suggest("trade");
        builder.suggest("zombie");
        builder.suggest("skeleton");
        builder.suggest("spider");
        builder.suggest("creeper");
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> WALLET_UNIT_SUGGESTIONS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        for (CurrencyService.CurrencyUnit unit : CurrencyService.CurrencyUnit.values()) {
            builder.suggest(unit.id());
        }
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> REPUTATION_TRACK_SUGGESTIONS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        for (ReputationService.ReputationTrack track : ReputationService.ReputationTrack.values()) {
            builder.suggest(track.id());
        }
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> PROJECT_SUGGESTIONS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        for (VillageProjectType project : VillageProjectType.values()) {
            if (!project.alwaysUnlocked()) {
                builder.suggest(project.id());
            }
        }
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> ROUTE_SPECIALIZATION_SUGGESTIONS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        for (TradeRouteSpecialization value : TradeRouteSpecialization.values()) builder.suggest(value.key());
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> ROUTE_UPGRADE_SUGGESTIONS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        for (TradeRouteUpgrade value : TradeRouteUpgrade.values()) builder.suggest(value.key());
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> ROUTE_EVENT_SUGGESTIONS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        builder.suggest("clear");
        for (TradeRouteEventType value : TradeRouteEventType.values()) builder.suggest(value.key());
        return builder.buildFuture();
    });

    private static final SuggestionProvider<CommandSourceStack> ROUTE_APPROACH_SUGGESTIONS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        for (TradeRouteIncidentApproach value : TradeRouteIncidentApproach.values()) builder.suggest(value.key());
        return builder.buildFuture();
    });

    private QuestCommands() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            LiteralArgumentBuilder<CommandSourceStack> setQuestCommand = literal("setquest")
                    .requires(AdminCommands.OPERATOR)
                    .executes(ctx -> {
                        ctx.getSource().sendSuccess(() -> Component.translatable("command.village-quest.setquest.usage").withStyle(ChatFormatting.GRAY), false);
                        return 0;
                    })
                    .then(argument("quest", StringArgument.word())
                            .suggests(QUEST_SUGGESTIONS)
                            .executes(ctx -> {
                                var player = ctx.getSource().getPlayer();
                                if (player instanceof ServerPlayer sp) {
                                    var world = ctx.getSource().getServer().overworld();
                                    String arg = StringArgument.getString(ctx, "quest");
                                    DailyQuestService.DailyQuestType chosen = DailyQuestService.questFromString(arg);
                                    if (chosen == null) {
                                        sp.sendSystemMessage(Component.translatable("command.village-quest.setquest.invalid").withStyle(ChatFormatting.RED), false);
                                        return 0;
                                    }
                                    DailyQuestService.setQuestChoiceForToday(world, sp.getUUID(), chosen);
                                    sp.sendSystemMessage(Component.translatable("command.village-quest.setquest.success", DailyQuestService.displayKey(chosen)).withStyle(ChatFormatting.GREEN), false);
                                }
                                return 1;
                            }));

            LiteralArgumentBuilder<CommandSourceStack> questAdminCommand = literal("admin")
                    .requires(AdminCommands.OPERATOR)
                    .then(ReputationCommands.command())
                    .then(literal("livingworld").executes(ctx -> de.quest.kingdom.LivingWorldDiagnostics.show(ctx.getSource())))
                    .then(setQuestCommand)
                    .then(literal("resetdaily")
                            .executes(ctx -> resetDailyForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> resetDailyForPlayer(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("nextdaily")
                            .executes(ctx -> prepareNextDailyForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> prepareNextDailyForPlayer(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("resetweekly")
                            .executes(ctx -> resetWeeklyForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> resetWeeklyForPlayer(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("nextweekly")
                            .executes(ctx -> prepareNextWeeklyForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> prepareNextWeeklyForPlayer(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("completeweekly")
                            .executes(ctx -> completeWeeklyForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> completeWeeklyForPlayer(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("story")
                            .then(literal("show")
                                    .executes(ctx -> showStoryForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> showStoryForPlayer(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayer(ctx, "player")
                                            ))))
                            .then(literal("reset")
                                    .executes(ctx -> resetStoryForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> resetStoryForPlayer(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayer(ctx, "player")
                                            ))))
                            .then(literal("complete")
                                    .executes(ctx -> completeStoryForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> completeStoryForPlayer(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayer(ctx, "player")
                                            ))))
                            .then(literal("shadows")
                                    .then(literal("unlock")
                                            .executes(ctx -> unlockShadowsForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                                            .then(argument("player", EntityArgument.player())
                                                    .executes(ctx -> unlockShadowsForPlayer(
                                                            ctx.getSource(),
                                                            EntityArgument.getPlayer(ctx, "player")
                                                    ))))
                                    .then(literal("testrescue")
                                            .executes(ctx -> prepareShadowsEncounterTest(ctx.getSource(), ctx.getSource().getPlayer(), false))
                                            .then(argument("player", EntityArgument.player())
                                                    .executes(ctx -> prepareShadowsEncounterTest(
                                                            ctx.getSource(),
                                                            EntityArgument.getPlayer(ctx, "player"),
                                                            false
                                                    ))))
                                    .then(literal("testfinal")
                                            .executes(ctx -> prepareShadowsEncounterTest(ctx.getSource(), ctx.getSource().getPlayer(), true))
                                            .then(argument("player", EntityArgument.player())
                                                    .executes(ctx -> prepareShadowsEncounterTest(
                                                            ctx.getSource(),
                                                            EntityArgument.getPlayer(ctx, "player"),
                                                            true
                                                    ))))))
                    .then(literal("completedaily")
                            .executes(ctx -> completeDailyForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> completeDailyForPlayer(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("reset")
                            .then(literal("complete")
                                    .executes(ctx -> resetComplete(ctx.getSource()))))
                    .then(literal("project")
                            .then(literal("show")
                                    .executes(ctx -> showProjectsForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> showProjectsForPlayer(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayer(ctx, "player")
                                            ))))
                            .then(literal("unlock")
                                    .then(argument("player", EntityArgument.player())
                                            .then(argument("project", StringArgument.word())
                                                    .suggests(PROJECT_SUGGESTIONS)
                                                    .executes(ctx -> setProjectForPlayer(
                                                            ctx.getSource(),
                                                            EntityArgument.getPlayer(ctx, "player"),
                                                            parseProject(StringArgument.getString(ctx, "project")),
                                                            true
                                                    )))))
                            .then(literal("lock")
                                    .then(argument("player", EntityArgument.player())
                                            .then(argument("project", StringArgument.word())
                                                    .suggests(PROJECT_SUGGESTIONS)
                                                    .executes(ctx -> setProjectForPlayer(
                                                            ctx.getSource(),
                                                            EntityArgument.getPlayer(ctx, "player"),
                                                            parseProject(StringArgument.getString(ctx, "project")),
                                                    false
                                                    ))))))
                    .then(literal("routes")
                            .then(literal("testsetup")
                                    .executes(ctx -> setupRouteTest(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> setupRouteTest(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayer(ctx, "player")
                                            ))))
                            .then(literal("testevent")
                                    .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                            .then(argument("event", StringArgument.word())
                                                    .suggests(ROUTE_EVENT_SUGGESTIONS)
                                                    .executes(ctx -> setRouteTestEvent(
                                                            ctx.getSource(),
                                                            IntegerArgument.getInteger(ctx, "route"),
                                                            StringArgument.getString(ctx, "event")
                                                    )))))
                            .then(literal("reset")
                                    .executes(ctx -> resetRoutesForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> resetRoutesForPlayer(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayer(ctx, "player")
                                            )))))
                    .then(literal("economy")
                            .then(literal("testsetup")
                                    .executes(ctx -> setupEconomyTest(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> setupEconomyTest(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayer(ctx, "player")
                                            )))))
                    .then(literal("shrines")
                            .then(literal("testsetup")
                                    .executes(ctx -> setupShrineTest(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> setupShrineTest(
                                                    ctx.getSource(), EntityArgument.getPlayer(ctx, "player")
                                            ))))
                            .then(literal("reverse")
                                    .executes(ctx -> reverseShrineTest(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> reverseShrineTest(
                                                    ctx.getSource(), EntityArgument.getPlayer(ctx, "player")
                                            )))))
                            .then(buildUiTestCommand())
                    .then(literal("shardcache")
                            .executes(ctx -> startShardCacheForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> startShardCacheForPlayer(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("shardcachetp")
                            .executes(ctx -> teleportToShardCacheForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> teleportToShardCacheForPlayer(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("pilgrim")
                            .then(literal("spawn")
                                    .executes(ctx -> spawnPilgrimForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                                    .then(argument("player", EntityArgument.player())
                                            .executes(ctx -> spawnPilgrimForPlayer(
                                                    ctx.getSource(),
                                                    EntityArgument.getPlayer(ctx, "player")
                                            ))))
                            .then(literal("rumor")
                                    .then(literal("unlock")
                                            .executes(ctx -> setPilgrimRumorOverride(ctx.getSource(), ctx.getSource().getPlayer(), true))
                                            .then(argument("player", EntityArgument.player())
                                                    .executes(ctx -> setPilgrimRumorOverride(
                                                            ctx.getSource(),
                                                            EntityArgument.getPlayer(ctx, "player"),
                                                            true
                                                    ))))
                                    .then(literal("lock")
                                            .executes(ctx -> setPilgrimRumorOverride(ctx.getSource(), ctx.getSource().getPlayer(), false))
                                            .then(argument("player", EntityArgument.player())
                                                    .executes(ctx -> setPilgrimRumorOverride(
                                                            ctx.getSource(),
                                                            EntityArgument.getPlayer(ctx, "player"),
                                                            false
                                                    )))))
                            .then(literal("despawn")
                                    .executes(ctx -> despawnPilgrims(ctx.getSource()))))
                    .then(buildAdminWalletCommand())
                    .then(buildAdminReputationCommand());

            LiteralArgumentBuilder<CommandSourceStack> journalCommand = literal("journal")
                    .executes(ctx -> {
                        var player = ctx.getSource().getPlayer();
                        if (player instanceof ServerPlayer sp) {
                            var world = ctx.getSource().getServer().overworld();
                            QuestBookHelper.toggleJournal(world, sp);
                        }
                        return 1;
                    })
                    .then(literal("open").executes(ctx -> {
                        var player = ctx.getSource().getPlayer();
                        if (player instanceof ServerPlayer sp) {
                            QuestBookHelper.openJournal(ctx.getSource().getServer().overworld(), sp);
                        }
                        return 1;
                    }))
                    .then(literal("quests").executes(ctx ->
                            QuestBookHelper.openJournal(ctx.getSource().getServer().overworld(),
                                    ctx.getSource().getPlayerOrException(), true) ? 1 : 0))
                    .then(literal("close").executes(ctx -> {
                        var player = ctx.getSource().getPlayer();
                        if (player instanceof ServerPlayer sp) {
                            QuestBookHelper.closeJournal(sp);
                        }
                        return 1;
                    }));

            LiteralArgumentBuilder<CommandSourceStack> questMasterCommand = literal("questmaster")
                    .executes(ctx -> summonQuestMaster(ctx.getSource()));

            LiteralArgumentBuilder<CommandSourceStack> prosperityCommand = literal("prosperity")
                    .executes(ctx -> {
                        var player = ctx.getSource().getPlayer();
                        if (player instanceof ServerPlayer sp) {
                            QuestBookHelper.closeJournal(sp);
                            ProsperityService.open(ctx.getSource().getServer().overworld(), sp);
                        }
                        return 1;
                    });

            LiteralArgumentBuilder<CommandSourceStack> questTrackerCommand = literal("questtracker")
                    .executes(ctx -> toggleQuestTracker(ctx.getSource()))
                    .then(literal("on").executes(ctx -> setQuestTracker(ctx.getSource(), true)))
                    .then(literal("off").executes(ctx -> setQuestTracker(ctx.getSource(), false)))
                    .then(literal("left").executes(ctx -> positionQuestTracker(ctx.getSource(), false)))
                    .then(literal("right").executes(ctx -> positionQuestTracker(ctx.getSource(), true)));

            LiteralArgumentBuilder<CommandSourceStack> diagnoseCommand = literal("diagnose")
                    .executes(ctx -> diagnose(ctx.getSource(), ctx.getSource().getPlayer()))
                    .then(argument("player", EntityArgument.player())
                            .requires(AdminCommands.OPERATOR)
                            .executes(AdminCommands.guard(ctx -> diagnose(ctx.getSource(), EntityArgument.getPlayer(ctx, "player")))));

            LiteralArgumentBuilder<CommandSourceStack> dailyQuestCommand = literal("daily")
                    .then(literal("accept").executes(ctx -> acceptQuest(ctx.getSource())))
                    .then(literal("choose")
                            .then(argument("quest", StringArgument.word())
                                    .executes(ctx -> chooseFirstDaily(
                                            ctx.getSource(),
                                            StringArgument.getString(ctx, "quest")))))
                    .then(literal("reroll").executes(ctx -> rerollDailyQuest(ctx.getSource())));

            LiteralArgumentBuilder<CommandSourceStack> partyCommand = literal("party")
                    .executes(ctx -> showParty(ctx.getSource()))
                    .then(literal("show").executes(ctx -> showParty(ctx.getSource())))
                    .then(literal("invite")
                            .then(argument("player", EntityArgument.player())
                                    .executes(ctx -> inviteToParty(
                                            ctx.getSource(),
                                            EntityArgument.getPlayer(ctx, "player")
                                    ))))
                    .then(literal("accept").executes(ctx -> acceptPartyInvite(ctx.getSource())))
                    .then(literal("decline").executes(ctx -> declinePartyInvite(ctx.getSource())))
                    .then(literal("share")
                            .then(literal("daily")
                                    .then(literal("accept").executes(ctx -> acceptPartyDailyShare(ctx.getSource())))
                                    .then(literal("decline").executes(ctx -> declinePartyDailyShare(ctx.getSource()))))
                            .then(literal("weekly")
                                    .then(literal("accept").executes(ctx -> acceptPartyWeeklyShare(ctx.getSource())))
                                    .then(literal("decline").executes(ctx -> declinePartyWeeklyShare(ctx.getSource()))))
                            .then(literal("story")
                                    .then(literal("accept").executes(ctx -> acceptPartyStoryShare(ctx.getSource()))
                                            .then(literal("core").executes(ctx -> partyStoryShare(ctx.getSource(), de.quest.quest.story.StoryLane.CORE, true)))
                                            .then(literal("kingdom").executes(ctx -> partyStoryShare(ctx.getSource(), de.quest.quest.story.StoryLane.KINGDOM, true))))
                                    .then(literal("decline").executes(ctx -> declinePartyStoryShare(ctx.getSource()))
                                            .then(literal("core").executes(ctx -> partyStoryShare(ctx.getSource(), de.quest.quest.story.StoryLane.CORE, false)))
                                            .then(literal("kingdom").executes(ctx -> partyStoryShare(ctx.getSource(), de.quest.quest.story.StoryLane.KINGDOM, false)))))
                            .then(literal("pilgrim")
                                    .then(literal("accept").executes(ctx -> acceptPartyPilgrimShare(ctx.getSource())))
                                    .then(literal("decline").executes(ctx -> declinePartyPilgrimShare(ctx.getSource())))))
                    .then(literal("leave").executes(ctx -> leaveParty(ctx.getSource())))
                    .then(literal("disband").executes(ctx -> disbandParty(ctx.getSource())));

            LiteralArgumentBuilder<CommandSourceStack> walletCommand = literal("wallet")
                    .executes(ctx -> showWallet(ctx.getSource()));

            LiteralArgumentBuilder<CommandSourceStack> reputationCommand = literal("reputation")
                    .executes(ctx -> showReputation(ctx.getSource()));

            LiteralArgumentBuilder<CommandSourceStack> routesCommand = literal("routes")
                    .executes(ctx -> openRoutes(ctx.getSource()))
                    .then(literal("focus").then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                            .executes(ctx -> {
                                var player = ctx.getSource().getPlayerOrException();
                                TradeRouteService.openMap(player.level(), player, IntegerArgument.getInteger(ctx, "route") - 1);
                                return 1;
                            })))
                    .then(literal("minimap").executes(ctx -> toggleRouteMinimap(ctx.getSource())))
                    .then(literal("ledger_contracts").executes(ctx -> {
                        var player = ctx.getSource().getPlayerOrException();
                        TradeRouteService.openContracts(player.level(),player);
                        return 1;
                    }))
                    .then(literal("guild").executes(ctx -> showTradeGuild(ctx.getSource())))
                    .then(literal("approach")
                            .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                    .then(argument("approach", StringArgument.word())
                                            .suggests(ROUTE_APPROACH_SUGGESTIONS)
                                            .executes(ctx -> setRouteApproach(ctx.getSource(),
                                                    IntegerArgument.getInteger(ctx, "route"),
                                                    StringArgument.getString(ctx, "approach"))))))
                    .then(literal("specialize")
                            .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                    .then(argument("specialization", StringArgument.word())
                                            .suggests(ROUTE_SPECIALIZATION_SUGGESTIONS)
                                            .executes(ctx -> specializeRoute(ctx.getSource(),
                                                    IntegerArgument.getInteger(ctx, "route"),
                                                    StringArgument.getString(ctx, "specialization"))))))
                    .then(literal("upgrade")
                            .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                    .then(argument("upgrade", StringArgument.word())
                                            .suggests(ROUTE_UPGRADE_SUGGESTIONS)
                                            .executes(ctx -> upgradeRoute(ctx.getSource(),
                                                    IntegerArgument.getInteger(ctx, "route"),
                                                    StringArgument.getString(ctx, "upgrade"))))))
                    .then(literal("contracts")
                            .executes(ctx -> showTradeContracts(ctx.getSource()))
                            .then(literal("accept")
                                    .then(argument("offer", IntegerArgument.integer(1, 3))
                                            .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                                    .executes(ctx -> acceptTradeContract(ctx.getSource(),
                                                            IntegerArgument.getInteger(ctx, "offer"),
                                                            IntegerArgument.getInteger(ctx, "route"))))))
                            .then(literal("concord")
                                    .then(argument("offer", IntegerArgument.integer(1, 3))
                                            .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                                    .then(argument("selection", StringArgument.word())
                                                            .executes(ctx -> acceptConcordContract(ctx.getSource(),
                                                                    IntegerArgument.getInteger(ctx, "offer"),
                                                                    IntegerArgument.getInteger(ctx, "route"),
                                                                    StringArgument.getString(ctx, "selection")))))))
                            .then(literal("supply").executes(ctx -> supplyTradeContract(ctx.getSource()))))
                    .then(literal("register").executes(ctx -> registerRoute(ctx.getSource())))
                    .then(literal("yard").executes(ctx -> registerYard(ctx.getSource())))
                    .then(literal("rename")
                            .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                    .then(argument("name", StringArgument.greedyString())
                                            .executes(ctx -> renameRoute(ctx.getSource(),
                                                    IntegerArgument.getInteger(ctx, "route"),
                                                    StringArgument.getString(ctx, "name"))))))
                    .then(literal("remove")
                            .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                    .executes(ctx -> removeRoute(ctx.getSource(),
                                            IntegerArgument.getInteger(ctx, "route")))))
                    .then(literal("survey")
                            .then(literal("start")
                                    .then(argument("route", IntegerArgument.integer(1, TradeRouteService.MAX_ROUTES))
                                            .executes(ctx -> startRouteSurvey(ctx.getSource(),
                                                    IntegerArgument.getInteger(ctx, "route")))))
                            .then(literal("mark").executes(ctx -> markRouteSurvey(ctx.getSource())))
                            .then(literal("finish").executes(ctx -> finishRouteSurvey(ctx.getSource())))
                            .then(literal("cancel").executes(ctx -> cancelRouteSurvey(ctx.getSource()))));

            CommandNode<CommandSourceStack> villageQuestCommand = dispatcher.register(literal("villagequest")
                    .then(literal("_dialog").then(argument("ticket",StringArgument.word())
                            .then(argument("choice",IntegerArgument.integer(0,23)).executes(ctx ->
                                    de.quest.kingdom.QuestActionDialogs.choose(ctx.getSource().getPlayerOrException(),
                                            StringArgument.getString(ctx,"ticket"),IntegerArgument.getInteger(ctx,"choice"))))))
                    .then(literal("rewards").executes(ctx -> de.quest.reward.StoryRewardService.claim(ctx.getSource().getPlayerOrException())))
                    .then(literal("discoveries").executes(ctx -> de.quest.ferry.PhaseBAdventure.open(ctx.getSource().getPlayerOrException())))
                    .then(de.quest.hall.HallService.command())
                    .then(literal("royal_forge").executes(ctx -> de.quest.ferry.PhaseBAdventure.forgeShop(ctx.getSource().getPlayerOrException(), ""))
                            .then(argument("offer", StringArgument.word()).executes(ctx -> de.quest.ferry.PhaseBAdventure.forgeShop(
                                    ctx.getSource().getPlayerOrException(), StringArgument.getString(ctx,"offer")))))
                    .then(literal("crown").executes(ctx -> de.quest.kingdom.StoryRewardViews.openWornCrown(ctx.getSource().getPlayerOrException())))
                    .then(literal("tradebook_map").executes(ctx -> de.quest.kingdom.StoryRewardViews.showPlanningMap(ctx.getSource().getPlayerOrException())))
                    .then(PersonalResetCommand.command())
                    .then(AdminCommands.guardTree(NpcSkinPreviewService.command()))
                    .then(literal("local_story").then(argument("speaker", StringArgument.word()).executes(ctx ->
                            de.quest.kingdom.LocalStoryConversations.command(ctx.getSource().getPlayer(),
                                    StringArgument.getString(ctx, "speaker")) ? 1 : 0)
                            .then(argument("topic", StringArgument.word()).executes(ctx ->
                                    de.quest.kingdom.LocalStoryConversations.command(ctx.getSource().getPlayer(),
                                            StringArgument.getString(ctx, "speaker"), StringArgument.getString(ctx, "topic")) ? 1 : 0))))
                    .then(literal("drawing").then(argument("person",StringArgument.word()).then(argument("attempt",StringArgument.word())
                            .then(argument("action",StringArgument.word()).executes(ctx -> de.quest.kingdom.InnDrawingService.command(ctx.getSource().getPlayer(),
                                    StringArgument.getString(ctx,"person"),StringArgument.getString(ctx,"attempt"),StringArgument.getString(ctx,"action")) ? 1 : 0)))))
                    .then(literal("market_day").then(argument("person", StringArgument.word())
                            .then(argument("visit", StringArgument.word()).executes(ctx ->
                                    de.quest.kingdom.MarketDayEncounters.command(ctx.getSource().getPlayer(),
                                            StringArgument.getString(ctx,"person"),StringArgument.getString(ctx,"visit")) ? 1 : 0))))
                    .then(literal("market_story")
                            .then(literal("ask").then(argument("speaker", StringArgument.word()).executes(ctx ->
                                    de.quest.kingdom.VillageMarketStoryService.discuss(ctx.getSource().getPlayer(),
                                            StringArgument.getString(ctx, "speaker"), false) ? 1 : 0)))
                            .then(literal("follow").then(argument("speaker", StringArgument.word()).executes(ctx ->
                                    de.quest.kingdom.VillageMarketStoryService.discuss(ctx.getSource().getPlayer(),
                                            StringArgument.getString(ctx, "speaker"), true) ? 1 : 0))))
                    .then(literal("compact_road").then(argument("action", StringArgument.word()).executes(ctx ->
                            de.quest.kingdom.CrownCompactsRoad.command(ctx.getSource().getPlayer(), StringArgument.getString(ctx, "action")))))
                    .then(literal("compact_rewards")
                            .then(literal("claim").executes(ctx -> de.quest.kingdom.CrownCompactsRewards.command(ctx.getSource().getPlayer(), false)))
                            .then(literal("replace").executes(ctx -> de.quest.kingdom.CrownCompactsRewards.command(ctx.getSource().getPlayer(), true))))
                    .then(literal("friends").then(argument("body",StringArgument.word()).then(argument("action",StringArgument.word()).executes(ctx -> de.quest.quest.special.FriendsQuestService.command(ctx.getSource().getPlayer(),StringArgument.getString(ctx,"body"),StringArgument.getString(ctx,"action"))))))
                    .then(literal("settings").executes(ctx -> {
                        ServerPlayer player = ctx.getSource().getPlayer();
                        if (player == null) return 0;
                        de.quest.config.QuestSetupService.open(player); return 1;
                    }))
                    .then(literal("aid")
                            .then(literal("repair").executes(ctx -> de.quest.kingdom.KingdomAttackService.apologize(ctx.getSource().getPlayer())))
                            .then(literal("help").then(argument("incident",StringArgument.word()).executes(ctx ->
                                    de.quest.kingdom.KingdomAttackService.choose(ctx.getSource().getPlayer(),StringArgument.getString(ctx,"incident"),true))))
                            .then(literal("refuse").then(argument("incident",StringArgument.word()).executes(ctx ->
                                    de.quest.kingdom.KingdomAttackService.choose(ctx.getSource().getPlayer(),StringArgument.getString(ctx,"incident"),false)))))
                    .then(literal("artifacts")
                            .then(literal("target").executes(ctx -> artifactCouncil(ctx.getSource(),"target")))
                            .then(literal("reserve").executes(ctx -> artifactCouncil(ctx.getSource(),"reserve")))
                            .then(literal("road").executes(ctx -> artifactCouncil(ctx.getSource(),"road"))))
                    .then(literal("rewards").then(literal("claim").executes(ctx -> {
                        ServerPlayer player = ctx.getSource().getPlayer();
                        return player == null ? 0 : de.quest.reward.VanillaRewardService.claim(ctx.getSource().getServer().overworld(), player);
                    })))
                    .then(AdminCommands.guardTree(questAdminCommand))
                    .then(journalCommand)
                    .then(prosperityCommand)
                    .then(questMasterCommand)
                    .then(questTrackerCommand)
                    .then(diagnoseCommand)
                    .then(dailyQuestCommand)
                    .then(partyCommand)
                    .then(walletCommand)
                    .then(reputationCommand)
                    .then(routesCommand)
                    .then(VillageNetworkCommands.townCommand())
                    .then(VillageNetworkCommands.networkCommand())
                    .then(VillageNetworkCommands.guildCommand()));
            dispatcher.register(literal("vq").redirect(villageQuestCommand));
        });
    }

    private static int artifactCouncil(CommandSourceStack source,String action) {
        var player=source.getPlayer(); return player!=null && de.quest.kingdom.ArtifactJourneyService.council(player,action)?1:0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildAdminWalletCommand() {
        return literal("wallet")
                .then(literal("show")
                        .executes(ctx -> showWalletForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                        .then(argument("player", EntityArgument.player())
                                .executes(ctx -> showWalletForPlayer(
                                        ctx.getSource(),
                                        EntityArgument.getPlayer(ctx, "player")
                                ))))
                .then(literal("add")
                        .then(argument("player", EntityArgument.player())
                                .then(argument("amount", LongArgument.longArg(1L))
                                        .executes(ctx -> adjustWalletForPlayer(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player"),
                                                LongArgument.getLong(ctx, "amount"),
                                                CurrencyService.CurrencyUnit.SILVERMARK,
                                                WalletAdjustmentMode.ADD
                                        ))
                                        .then(argument("unit", StringArgument.word())
                                                .suggests(WALLET_UNIT_SUGGESTIONS)
                                                .executes(ctx -> adjustWalletForPlayer(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        LongArgument.getLong(ctx, "amount"),
                                                        parseCurrencyUnit(StringArgument.getString(ctx, "unit")),
                                                        WalletAdjustmentMode.ADD
                                                ))))))
                .then(literal("remove")
                        .then(argument("player", EntityArgument.player())
                                .then(argument("amount", LongArgument.longArg(1L))
                                        .executes(ctx -> adjustWalletForPlayer(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player"),
                                                LongArgument.getLong(ctx, "amount"),
                                                CurrencyService.CurrencyUnit.SILVERMARK,
                                                WalletAdjustmentMode.REMOVE
                                        ))
                                        .then(argument("unit", StringArgument.word())
                                                .suggests(WALLET_UNIT_SUGGESTIONS)
                                                .executes(ctx -> adjustWalletForPlayer(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        LongArgument.getLong(ctx, "amount"),
                                                        parseCurrencyUnit(StringArgument.getString(ctx, "unit")),
                                                        WalletAdjustmentMode.REMOVE
                                                ))))))
                .then(literal("set")
                        .then(argument("player", EntityArgument.player())
                                .then(argument("amount", LongArgument.longArg(0L))
                                        .executes(ctx -> setWalletForPlayer(
                                                ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player"),
                                                LongArgument.getLong(ctx, "amount"),
                                                CurrencyService.CurrencyUnit.SILVERMARK
                                        ))
                                        .then(argument("unit", StringArgument.word())
                                                .suggests(WALLET_UNIT_SUGGESTIONS)
                                                .executes(ctx -> setWalletForPlayer(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        LongArgument.getLong(ctx, "amount"),
                                                        parseCurrencyUnit(StringArgument.getString(ctx, "unit"))
                                                ))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildAdminReputationCommand() {
        return literal("reputation")
                .then(literal("show")
                        .executes(ctx -> showReputationForPlayer(ctx.getSource(), ctx.getSource().getPlayer()))
                        .then(argument("player", EntityArgument.player())
                                .executes(ctx -> showReputationForPlayer(
                                        ctx.getSource(),
                                        EntityArgument.getPlayer(ctx, "player")
                                ))))
                .then(literal("add")
                        .then(argument("player", EntityArgument.player())
                                .then(argument("track", StringArgument.word())
                                        .suggests(REPUTATION_TRACK_SUGGESTIONS)
                                        .then(argument("amount", LongArgument.longArg(1L))
                                                .executes(ctx -> adjustReputationForPlayer(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        parseReputationTrack(StringArgument.getString(ctx, "track")),
                                                        LongArgument.getLong(ctx, "amount"),
                                                        false
                                                ))))))
                .then(literal("set")
                        .then(argument("player", EntityArgument.player())
                                .then(argument("track", StringArgument.word())
                                        .suggests(REPUTATION_TRACK_SUGGESTIONS)
                                        .then(argument("amount", LongArgument.longArg(0L))
                                                .executes(ctx -> adjustReputationForPlayer(
                                                        ctx.getSource(),
                                                        EntityArgument.getPlayer(ctx, "player"),
                                                        parseReputationTrack(StringArgument.getString(ctx, "track")),
                                                        LongArgument.getLong(ctx, "amount"),
                                                        true
                                                ))))));
    }

    private static int acceptQuest(CommandSourceStack source) {
        var player = source.getPlayer();
        if (player instanceof ServerPlayer sp) {
            var world = source.getServer().overworld();
            if (SpecialQuestService.acceptPendingOffer(world, sp)) {
            } else if (DailyQuestService.consumePendingShardOffer(world, sp.getUUID())) {
                DailyQuestService.activateShardBonusQuestOffer(world, sp);
            } else if (DailyQuestService.consumePendingBonusOffer(world, sp.getUUID())) {
                DailyQuestService.acceptBonusQuest(world, sp);
            } else if (DailyQuestService.consumePendingDailyOffer(world, sp.getUUID())) {
                DailyQuestService.acceptQuest(world, sp);
            }
        }
        return 1;
    }

    private static int chooseFirstDaily(CommandSourceStack source, String choiceKey) {
        ServerPlayer player = source.getPlayer();
        if (player == null) return 0;
        DailyQuestService.DailyQuestType choice = DailyQuestService.questFromString(choiceKey);
        return FirstDailyChoiceService.accept(source.getServer().overworld(), player, choice) ? 1 : 0;
    }

    private static int resetDailyForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        DailyQuestService.adminResetDailyState(world, target.getUUID());
        VillageBondService.adminResetDailyState(world, target.getUUID());
        refreshQuestUi(world, target);

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.resetdaily.self").withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.resetdaily.other", target.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.resetdaily.notify").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int prepareNextDailyForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        DailyQuestService.DailyQuestType previousChoice = DailyQuestService.adminPrepareNextDaily(world, target.getUUID());
        refreshQuestUi(world, target);
        Component previousName = previousChoice == null
                ? Component.literal("-")
                : DailyQuestService.displayKey(previousChoice);

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.nextdaily.self", previousName).withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.nextdaily.other", target.getDisplayName(), previousName).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.nextdaily.notify").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int completeDailyForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        DailyQuestService.DailyQuestType activeQuest = DailyQuestService.activeQuestType(world, target.getUUID());
        if (activeQuest == null || !DailyQuestService.adminForceCompleteDaily(world, target)) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.completedaily.none").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        Component questName = DailyQuestService.displayKey(activeQuest);
        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.completedaily.self", questName).withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.completedaily.other", target.getDisplayName(), questName).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.completedaily.notify", questName).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int resetWeeklyForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        WeeklyQuestService.adminResetWeeklyState(world, target.getUUID());
        refreshQuestUi(world, target);

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.resetweekly.self").withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.resetweekly.other", target.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.resetweekly.notify").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int prepareNextWeeklyForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        WeeklyQuestService.WeeklyQuestType previousChoice = WeeklyQuestService.adminPrepareNextWeekly(world, target.getUUID());
        refreshQuestUi(world, target);
        Component previousName = previousChoice == null ? Component.literal("-") : WeeklyQuestService.displayName(previousChoice);

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.nextweekly.self", previousName).withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.nextweekly.other", target.getDisplayName(), previousName).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.nextweekly.notify").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int completeWeeklyForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        WeeklyQuestService.WeeklyQuestType activeQuest = WeeklyQuestService.activeQuestType(world, target.getUUID());
        if (activeQuest == null || !WeeklyQuestService.adminForceCompleteWeekly(world, target)) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.completeweekly.none").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        Component questName = WeeklyQuestService.displayName(activeQuest);
        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.completeweekly.self", questName).withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.completeweekly.other", target.getDisplayName(), questName).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.completeweekly.notify", questName).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int showStoryForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        var world = source.getServer().overworld();
        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.header", target.getDisplayName()).withStyle(ChatFormatting.GOLD), false);
        for (Component line : StoryQuestService.buildOverview(world, target.getUUID())) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int resetStoryForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (!StoryQuestService.adminResetStoryState(world, target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.reset.none").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        ShadowsTradeRoadEncounterService.adminResetPlayer(world, target.getUUID());
        refreshQuestUi(world, target);

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.reset.self").withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.reset.other", target.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.story.reset.notify").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int completeStoryForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (!StoryQuestService.adminForceCompleteActiveChapter(world, target)) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.complete.none").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.complete.self").withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.complete.other", target.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.story.complete.notify").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int unlockShadowsForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (!ShadowsTradeRoadEncounterService.adminUnlockForTesting(world, target)) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.shadows.unlock.none").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.story.shadows.unlock.success",
                target.getDisplayName()
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int prepareShadowsEncounterTest(CommandSourceStack source, ServerPlayer target, boolean finalConvoy) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (!ShadowsTradeRoadEncounterService.adminPrepareEncounterTest(world, target, finalConvoy)) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.story.shadows.test.failed").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                finalConvoy
                        ? "command.village-quest.questadmin.story.shadows.test.final"
                        : "command.village-quest.questadmin.story.shadows.test.rescue",
                target.getDisplayName()
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int showProjectsForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        var world = source.getServer().overworld();
        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.project.header", target.getDisplayName()).withStyle(ChatFormatting.GOLD), false);
        for (Component line : VillageProjectService.buildOverview(world, target.getUUID())) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int setProjectForPlayer(CommandSourceStack source, ServerPlayer target, VillageProjectType project, boolean unlocked) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (project == null || project.alwaysUnlocked()) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.project.invalid").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (!VillageProjectService.setUnlocked(world, target.getUUID(), project, unlocked)) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.project.no_change").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (unlocked && project == VillageProjectType.CARAVAN_YARD) {
            TradeRouteService.initializeCaravanYard(world, target);
        } else if (unlocked && project == VillageProjectType.MARKET_CHARTER) {
            TradeRouteService.initializeProvisionalNetwork(world, target);
        }
        refreshQuestUi(world, target);

        source.sendSuccess(() -> Component.translatable(
                unlocked
                        ? "command.village-quest.questadmin.project.unlock"
                        : "command.village-quest.questadmin.project.lock",
                target.getDisplayName(),
                Component.translatable("quest.village-quest.project." + project.id() + ".title")
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int showWallet(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        long balance = CurrencyService.getBalance(source.getServer().overworld(), player.getUUID());
        source.sendSuccess(() -> Component.empty()
                .append(Component.translatable("command.village-quest.wallet.balance").withStyle(ChatFormatting.GRAY))
                .append(CurrencyService.formatBalance(balance)), false);
        return 1;
    }

    private static int diagnose(CommandSourceStack source, ServerPlayer player) {
        if (player == null) {
            source.sendFailure(Component.translatable("command.village-quest.diagnose.player_required"));
            return 0;
        }
        ServerLevel world = source.getServer().overworld();
        for (Component line : TradeRouteService.diagnostics(world, player)) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int openRoutes(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        QuestBookHelper.closeJournal(player);
        TradeRouteService.openMap(source.getServer().overworld(), player);
        return 1;
    }

    private static int registerRoute(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeRouteService.registerCurrentVillage(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int registerYard(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeRouteService.registerPlayerYard(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int rerollDailyQuest(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null && DailyQuestService.rerollQuestForToday(
                source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int showTradeGuild(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) return 0;
        for (Component line : TradeGuildService.overview(source.getServer().overworld(), player.getUUID())) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int specializeRoute(CommandSourceStack source, int routeNumber, String rawSpecialization) {
        ServerPlayer player = source.getPlayer();
        TradeRouteSpecialization specialization = TradeRouteSpecialization.fromName(rawSpecialization);
        return player != null && specialization != null && TradeRouteService.specialize(
                source.getServer().overworld(), player, routeNumber - 1, specialization) ? 1 : 0;
    }

    private static int upgradeRoute(CommandSourceStack source, int routeNumber, String rawUpgrade) {
        ServerPlayer player = source.getPlayer();
        TradeRouteUpgrade upgrade = TradeRouteUpgrade.fromName(rawUpgrade);
        return player != null && upgrade != null && TradeRouteService.buyUpgrade(
                source.getServer().overworld(), player, routeNumber - 1, upgrade) ? 1 : 0;
    }

    private static int showTradeContracts(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) return 0;
        for (Component line : TradeGuildService.contractBoard(source.getServer().overworld(), player.getUUID())) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int acceptTradeContract(CommandSourceStack source, int offer, int routeNumber) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeGuildService.acceptContract(
                source.getServer().overworld(), player, offer, routeNumber - 1) ? 1 : 0;
    }

    private static int supplyTradeContract(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeGuildService.supplyContract(
                source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int acceptConcordContract(CommandSourceStack source, int offer, int routeNumber, String selection) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeGuildService.acceptConcordContract(
                source.getServer().overworld(), player, offer, routeNumber - 1, selection) ? 1 : 0;
    }

    private static int removeRoute(CommandSourceStack source, int routeNumber) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeRouteService.removeRoute(
                source.getServer().overworld(), player, routeNumber - 1) ? 1 : 0;
    }

    private static int renameRoute(CommandSourceStack source, int routeNumber, String name) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeRouteService.renameRoute(
                source.getServer().overworld(), player, routeNumber - 1, name) ? 1 : 0;
    }

    private static int startRouteSurvey(CommandSourceStack source, int routeNumber) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeRouteService.startRouteSurvey(
                source.getServer().overworld(), player, routeNumber - 1) ? 1 : 0;
    }

    private static int markRouteSurvey(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeRouteService.markSurveyWaypoint(
                source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int finishRouteSurvey(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeRouteService.finishRouteSurvey(
                source.getServer().overworld(), player, -1) ? 1 : 0;
    }

    private static int cancelRouteSurvey(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null && TradeRouteService.cancelRouteSurvey(
                source.getServer().overworld(), player, -1) ? 1 : 0;
    }

    private static int resetRoutesForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        TradeRouteService.resetRoutes(source.getServer().overworld(), target.getUUID());
        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.routes.reset", target.getDisplayName())
                .withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int setupRouteTest(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        var world = source.getServer().overworld();
        StoryQuestService.adminUnlockEmptyCaravanForTesting(world, target.getUUID());
        TradeRouteService.adminCreateTestNetwork(world, target);
        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.routes.testsetup", target.getDisplayName())
                .withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.routes.testsetup.hint")
                .withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int setupEconomyTest(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        var world = source.getServer().overworld();
        ProsperityService.resetForTesting(world, target.getUUID());
        VillageProjectService.unlock(world, target.getUUID(), VillageProjectType.APIARY_CHARTER);
        VillageProjectService.unlock(world, target.getUUID(), VillageProjectType.FORGE_CHARTER);
        VillageProjectService.unlock(world, target.getUUID(), VillageProjectType.MARKET_CHARTER);
        VillageProjectService.unlock(world, target.getUUID(), VillageProjectType.PASTURE_CHARTER);
        VillageProjectService.unlock(world, target.getUUID(), VillageProjectType.WATCH_BELL);
        StoryQuestService.adminUnlockEmptyCaravanForTesting(world, target.getUUID());
        TradeRouteService.adminCreateTestNetwork(world, target);
        CurrencyService.setBalance(world, target.getUUID(), CurrencyService.CROWN * 500L);
        ProsperityService.open(world, target);
        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.economy.testsetup", target.getDisplayName()
        ).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable(
                "command.village-quest.questadmin.economy.testsetup.hint"
        ).withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int setupShrineTest(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        de.quest.shrine.VillageBondService.adminTestSetup(source.getServer().overworld(), target);
        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.shrines.testsetup",
                target.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.shrines.testsetup.hint")
                .withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int reverseShrineTest(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        VillageBondService.AdminReverseResult result = VillageBondService.adminReverseTestSetup(
                source.getServer().overworld(), target);
        if (!result.reversed()) {
            source.sendSuccess(() -> Component.translatable(
                    "command.village-quest.questadmin.shrines.reverse.no_test", target.getDisplayName()
            ).withStyle(ChatFormatting.RED), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.shrines.reverse",
                target.getDisplayName(), CurrencyService.formatBalance(result.currencyRemoved())
        ).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable(
                "command.village-quest.questadmin.shrines.reverse.hint"
        ).withStyle(ChatFormatting.GOLD), false);
        return 1;
    }

    private static int setRouteTestEvent(CommandSourceStack source, int routeNumber, String eventKey) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        boolean changed = TradeRouteService.adminSetTestEvent(
                source.getServer().overworld(), player, routeNumber - 1, eventKey);
        return changed ? 1 : 0;
    }

    private static int toggleRouteMinimap(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            return 0;
        }
        TradeRouteService.toggleMinimap(source.getServer().overworld(), player);
        return 1;
    }

    private static int showReputation(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        QuestBookHelper.closeJournal(player);

        var world = source.getServer().overworld();
        source.sendSuccess(() -> Component.translatable("command.village-quest.reputation.header").withStyle(ChatFormatting.GOLD), false);
        for (Component line : ReputationService.buildOverview(world, player.getUUID())) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int showReputationForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        var world = source.getServer().overworld();
        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.reputation.header", target.getDisplayName()).withStyle(ChatFormatting.GOLD), false);
        for (Component line : ReputationService.buildOverview(world, target.getUUID())) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int adjustReputationForPlayer(CommandSourceStack source,
                                                 ServerPlayer target,
                                                 ReputationService.ReputationTrack track,
                                                 long amount,
                                                 boolean setValue) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (track == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.reputation.track.invalid").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        long clamped = Math.max(0L, Math.min(Integer.MAX_VALUE, amount));
        int current = ReputationService.get(world, target.getUUID(), track);
        int next = setValue ? (int) clamped : current + (int) clamped;
        if (setValue) {
            int delta = next - current;
            if (delta != 0) {
                ReputationService.add(world, target.getUUID(), track, delta);
            }
        } else {
            ReputationService.add(world, target.getUUID(), track, (int) clamped);
        }

        source.sendSuccess(() -> Component.translatable(
                setValue ? "command.village-quest.questadmin.reputation.set" : "command.village-quest.questadmin.reputation.add",
                target.getDisplayName(),
                ReputationService.displayName(track),
                next
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    static LiteralArgumentBuilder<CommandSourceStack> buildUiTestCommand() {
        return literal("uitest").executes(ctx -> AdminUiPreviewService.start(ctx.getSource()));
    }

    public static int summonQuestMaster(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        ServerLevel world = (ServerLevel) player.level();
        long summonCooldown = QuestMasterService.getPlayerSummonCooldownRemainingTicks(world, player.getUUID());
        if (summonCooldown > 0L) {
            source.sendSuccess(() -> Component.translatable(
                    "command.village-quest.questmaster.spawn.cooldown",
                    QuestMasterService.formatDuration(summonCooldown)
            ).withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (QuestMasterService.findNearbyQuestMaster(world, player.getX(), player.getY(), player.getZ()) != null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questmaster.spawn.exists").withStyle(ChatFormatting.GRAY), false);
            return 0;
        }

        if (QuestMasterService.spawnNearPlayer(world, player) == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questmaster.spawn.failed").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questmaster.spawn.success").withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int toggleQuestTracker(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        boolean enabled = QuestTrackerService.toggle(source.getServer().overworld(), player);
        source.sendSuccess(() -> Component.translatable(
                enabled ? "command.village-quest.questtracker.enabled" : "command.village-quest.questtracker.disabled"
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int setRouteApproach(CommandSourceStack source, int routeNumber, String rawApproach) {
        ServerPlayer player = source.getPlayer();
        if (player == null) return 0;
        TradeRouteIncidentApproach approach = TradeRouteIncidentApproach.byKey(rawApproach);
        if (approach == null || !TradeRouteService.setIncidentApproach(
                source.getServer().overworld(), player, routeNumber - 1, approach)) {
            player.sendSystemMessage(Component.translatable("command.village-quest.routes.approach.invalid")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        player.sendSystemMessage(Component.translatable("command.village-quest.routes.approach.set",
                routeNumber, approach.label(), approach.terms()).withStyle(ChatFormatting.AQUA), false);
        return 1;
    }

    private static int positionQuestTracker(CommandSourceStack source, boolean right) {
        ServerPlayer player=source.getPlayer();
        if(player==null) {
            source.sendFailure(Component.translatable("command.village-quest.questadmin.player_required"));
            return 0;
        }
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player,new de.quest.network.QuestTrackerPositionPayload(right));
        return 1;
    }

    private static int setQuestTracker(CommandSourceStack source, boolean enabled) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        QuestTrackerService.setEnabled(source.getServer().overworld(), player, enabled);
        source.sendSuccess(() -> Component.translatable(
                enabled ? "command.village-quest.questtracker.enabled" : "command.village-quest.questtracker.disabled"
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int startShardCacheForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (!ShardRelicQuestService.adminStartCacheHunt(world, target)) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.shardcache.failed").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.shardcache.self").withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.shardcache.other", target.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.shardcache.notify").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int teleportToShardCacheForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (!ShardRelicQuestService.adminTeleportToCache(world, target)) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.shardcachetp.failed").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.shardcachetp.self").withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.shardcachetp.other", target.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable("command.village-quest.questadmin.shardcachetp.notify").withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static int showWalletForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        long balance = CurrencyService.getBalance(source.getServer().overworld(), target.getUUID());
        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.wallet.show",
                target.getDisplayName(),
                CurrencyService.formatBalance(balance)
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int adjustWalletForPlayer(CommandSourceStack source,
                                             ServerPlayer target,
                                             long amount,
                                             CurrencyService.CurrencyUnit unit,
                                             WalletAdjustmentMode mode) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (unit == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.wallet.unit.invalid").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,target.getUUID())) {
            source.sendFailure(Component.translatable("command.village-quest.personal_reset.blocked")); return 0;
        }
        long delta = CurrencyService.toBase(amount, unit);
        long newBalance;
        if (mode == WalletAdjustmentMode.ADD) {
            newBalance = CurrencyService.addBalance(world, target.getUUID(), delta);
        } else {
            long currentBalance = CurrencyService.getBalance(world, target.getUUID());
            if (!CurrencyService.removeBalance(world, target.getUUID(), delta)) {
                source.sendSuccess(() -> Component.translatable(
                        "command.village-quest.questadmin.wallet.remove.insufficient",
                        target.getDisplayName(),
                        CurrencyService.formatBalance(currentBalance)
                ).withStyle(ChatFormatting.RED), false);
                return 0;
            }
            newBalance = CurrencyService.getBalance(world, target.getUUID());
            delta = -delta;
        }

        long finalDelta = delta;
        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.wallet.adjust",
                target.getDisplayName(),
                CurrencyService.formatDelta(finalDelta),
                CurrencyService.formatBalance(newBalance)
        ).withStyle(ChatFormatting.GREEN), false);
        if (shouldNotifyWalletTarget(source, target)) {
            target.sendSystemMessage(Component.translatable(
                    "command.village-quest.questadmin.wallet.adjust.notify",
                    CurrencyService.formatDelta(finalDelta),
                    CurrencyService.formatBalance(newBalance)
            ).withStyle(ChatFormatting.GRAY), false);
        }
        return 1;
    }

    private static int setWalletForPlayer(CommandSourceStack source,
                                          ServerPlayer target,
                                          long amount,
                                          CurrencyService.CurrencyUnit unit) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (unit == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.wallet.unit.invalid").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,target.getUUID())) {
            source.sendFailure(Component.translatable("command.village-quest.personal_reset.blocked")); return 0;
        }
        long newBalance = CurrencyService.setBalance(world, target.getUUID(), CurrencyService.toBase(amount, unit));
        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.wallet.set",
                target.getDisplayName(),
                CurrencyService.formatBalance(newBalance)
        ).withStyle(ChatFormatting.GREEN), false);
        if (shouldNotifyWalletTarget(source, target)) {
            target.sendSystemMessage(Component.translatable(
                    "command.village-quest.questadmin.wallet.set.notify",
                    CurrencyService.formatBalance(newBalance)
            ).withStyle(ChatFormatting.GRAY), false);
        }
        return 1;
    }

    private static boolean shouldNotifyWalletTarget(CommandSourceStack source, ServerPlayer target) {
        ServerPlayer executor = source.getPlayer();
        return executor == null || !executor.getUUID().equals(target.getUUID());
    }

    private static int spawnPilgrimForPlayer(CommandSourceStack source, ServerPlayer target) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        if (PilgrimService.findActivePilgrim(world) != null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.pilgrim.spawn.exists").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var pilgrim = PilgrimService.spawnNearPlayer(world, target, true);
        if (pilgrim == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.pilgrim.spawn.failed").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.pilgrim.spawn.success",
                target.getDisplayName()
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int despawnPilgrims(CommandSourceStack source) {
        int removed = PilgrimService.despawnAll(source.getServer().overworld());
        if (removed <= 0) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.pilgrim.despawn.none").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.pilgrim.despawn.success",
                removed
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int resetComplete(CommandSourceStack source) {
        var server = source.getServer();
        var world = server.overworld();
        int onlinePlayers = server.getPlayerList().getPlayers().size();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            QuestMasterUiService.close(player);
            QuestBookHelper.closeJournal(player);
            QuestTrackerService.closeTracker(player);
            PilgrimService.closeTrade(player);
        }

        QuestBookHelper.resetAllSessions();
        QuestTrackerService.resetAllRuntimeState();
        QuestMasterUiService.resetAllSessions();
        QuestDropTracker.clear();
        QuestHarvestTracker.clear();
        QuestSoundFeedback.resetRuntimeState();
        QuestPartyService.resetRuntimeState();
        MerchantSealQuestService.resetRuntimeState();
        SurveyorCompassQuestService.resetRuntimeState();
        ShadowsTradeRoadEncounterService.resetRuntimeState();
        TradeRouteService.despawnAll(world);
        EmptyCaravanStoryService.despawnAll(world);
        int removedQuestMasters = QuestMasterService.despawnAll(world);
        int removedPilgrims = PilgrimService.despawnAll(world);
        int removedTradeRoad = ShadowsTradeRoadEncounterService.despawnAll(world);
        QuestState.get(server).resetAllProgress();
        LivingVillageNetworkState.get(server).resetAllProgress();
        VillageGuildState.get(server).resetAllProgress();
        GuildTownSharedState.get(server).resetAllProgress();

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            player.sendSystemMessage(Component.translatable("command.village-quest.questadmin.reset.complete.notify").withStyle(ChatFormatting.GRAY), false);
        }

        source.sendSuccess(() -> Component.translatable(
                "command.village-quest.questadmin.reset.complete.success",
                onlinePlayers,
                removedQuestMasters,
                removedPilgrims + removedTradeRoad
        ).withStyle(ChatFormatting.GREEN), false);
        return 1;
    }

    private static int setPilgrimRumorOverride(CommandSourceStack source, ServerPlayer target, boolean enabled) {
        if (target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }

        var world = source.getServer().overworld();
        PilgrimContractService.adminSetRumorUnlocked(world, target, enabled);
        refreshQuestUi(world, target);

        ServerPlayer sourcePlayer = source.getPlayer();
        if (sourcePlayer != null && sourcePlayer.getUUID().equals(target.getUUID())) {
            source.sendSuccess(() -> Component.translatable(
                    enabled
                            ? "command.village-quest.questadmin.pilgrim.rumor.unlock.self"
                            : "command.village-quest.questadmin.pilgrim.rumor.lock.self"
            ).withStyle(ChatFormatting.GREEN), false);
            return 1;
        }

        source.sendSuccess(() -> Component.translatable(
                enabled
                        ? "command.village-quest.questadmin.pilgrim.rumor.unlock.other"
                        : "command.village-quest.questadmin.pilgrim.rumor.lock.other",
                target.getDisplayName()
        ).withStyle(ChatFormatting.GREEN), false);
        target.sendSystemMessage(Component.translatable(
                enabled
                        ? "command.village-quest.questadmin.pilgrim.rumor.unlock.notify"
                        : "command.village-quest.questadmin.pilgrim.rumor.lock.notify"
        ).withStyle(ChatFormatting.GRAY), false);
        return 1;
    }

    private static CurrencyService.CurrencyUnit parseCurrencyUnit(String raw) {
        return CurrencyService.parseUnit(raw);
    }

    private static int showParty(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        if (!QuestPartyService.isEnabled(source.getServer())) {
            source.sendSuccess(() -> Component.translatable("message.village-quest.party.unavailable").withStyle(ChatFormatting.GRAY), false);
            return 0;
        }
        QuestPartyService.PartySnapshot snapshot = QuestPartyService.snapshot(player);
        source.sendSuccess(() -> snapshot.summary().copy(), false);
        if (!snapshot.hasParty()) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.party.none").withStyle(ChatFormatting.GRAY), false);
            return 1;
        }
        for (QuestPartyService.PartyMemberView member : snapshot.members()) {
            Component line = member.name().copy();
            if (member.leader()) {
                line = line.copy().append(Component.literal(" ")).append(Component.translatable("command.village-quest.party.member.leader").withStyle(ChatFormatting.GOLD));
            }
            if (member.self()) {
                line = line.copy().append(Component.literal(" ")).append(Component.translatable("command.village-quest.party.member.self").withStyle(ChatFormatting.GRAY));
            }
            Component finalLine = line;
            source.sendSuccess(() -> finalLine, false);
        }
        return 1;
    }

    private static int inviteToParty(CommandSourceStack source, ServerPlayer target) {
        ServerPlayer player = source.getPlayer();
        if (player == null || target == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.invite(source.getServer().overworld(), player, target) ? 1 : 0;
    }

    private static int acceptPartyInvite(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.acceptInvite(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int declinePartyInvite(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.declineInvite(source.getServer(), player) ? 1 : 0;
    }

    private static int leaveParty(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.leave(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int acceptPartyDailyShare(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.acceptDailyOffer(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int declinePartyDailyShare(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.declineDailyOffer(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int acceptPartyWeeklyShare(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.acceptWeeklyOffer(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int declinePartyWeeklyShare(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.declineWeeklyOffer(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int acceptPartyStoryShare(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.acceptStoryOffer(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int partyStoryShare(CommandSourceStack source, de.quest.quest.story.StoryLane lane, boolean accept) {
        ServerPlayer player=source.getPlayer();
        if (player==null) return 0;
        var world=source.getServer().overworld();
        return (accept ? QuestPartyService.acceptStoryOffer(world,player,lane)
                : QuestPartyService.declineStoryOffer(world,player,lane)) ? 1 : 0;
    }

    private static int declinePartyStoryShare(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.declineStoryOffer(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int acceptPartyPilgrimShare(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.acceptPilgrimOffer(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int declinePartyPilgrimShare(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.declinePilgrimOffer(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static int disbandParty(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        if (player == null) {
            source.sendSuccess(() -> Component.translatable("command.village-quest.questadmin.player_required").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        return QuestPartyService.disband(source.getServer().overworld(), player) ? 1 : 0;
    }

    private static ReputationService.ReputationTrack parseReputationTrack(String raw) {
        return ReputationService.parseTrack(raw);
    }

    private static VillageProjectType parseProject(String raw) {
        return VillageProjectType.fromId(raw);
    }

    private static void refreshQuestUi(net.minecraft.server.level.ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }
        QuestBookHelper.refreshQuestBook(world, player);
        QuestTrackerService.refresh(world, player);
        QuestMasterUiService.refreshIfOpen(world, player);
        PilgrimService.refreshIfTrading(world, player);
    }

    private enum WalletAdjustmentMode {
        ADD,
        REMOVE
    }
}
