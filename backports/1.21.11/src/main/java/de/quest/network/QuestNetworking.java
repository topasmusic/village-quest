package de.quest.network;

import de.quest.caravan.TradeRouteService;
import de.quest.caravan.RegionalDispatchService;
import de.quest.config.ClientPreferenceService;
import de.quest.economy.ProsperityService;
import de.quest.ferry.FerryWizard;
import de.quest.pilgrim.PilgrimService;
import de.quest.quest.QuestBookHelper;
import de.quest.quest.QuestTrackerService;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.weekly.WeeklyQuestService;
import de.quest.questmaster.QuestMasterUiService;
import de.quest.shrine.VillageBondService;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public final class QuestNetworking {
    private QuestNetworking() {}

    private static void executeAction(ServerPlayer player, Runnable action) {
        executeAction(player, action, () -> {});
    }

    private static void executeAction(ServerPlayer player, Runnable action, Runnable blocked) {
        player.level().getServer().execute(() -> {
            if (player.isRemoved() || player.connection != null && !player.connection.isAcceptingMessages()) return;
            if (!ProgressionProtocol.require(player)) return;
            if (de.quest.shrine.VillageIntroRequestService.blocksActions(player.level(), player.getUUID())
                    && !de.quest.shrine.VillageIntroRequestService.recoverBeforeActions(player)) {
                blocked.run();
                return;
            }
            action.run();
        });
    }

    private static void navigationBlocked(ServerPlayer player, UiNavigationPayload.Open request) {
        if (!ServerPlayNetworking.canSend(player, UiNavigationPayload.Reply.ID)) return;
        ServerPlayNetworking.send(player, new UiNavigationPayload.Reply(request.requestId(), true));
        ServerPlayNetworking.send(player, new UiNavigationPayload.Reply(request.requestId(), false, false,
                Component.translatable("screen.village-quest.quest_dialog.progression_blocked")));
    }

    private static void openView(ServerPlayer player, UiNavigationPayload.Open request) {
        if (!ServerPlayNetworking.canSend(player, UiNavigationPayload.Reply.ID)) return;
        ServerPlayNetworking.send(player, new UiNavigationPayload.Reply(request.requestId(), true));
        var reply = new UiNavigationPayload.Reply(request.requestId(), false);
        try {
            var world = player.level().getServer().overworld();
            switch (request.target()) {
                case JOURNAL, JOURNAL_QUESTS -> QuestBookHelper.openJournal(world, player,
                        request.target() == UiNavigationPayload.Target.JOURNAL_QUESTS);
                case SETTINGS -> de.quest.config.QuestSetupService.openLinked(player);
                case PROSPERITY -> de.quest.economy.ProsperityService.open(world, player);
                case CARAVAN_MAP -> {
                    if (TradeRouteService.hasRouteAccess(world, player.getUUID())) TradeRouteService.openMap(world, player);
                    else player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.village-quest.trade_route.locked"), true);
                }
                case CARAVAN_ROUTE -> {
                    try {
                        TradeRouteService.handleMasterAction(player, new VillageNetworkPayloads.CaravanMasterActionPayload(
                                java.util.UUID.fromString(request.context()), VillageNetworkPayloads.CaravanMasterActionPayload.VIEW_ROUTE));
                    } catch (IllegalArgumentException invalid) { return; }
                }
                case CARAVAN_RENAME -> TradeRouteService.renameRoute(world, player, request.selection(), request.context());
                case PLANNING_MAP -> de.quest.kingdom.StoryRewardViews.showPlanningMap(player);
                case COUNCIL -> reply = new UiNavigationPayload.Reply(request.requestId(), false, false,
                        de.quest.kingdom.KingdomBuildingService.openNearbyCouncil(player, request.context()));
                case DIALOG -> {
                    var result = de.quest.kingdom.QuestActionDialogs.select(player, request.context(), request.selection());
                    reply = new UiNavigationPayload.Reply(request.requestId(), false, result.close(), result.feedback());
                }
                case QUEST_MASTER -> de.quest.commands.QuestCommands.summonQuestMaster(player.createCommandSourceStack());
                case JOURNAL_DETAIL -> openJournalDetail(player, request.selection());
                case WORKSHOP, HALL_PLAN, HALL_COLLECTION, HALL_RESTORATION, HALL_MOVE,
                        HALL_VISITORS, HALL_DRAFT_RESUME, HALL_DRAFT_CLEAR, HALL_ATTACH, HALL_SITE_ACTION,
                        HALL_EXPANSION, HALL_EXPANSION_CONFIRM, HALL_PLACEMENT_CONFIRM ->
                        de.quest.hall.HallService.navigate(player, request.target(), request.context(), request.selection());
                case BOARD_TRUST -> de.quest.reputation.ReputationInteractionService.open(player,
                        new ReputationPayloads.OpenPayload(0, request.position(), 0));
                case QUESTMASTER_TRUST -> de.quest.reputation.ReputationInteractionService.open(player,
                        new ReputationPayloads.OpenPayload(1, net.minecraft.core.BlockPos.ZERO, request.selection()));
                case CHRONICLE_PAGE -> {
                    if (QuestBookHelper.isJournalOpen(player.getUUID()) && ServerPlayNetworking.canSend(player, JournalChroniclePayload.ID))
                        ServerPlayNetworking.send(player, de.quest.guildtown.GuildTownService.chroniclePage(world, player, request.selection()));
                }
                case BOARD_DISPATCH, BOARD_STORY -> VillageBondService.handleNoticeJourneyAction(player,
                        new VillageNetworkPayloads.NoticeJourneyActionPayload(request.position().getX(),
                                request.position().getY(), request.position().getZ(),
                                request.target() == UiNavigationPayload.Target.BOARD_DISPATCH
                                        ? VillageNetworkPayloads.NoticeJourneyActionPayload.DISPATCH
                                        : VillageNetworkPayloads.NoticeJourneyActionPayload.REFRESH));
                case TRUST_DISPATCH -> {
                    var parts = request.context().split(" ", 2);
                    if (parts.length != 2) return;
                    try {
                        de.quest.reputation.ReputationInteractionService.handle(player, new ReputationPayloads.ActionPayload(
                                java.util.UUID.fromString(parts[0]), ReputationPayloads.NONE, Long.parseLong(parts[1]),
                                ReputationPayloads.ActionPayload.OPEN_DISPATCH, 0, 0));
                    } catch (IllegalArgumentException invalid) { return; }
                }
            }
        } finally {
            ServerPlayNetworking.send(player, reply);
        }
    }

    private static void openJournalDetail(ServerPlayer player, int action) {
        var world = (ServerLevel) player.level();
        if (action == Payloads.JournalActionPayload.ACTION_RAPHAEL_NOTEBOOK) {
            de.quest.quest.special.RaphaelQuestService.openNotebook(world, player);
        } else if (action == Payloads.JournalActionPayload.ACTION_FERRY_JOURNAL) {
            de.quest.ferry.FerryRuneAdventure.answer(player, new RuneSightPayload.Answer(RuneSightPayload.Answer.OPEN, 0));
        } else if (QuestBookHelper.isJournalOpen(player.getUUID())) {
            if (action == Payloads.JournalActionPayload.ACTION_DISCOVERIES) {
                de.quest.ferry.PhaseBAdventure.open(player);
            } else if (Payloads.JournalActionPayload.isExpeditionAction(action)) {
                de.quest.ferry.PhaseBAdventure.open(player, action - Payloads.JournalActionPayload.ACTION_EXPEDITION_FIRST);
            } else if (action == Payloads.JournalActionPayload.ACTION_STORY_REWARDS) {
                de.quest.reward.StoryRewardService.claim(player, true);
                QuestBookHelper.refreshQuestBook(world, player);
            }
        }
    }

    public static void register() {
        Payloads.register();
        ServerPlayNetworking.registerGlobalReceiver(UiNavigationPayload.Open.ID, (request, context) ->
                executeAction(context.player(), () -> openView(context.player(), request),
                        () -> navigationBlocked(context.player(), request)));
        ServerPlayNetworking.registerGlobalReceiver(InnQuestChoicesPayload.Select.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.kingdom.QuestActionDialogs.choose(context.player(),
                        payload.token().toString(),payload.index())));
        ServerPlayNetworking.registerGlobalReceiver(HallPayload.PlacementAction.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.hall.HallService.placementAction(context.player(), payload.kind())));
        ServerPlayNetworking.registerGlobalReceiver(HallPayload.ExpansionAction.ID,(payload,context) ->
                executeAction(context.player(),() -> de.quest.hall.HallService.expansionAction(context.player(),payload)));
        ServerPlayNetworking.registerGlobalReceiver(HallPayload.RepairAction.ID,(payload, context) ->
                executeAction(context.player(),() -> de.quest.hall.HallService.restorationAction(context.player(),payload)));
        ServerPlayNetworking.registerGlobalReceiver(GameplayStatsEvent.ID,(payload,context) -> {
            if (payload.metric().equals("snapshot.request")) context.player().level().getServer().execute(() ->
                    GameplayStatsSnapshot.send(context.player()));
        });
        ServerPlayNetworking.registerGlobalReceiver(ExactVersionPayload.ID,(payload,context) -> {});
        ServerPlayNetworking.registerGlobalReceiver(EncounterQuestPayloads.Action.ID,(payload,context)->
                executeAction(context.player(),()->de.quest.ambient.EncounterQuestService.handle(context.player(),payload)));
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->de.quest.quest.special.FriendsQuestUiService.disconnected(handler.player.getUUID()));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(de.quest.quest.special.FriendsQuestUiService::stopped);
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(de.quest.quest.special.RaphaelQuestService::tickMusic);
        ServerPlayNetworking.registerGlobalReceiver(FriendsQuestPayloads.Action.ID,(payload,context) ->
                executeAction(context.player(), () -> de.quest.quest.special.FriendsQuestUiService.handle(context.player(),payload)));
        ServerPlayNetworking.registerGlobalReceiver(QuestSetupPayloads.Open.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.config.QuestSetupService.open(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(QuestSetupPayloads.Save.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.config.QuestSetupService.save(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(MarketPayloads.Action.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.kingdom.KingdomMarketUiService.handle(context.server(),context.player(),payload)));
        ServerPlayNetworking.registerGlobalReceiver(CaravanTradePayload.Buy.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.caravan.TradeRouteService.buyFromCaravan(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(BuildingPayloads.Action.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.kingdom.KingdomBuildingService.handle(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(BuildingPayloads.CompactAction.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.kingdom.KingdomBuildingService.handleCompact(context.player(), payload),
                        () -> de.quest.kingdom.KingdomBuildingService.replyCompact(context.player(), payload,
                                "screen.village-quest.quest_dialog.progression_blocked")));
        ServerPlayNetworking.registerGlobalReceiver(RewardPayloads.Action.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.reward.VanillaRewardService.handle(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ReputationPayloads.PagePayload.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.reputation.ReputationInteractionService.page(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ReputationPayloads.OpenPayload.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.reputation.ReputationInteractionService.open(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ReputationPayloads.ActionPayload.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.reputation.ReputationInteractionService.handle(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(OdranDialogPayload.Action.ID, (payload, context) ->
                context.server().execute(() -> FerryWizard.handleDialogAction(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(RuneSightPayload.Answer.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.ferry.FerryRuneAdventure.answer(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(PhaseBNotebookPayload.Action.ID, (payload, context) ->
                executeAction(context.player(), () -> de.quest.ferry.PhaseBAdventure.action(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.AbandonQuestPayload.ID, (payload, context) ->
                executeAction(context.player(), () -> QuestTrackerService.abandon(context.player(), payload.quest(), payload.token())));
        ServerPlayNetworking.registerGlobalReceiver(StoryPausePayload.ID, (payload, context) ->
                executeAction(context.player(), () -> {
                    var player = context.player();
                    var arc = payload.arc();
                    if (arc != null) de.quest.quest.story.StoryQuestService.requestPause(
                            context.server().overworld(), player, arc, payload.chapter(), payload.pause());
                }));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.JournalActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> {
                ServerLevel world = (ServerLevel) player.level();
                if (payload.action() == 2) {
                    de.quest.ambient.EncounterQuestService.cancel(player);
                } else if (payload.action() == Payloads.JournalActionPayload.ACTION_RAPHAEL_NOTEBOOK) {
                    de.quest.quest.special.RaphaelQuestService.openNotebook(world, player);
                } else if (payload.action() == Payloads.JournalActionPayload.ACTION_FERRY_JOURNAL) {
                    de.quest.ferry.FerryRuneAdventure.answer(player, new RuneSightPayload.Answer(RuneSightPayload.Answer.OPEN, 0));
                } else if (payload.action() == Payloads.JournalActionPayload.ACTION_DISCOVERIES
                        && QuestBookHelper.isJournalOpen(player.getUUID())) {
                    de.quest.ferry.PhaseBAdventure.open(player);
                } else if (payload.action() == Payloads.JournalActionPayload.ACTION_HALL
                        && QuestBookHelper.isJournalOpen(player.getUUID())) {
                    de.quest.hall.HallService.menu(player);
                } else if (Payloads.JournalActionPayload.isExpeditionAction(payload.action())
                        && QuestBookHelper.isJournalOpen(player.getUUID())) {
                    de.quest.ferry.PhaseBAdventure.open(player,payload.action()-Payloads.JournalActionPayload.ACTION_EXPEDITION_FIRST);
                } else if (payload.action() == Payloads.JournalActionPayload.ACTION_STORY_REWARDS
                        && QuestBookHelper.isJournalOpen(player.getUUID())) {
                    de.quest.reward.StoryRewardService.claim(player,true);
                    QuestBookHelper.refreshQuestBook(world, player);
                } else if (payload.action() == Payloads.JournalActionPayload.ACTION_SHOW_COMPACT_TITLE
                        || payload.action() == Payloads.JournalActionPayload.ACTION_HIDE_COMPACT_TITLE) {
                    de.quest.kingdom.CrownCompactsRewards.setJournalTitle(world, player,
                            payload.action() == Payloads.JournalActionPayload.ACTION_SHOW_COMPACT_TITLE);
                } else if (payload.action() == Payloads.JournalActionPayload.ACTION_CANCEL_DAILY) {
                    if (DailyQuestService.isDailyActive(world, player.getUUID())) {
                        DailyQuestService.cancelToday(world, player.getUUID());
                        QuestBookHelper.refreshQuestBook(world, player);
                    }
                } else if (payload.action() == Payloads.JournalActionPayload.ACTION_CANCEL_WEEKLY) {
                    if (WeeklyQuestService.isWeeklyActive(world, player.getUUID())) {
                        WeeklyQuestService.cancelThisWeek(world, player.getUUID());
                        QuestBookHelper.refreshQuestBook(world, player);
                    }
                }
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.PilgrimTradeActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> PilgrimService.handleTradeAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.PilgrimTradeSessionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> PilgrimService.handleTradeSession(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.EconomyActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> ProsperityService.handleAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.QuestMasterActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> QuestMasterUiService.handleAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.QuestMasterPartyActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> QuestMasterUiService.handlePartyAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.QuestMasterSessionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> QuestMasterUiService.handleSession(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.TradeRouteActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> TradeRouteService.handleMapAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.WayshrineTravelPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> VillageBondService.handleTravel(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.WayshrineRenamePayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> VillageBondService.handleRename(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.NoticeBoardActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> VillageBondService.handleNoticeBoardAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.NoticeJourneyActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> VillageBondService.handleNoticeJourneyAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.RegionalDispatchActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> RegionalDispatchService.handleAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.CaravanMasterActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> TradeRouteService.handleMasterAction(player, payload));
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.ClientPreferencesPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> {
                ClientPreferenceService.update(player, payload);
                QuestTrackerService.applyClientDefault(
                        context.server().overworld(), player, payload.questTrackerEnabledByDefault());
            });
        });

        ServerPlayNetworking.registerGlobalReceiver(Payloads.QuestTrackerActionPayload.ID, (payload, context) -> {
            ServerPlayer player = context.player();
            executeAction(context.player(), () -> QuestTrackerService.toggle(context.server().overworld(), player));
        });
    }
}
