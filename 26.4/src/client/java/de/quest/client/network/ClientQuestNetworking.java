package de.quest.client.network;

import de.quest.client.config.VillageQuestClientConfig;
import de.quest.client.hud.QuestTrackerHud;
import de.quest.client.screen.AdminJournalScreen;
import de.quest.client.screen.CompatScreen;
import de.quest.client.screen.FerryReadingScreen;
import de.quest.client.screen.JournalScreen;
import de.quest.client.screen.JournalScreenData;
import de.quest.client.screen.PilgrimTradeScreen;
import de.quest.client.screen.ProsperityScreen;
import de.quest.client.screen.QuestMasterScreen;
import de.quest.client.screen.TradeRouteMapScreen;
import de.quest.client.screen.WayshrineScreen;
import de.quest.client.screen.GuildNoticeBoardScreen;
import de.quest.client.screen.NoticeJourneyScreen;
import de.quest.client.screen.RegionalDispatchScreen;
import de.quest.client.screen.CaravanMasterScreen;
import de.quest.client.screen.GuildPathScreen;
import de.quest.client.hud.TradeRouteMinimapHud;
import de.quest.network.FerryReadingPayload;
import de.quest.network.Payloads;
import de.quest.network.VillageNetworkPayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.ArrayList;
import java.util.List;

public final class ClientQuestNetworking {
    private ClientQuestNetworking() {}

    private static net.minecraft.client.gui.screens.Screen currentScreen(net.minecraft.client.Minecraft client) {
        if (de.quest.client.screen.UiTestTour.active()) return null;
        return client.gui.screen() instanceof de.quest.client.screen.VanillaRewardScreen rewards ? rewards.parent() : client.gui.screen();
    }

    private static void setScreen(net.minecraft.client.Minecraft client, net.minecraft.client.gui.screens.Screen screen) {
        if (de.quest.client.screen.UiTestTour.active() || !UiNavigation.allowWindow(client, screen)) return;
        if (screen instanceof CompatScreen view && view.navigationParent() == null && UiNavigation.accepted(client) != null
                && !(currentScreen(client) instanceof de.quest.client.screen.InnQuestChoicesScreen)
                && !(screen instanceof de.quest.client.screen.HallProjectsScreen)
                && !(screen instanceof de.quest.client.screen.HallSiteScreen))
            view.navigationParent(currentScreen(client));
        if (client.gui.screen() instanceof de.quest.client.screen.VanillaRewardScreen rewards
                && !(screen instanceof de.quest.client.screen.VanillaRewardScreen)) { rewards.parent(screen); return; }
        client.gui.setScreen(screen);
    }

    private static boolean canOpen(Minecraft client) {
        var current = currentScreen(client);
        return !UiNavigation.discarded(client)
                && (UiNavigation.accepted(client) != null || current == null || current instanceof ChatScreen);
    }

    private static <S extends Screen> S findView(Minecraft client, Class<S> type) {
        for (var current = currentScreen(client); current != null;
                current = current instanceof CompatScreen view ? view.navigationParent() : null) {
            if (type.isInstance(current)) return type.cast(current);
        }
        return null;
    }

    public static void syncPreferences() {
        var config = VillageQuestClientConfig.get();
        if (ClientPlayNetworking.canSend(Payloads.ClientPreferencesPayload.ID)) {
            var player=net.minecraft.client.Minecraft.getInstance().player;
            ClientPlayNetworking.send(new Payloads.ClientPreferencesPayload(config.questTrackerEnabledByDefault(),
                    config.chatNoticeMask(player==null?null:player.getUUID()),config.questProgressSounds(),config.questProgressSoundVolume()));
        }
    }

    public static void register() {
        Payloads.register();
        UiNavigation.register();
        de.quest.client.hud.FerryHintHud.register();
        de.quest.client.render.RuneSightRenderer.register();
        de.quest.client.render.HallRenderer.register();
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.Preview.ID, (view, context) ->
                context.client().execute(() -> {
                    if (!UiNavigation.discarded(context.client())
                            || view.mode() == de.quest.network.HallPayload.PreviewMode.CLEARED)
                        de.quest.client.render.HallRenderer.preview(context.client(), view);
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.Projects.ID, (view, context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (UiNavigation.discarded(client)) return;
                    var current = currentScreen(client);
                    var projects = findView(client, de.quest.client.screen.HallProjectsScreen.class);
                    var request = UiNavigation.accepted(client);
                    if (projects != null) {
                        projects.update(view);
                        return;
                    }
                    if (canOpen(client) || current instanceof JournalScreen || current instanceof de.quest.client.screen.HallCollectionScreen) {
                        if (current instanceof de.quest.client.screen.HallCollectionScreen collection) current = collection.returnScreen();
                        var screen = new de.quest.client.screen.HallProjectsScreen(current instanceof ChatScreen ? null : current, view);
                        if (request != null) screen.focus(request.context());
                        setScreen(client, screen);
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.Collection.ID, (view, context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (UiNavigation.discarded(client)) return;
                    var parent = currentScreen(client);
                    if (parent instanceof de.quest.client.screen.HallCollectionScreen collection) collection.update(view);
                    else if (canOpen(client) || parent instanceof de.quest.client.screen.HallProjectsScreen) {
                        var screen = new de.quest.client.screen.HallCollectionScreen(parent instanceof ChatScreen ? null : parent, view);
                        if (parent instanceof de.quest.client.screen.HallProjectsScreen workshop) workshop.collection(screen);
                        setScreen(client, screen);
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.Figures.ID, (view, context) ->
                context.client().execute(() -> de.quest.client.render.HallRenderer.figures(context.client(), view)));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.MemoryStones.ID, (view, context) ->
                context.client().execute(() -> de.quest.client.render.HallRenderer.memoryStones(context.client(), view)));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.Planner.ID,(view,context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (UiNavigation.discarded(client)) return;
                    var current=currentScreen(client);
                    if (current instanceof de.quest.client.screen.HallExpansionScreen expansion && expansion.token().equals(view.token()))
                        expansion.update(view);
                    else if (view.request() == 0 && (canOpen(client) || current instanceof de.quest.client.screen.HallProjectsScreen))
                        setScreen(client,new de.quest.client.screen.HallExpansionScreen(current instanceof ChatScreen ? null : current,view));
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.RepairStatus.ID,(view,context) ->
                context.client().execute(() -> {
                    if (currentScreen(context.client()) instanceof de.quest.client.screen.HallManagementScreen management)
                        management.updateRepairStatus(view);
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.Restoration.ID,(view,context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (UiNavigation.discarded(client)) return;
                    var current=currentScreen(client);
                    if (current instanceof de.quest.client.screen.HallRestorationScreen restoration && restoration.project().equals(view.project()))
                        restoration.update(view);
                    else if (view.opening() && (canOpen(client) || current instanceof de.quest.client.screen.HallManagementScreen))
                        setScreen(client,new de.quest.client.screen.HallRestorationScreen(current instanceof ChatScreen ? null : current,view));
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.Construction.ID, (view, context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (UiNavigation.discarded(client)) return;
                    var current = currentScreen(client);
                    var screen = findView(client, de.quest.client.screen.ConstructionProjectScreen.class);
                    if (screen != null && screen.project().equals(view.project())) {
                        screen.update(view);
                        if (view.opening() && current instanceof de.quest.client.screen.HallSiteScreen) setScreen(client, screen);
                    } else if (view.opening() && (canOpen(client) || current instanceof de.quest.client.screen.HallSiteScreen))
                        setScreen(client, new de.quest.client.screen.ConstructionProjectScreen(view));
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.HallPayload.Site.ID, (view, context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (UiNavigation.discarded(client)) return;
                    var current = currentScreen(client);
                    if (current instanceof de.quest.client.screen.HallSiteScreen hall) hall.update(view);
                    else if (current instanceof de.quest.client.screen.HallExpansionScreen planner
                            && UiNavigation.accepted(client) != null)
                        setScreen(client, new de.quest.client.screen.HallSiteScreen(planner.parent(), view));
                    else if (canOpen(client) || current instanceof de.quest.client.screen.ConstructionProjectScreen
                            || current instanceof de.quest.client.screen.HallManagementScreen)
                        setScreen(client, new de.quest.client.screen.HallSiteScreen(current instanceof ChatScreen ? null : current, view));
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.PhaseBNotebookPayload.ID,(view,context) ->
                context.client().execute(() -> {
                    if (UiNavigation.discarded(context.client())) return;
                    var screen=currentScreen(context.client());
                    if (view.feedback()==10) {
                        if (screen instanceof de.quest.client.screen.PhaseBNotebookScreen notebook && notebook.matchesResponse(view))
                            setScreen(context.client(),null);
                        return;
                    }
                    if(screen instanceof de.quest.client.screen.PhaseBNotebookScreen notebook) notebook.update(view);
                    else if (canOpen(context.client()) || screen instanceof JournalScreen)
                        setScreen(context.client(),new de.quest.client.screen.PhaseBNotebookScreen(screen,view));
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.StoryRewardOverviewPayload.ID, (payload, context) ->
                context.client().execute(() -> setScreen(context.client(), new de.quest.client.screen.StoryRewardOverviewScreen(
                        currentScreen(context.client()), payload))));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.RuneSightPayload.ID, (payload, context) ->
                context.client().execute(() -> de.quest.client.render.RuneSightRenderer.receive(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.RuneSightPayload.Lesson.ID, (payload, context) ->
                context.client().execute(() -> de.quest.client.render.RuneSightRenderer.receiveLesson(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.OdranDialogPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    var client = context.client();
                    if (currentScreen(client) instanceof de.quest.client.screen.OdranDialogScreen dialog) dialog.update(payload);
                    else setScreen(client, new de.quest.client.screen.OdranDialogScreen(payload));
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.InnQuestChoicesPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    var client=context.client();
                    var current = client.gui.screen();
                    if (UiNavigation.discarded(client) || payload.idleOnly() && current != null) return;
                    if (current instanceof de.quest.client.screen.InnQuestChoicesScreen dialog
                            && dialog.actionPending() && UiNavigation.accepted(client) == null) return;
                    if (current == null || current instanceof de.quest.client.screen.InnQuestChoicesScreen)
                        setScreen(client, new de.quest.client.screen.InnQuestChoicesScreen(payload));
                }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client) -> JournalScreen.clearJourneyMemory());
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.RuneSightPayload.Journal.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (UiNavigation.discarded(context.client())) return;
                    var screen = currentScreen(context.client());
                    if (payload.feedback()==4) {
                        if (screen instanceof de.quest.client.screen.FerryAdventureScreen adventure && adventure.matchesResponse(payload))
                            setScreen(context.client(),null);
                        return;
                    }
                    if (screen instanceof de.quest.client.screen.FerryAdventureScreen adventure) adventure.update(payload);
                    else if (payload.feedback() == 0 && screen instanceof de.quest.client.screen.JournalScreen)
                        setScreen(context.client(), new de.quest.client.screen.FerryAdventureScreen(screen, payload));
                }));
        ClientPlayNetworking.registerGlobalReceiver(FerryReadingPayload.Hint.ID, (payload, context) ->
                context.client().execute(() -> de.quest.client.hud.FerryHintHud.receive(context.client(), payload)));
        ClientPlayNetworking.registerGlobalReceiver(FerryReadingPayload.ID, (payload, context) ->
                context.client().execute(() -> setScreen(context.client(), new FerryReadingScreen(payload.entry()))));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.EncounterQuestPayloads.View.ID,(payload,context)->context.client().execute(()->{
            if(currentScreen(context.client()) instanceof de.quest.client.screen.EncounterQuestScreen screen && screen.session().equals(payload.session())){
                if(payload.valid())screen.update(payload);else setScreen(context.client(),null);
            }else if(payload.valid())setScreen(context.client(),new de.quest.client.screen.EncounterQuestScreen(payload));
        }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.ExactVersionPayload.ID,(payload,context) -> {});
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client) -> QuestTrackerHud.update(QuestTrackerHud.TrackerState.disabled()));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.FriendsQuestPayloads.View.ID,(payload,context) -> context.client().execute(() -> {
            var current=currentScreen(context.client());
            var questScreen=current instanceof de.quest.client.screen.StoryRewardOverviewScreen reward?reward.parent():current;
            if(questScreen instanceof de.quest.client.screen.FriendsQuestScreen screen && screen.session().equals(payload.session())) {
                screen.update(payload);if(!payload.valid() && current==screen)setScreen(context.client(),null);
            } else if(payload.initial() && payload.valid()) {
                var previous = currentScreen(context.client());
                setScreen(context.client(), new de.quest.client.screen.FriendsQuestScreen(payload,
                        payload.who().equals("ravel") && previous instanceof de.quest.client.screen.JournalScreen ? previous : null));
            }
        }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.VillageCheckPayload.ID,(payload,context) ->
                context.client().execute(() -> {
                    de.quest.client.hud.VillageCheckHighlights.receive(context.client(),payload);
                    if(context.client().level!=null && context.client().level.dimension().identifier().toString().equals(payload.dimension())) {
                        if(currentScreen(context.client()) instanceof de.quest.client.screen.VillageCheckScreen screen) screen.updateData(payload);
                        else if(payload.initial() && !payload.markers().isEmpty()) context.client().gui.setScreen(new de.quest.client.screen.VillageCheckScreen(payload));
                    }
                }));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(de.quest.client.hud.VillageCheckHighlights::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client) -> de.quest.client.hud.VillageCheckHighlights.clear());
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.NpcSpeechPayload.ID,(payload,context) ->
                context.client().execute(() -> de.quest.client.hud.NpcSpeechHud.receive(payload)));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.CaravanTradePayload.ID,(payload,context) ->
                context.client().execute(() -> {
                    var client=context.client();
                    if (currentScreen(client) instanceof de.quest.client.screen.CaravanTradeScreen trader) trader.update(payload);
                    else if (payload.feedback().getString().isEmpty())
                        setScreen(client,new de.quest.client.screen.CaravanTradeScreen(payload));
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.MarketPayloads.View.ID,(payload,context) -> context.client().execute(() -> {
            if(currentScreen(context.client()) instanceof de.quest.client.screen.MarketScreen screen && screen.session().equals(payload.session())) {
                if(screen.updateData(payload) && !payload.active()) setScreen(context.client(),null);
            }
            else if(payload.initial() && payload.active() && canOpen(context.client())
                    && !de.quest.client.screen.MarketScreen.wasClosed(payload.session()))
                setScreen(context.client(),new de.quest.client.screen.MarketScreen(payload));
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client) -> de.quest.client.screen.MarketScreen.disconnected());
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.BuildingPayloads.View.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (currentScreen(context.client()) instanceof de.quest.client.screen.BuildingScreen screen && screen.session().equals(payload.session())) screen.updateData(payload);
                    else if (payload.open()) {
                        var screen=new de.quest.client.screen.BuildingScreen(payload);
                        var request=UiNavigation.accepted(context.client());
                        if (request!=null && request.target()==de.quest.network.UiNavigationPayload.Target.COUNCIL)
                            screen.focusCouncilPage(request.context());
                        setScreen(context.client(),screen);
                    }
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.BuildingPayloads.CompactResult.ID, (result, context) ->
                context.client().execute(() -> {
                    var screen = findView(context.client(), de.quest.client.screen.BuildingScreen.class);
                    if (screen != null && screen.session().equals(result.session())) screen.compactResult(result);
                }));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(de.quest.client.screen.BuildingScreen::tickHighlights);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> de.quest.client.screen.BuildingScreen.clearHighlights());
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.RewardPayloads.View.ID, (payload, context) ->
                context.client().execute(() -> setScreen(context.client(), new de.quest.client.screen.VanillaRewardScreen(payload, currentScreen(context.client())))));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.UiTestTourPayload.ID, (payload, context) ->
                context.client().execute(de.quest.client.screen.UiTestTour::start));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> de.quest.client.screen.UiTestTour.disconnected());
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.ReputationPayloads.ViewPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (UiNavigation.discarded(context.client())) return;
            var journal = findView(context.client(), JournalScreen.class);
            if (journal != null) journal.updateReputation(payload.view());
            if (currentScreen(context.client()) instanceof CaravanMasterScreen screen) screen.updateReputation(payload.view());
        }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.ReputationPayloads.InteractionPayload.ID, (payload, context) -> context.client().execute(() -> {
            var client = context.client();
            if (UiNavigation.discarded(client)) return;
            if (currentScreen(client) instanceof de.quest.client.screen.ReparationScreen screen && screen.session().equals(payload.session())) screen.updateData(payload);
            else if (UiNavigation.accepted(client) != null)
                setScreen(client, new de.quest.client.screen.ReparationScreen(payload, currentScreen(client)));
        }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.ReputationPayloads.ClosePayload.ID, (payload, context) -> context.client().execute(() -> {
            if (currentScreen(context.client()) instanceof de.quest.client.screen.ReparationScreen screen && screen.session().equals(payload.session())) screen.closeFromServer();
        }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.ReputationPayloads.OpenFeedbackPayload.ID, (payload, context) -> context.client().execute(() -> {
            if (UiNavigation.discarded(context.client())) return;
            if (currentScreen(context.client()) instanceof NoticeJourneyScreen screen) screen.showTrustFeedback(payload.reasonKey());
            else if (context.client().player != null) context.client().gui.chatListener().handleSystemMessage(
                    net.minecraft.network.chat.Component.translatable(payload.reasonKey()), true);
        }));

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            if(ClientPlayNetworking.canSend(Payloads.ClientPreferencesPayload.ID) && !ClientPlayNetworking.canSend(de.quest.network.ExactVersionPayload.ID)) {
                handler.getConnection().disconnect(de.quest.network.ExactVersionPayload.mismatch());
                return;
            }
            VillageQuestClientConfig config = VillageQuestClientConfig.get();
            syncPreferences();
            if (config.minimapEnabledByDefault()
                    && ClientPlayNetworking.canSend(Payloads.TradeRouteActionPayload.ID)) {
                ClientPlayNetworking.send(new Payloads.TradeRouteActionPayload(
                        Payloads.TradeRouteActionPayload.ACTION_MINIMAP_RESTORE, -1));
            }
        }));

        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.QuestTrackerPositionPayload.ID,(payload,context) ->
                context.client().execute(() -> {
                    boolean saved=VillageQuestClientConfig.get().setQuestTrackerSide(payload.right());
                    String key=!saved?"command.village-quest.questtracker.position_failed"
                            :payload.right()?"command.village-quest.questtracker.right":"command.village-quest.questtracker.left";
                    if(context.client().player!=null) context.client().gui.chatListener().handleSystemMessage(
                            net.minecraft.network.chat.Component.translatable(key),false);
                }));

        ClientPlayNetworking.registerGlobalReceiver(Payloads.QuestFeedbackPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> playQuestFeedback(client, payload.tier()));
        });

        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.QuestSetupPayloads.View.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (UiNavigation.discarded(context.client())) return;
                    if (currentScreen(context.client()) instanceof de.quest.client.screen.QuestSetupScreen screen) screen.update(payload);
                    else if (payload.status() == 0 && (canOpen(context.client()) || currentScreen(context.client()) instanceof JournalScreen))
                        setScreen(context.client(), new de.quest.client.screen.QuestSetupScreen(payload));
                }));
        var journalOverflow=new java.util.ArrayList<de.quest.quest.JournalActiveQuest>();
        var trackerOverflow=new java.util.ArrayList<de.quest.quest.JournalActiveQuest>();
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.ActiveQuestOverflowPayload.ID,(payload,context)->
                context.client().execute(()->{
                    var pending=payload.tracker()?trackerOverflow:journalOverflow;
                    if (!payload.tracker() && UiNavigation.discarded(context.client())) return;
                    if (payload.offset()==de.quest.quest.TrackerEntry.MAX_ENTRIES) pending.clear();
                    if (payload.offset()==de.quest.quest.TrackerEntry.MAX_ENTRIES+pending.size()) pending.addAll(payload.quests());
                }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client)->{
            journalOverflow.clear();
            trackerOverflow.clear();
        });
        ClientPlayNetworking.registerGlobalReceiver(Payloads.JournalPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (UiNavigation.discarded(client)) return;
                if (payload.action() == Payloads.JournalPayload.ACTION_CLOSE) {
                    journalOverflow.clear();
                    if (currentScreen(client) instanceof JournalScreen) {
                        setScreen(client, null);
                    }
                    return;
                }

                var activeQuests=new java.util.ArrayList<>(payload.activeQuests());
                if (activeQuests.size()==de.quest.quest.TrackerEntry.MAX_ENTRIES) activeQuests.addAll(journalOverflow);
                journalOverflow.clear();
                JournalScreenData data = new JournalScreenData(
                        payload.total(),
                        payload.discovered(),
                        payload.completed(),
                        payload.active(),
                        payload.currencyBalance(),
                        payload.farmingReputation(),
                        payload.craftingReputation(),
                        payload.animalReputation(),
                        payload.tradeReputation(),
                        payload.monsterReputation(),
                        payload.hasStarreachRing(),
                        payload.hasMerchantSeal(),
                        payload.hasShepherdFlute(),
                        payload.hasApiaristSmoker(),
                        payload.hasSurveyorCompass(),
                        payload.hasCaravanLedger(),
                        payload.dailyActive(),
                        payload.dailyTitle(),
                        payload.dailyProgress(),
                        payload.weeklyActive(),
                        payload.weeklyTitle(),
                        payload.weeklyProgress(),
                        payload.storyActive(),
                        payload.storyTitle(),
                        payload.storyProgress(),
                        payload.pilgrimActive(),
                        payload.pilgrimTitle(),
                        payload.pilgrimProgress(),
                        payload.specialActive(),
                        payload.specialTitle(),
                        payload.specialProgress(),
                        payload.hasVillageLedgerProject(),
                        payload.hasApiaryCharterProject(),
                        payload.hasForgeCharterProject(),
                        payload.hasMarketCharterProject(),
                        payload.hasPastureCharterProject(),
                        payload.hasWatchBellProject(),
                        payload.hasCaravanYardProject(),
                        payload.hasWayshrineNetworkProject(),
                        payload.guildPathNodes(),
                        payload.networkNextAction(),
                        payload.networkSummary(),
                        payload.networkVillages(),
                        payload.networkGuildLines(), activeQuests, payload.realms(), payload.distinction()
                );

                if (payload.action() == Payloads.JournalPayload.ACTION_OPEN
                        || payload.action() == Payloads.JournalPayload.ACTION_OPEN_QUESTS) {
                    var current = currentScreen(client);
                    if (current instanceof JournalScreen journal && UiNavigation.accepted(client) == null)
                        journal.updateData(data);
                    else if (canOpen(client) || current instanceof de.quest.client.screen.QuestSetupScreen)
                        setScreen(client, new JournalScreen(data, payload.action() == Payloads.JournalPayload.ACTION_OPEN_QUESTS));
                    return;
                }

                var screen = findView(client, JournalScreen.class);
                if (screen != null) {
                    screen.updateData(data);
                }
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.JournalArchivePayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    var journal = findView(context.client(), JournalScreen.class);
                    if (!UiNavigation.discarded(context.client()) && journal != null) journal.updateArchive(payload);
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.JournalChroniclePayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    if (UiNavigation.accepted(context.client()) != null && currentScreen(context.client()) instanceof JournalScreen journal)
                        journal.updateChronicle(payload);
                }));
        ClientPlayNetworking.registerGlobalReceiver(de.quest.network.JourneyPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    var journal = findView(context.client(), JournalScreen.class);
                    if (!UiNavigation.discarded(context.client()) && journal != null) journal.updateJourney(payload);
                }));

        ClientPlayNetworking.registerGlobalReceiver(Payloads.AdminJournalPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                var lines=payload.lines();
                setScreen(client, new AdminJournalScreen(lines));
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Payloads.QuestTrackerPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                var entries=new java.util.ArrayList<>(payload.entries());
                if (entries.size()==de.quest.quest.TrackerEntry.MAX_ENTRIES)
                    for (var quest:trackerOverflow) entries.add(quest.entry());
                trackerOverflow.clear();
                QuestTrackerHud.update(new QuestTrackerHud.TrackerState(payload.enabled(),entries));
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Payloads.PilgrimTradePayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (payload.action() == Payloads.PilgrimTradePayload.ACTION_CLOSE) {
                    if (currentScreen(client) instanceof PilgrimTradeScreen) {
                        setScreen(client, null);
                    }
                    return;
                }

                List<PilgrimTradeScreen.TradeView> offers = new ArrayList<>(payload.offers().size());
                for (Payloads.PilgrimTradeOfferData offer : payload.offers()) {
                    offers.add(new PilgrimTradeScreen.TradeView(
                            offer.offerId(),
                            offer.title(),
                            offer.description(),
                            offer.price(),
                            offer.previewStack()
                    ));
                }

                List<PilgrimTradeScreen.PilgrimContractView> contracts = new ArrayList<>(payload.contracts().size());
                for (Payloads.PilgrimContractData contract : payload.contracts()) {
                    contracts.add(new PilgrimTradeScreen.PilgrimContractView(
                            contract.contractId(),
                            contract.title(),
                            contract.status(),
                            contract.descriptionLines(),
                            contract.objectiveLines(),
                            contract.rewardLines(),
                            contract.actionLabel(),
                            contract.actionEnabled(),
                            contract.previewStack()
                    ));
                }

                PilgrimTradeScreen.PilgrimTradeData data = new PilgrimTradeScreen.PilgrimTradeData(
                        payload.entityId(),
                        payload.merchantName(),
                        payload.balance(),
                        payload.despawnTicks(),
                        offers,
                        contracts
                );

                if (payload.action() == Payloads.PilgrimTradePayload.ACTION_OPEN) {
                    setScreen(client, new PilgrimTradeScreen(data));
                    return;
                }

                if (currentScreen(client) instanceof PilgrimTradeScreen screen) {
                    screen.updateData(data);
                    return;
                }

                setScreen(client, new PilgrimTradeScreen(data));
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Payloads.EconomyPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (UiNavigation.discarded(client)) return;
                if (payload.action() == Payloads.EconomyPayload.ACTION_OPEN) {
                    if (currentScreen(client) instanceof ProsperityScreen screen) screen.updateData(payload);
                    else if (canOpen(client)) setScreen(client, new ProsperityScreen(payload));
                    return;
                }
                if (currentScreen(client) instanceof ProsperityScreen screen) {
                    screen.updateData(payload);
                    return;
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Payloads.QuestMasterPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (payload.action() == Payloads.QuestMasterPayload.ACTION_CLOSE) {
                    if (currentScreen(client) instanceof QuestMasterScreen) {
                        setScreen(client, null);
                    }
                    return;
                }

                if (payload.action() == Payloads.QuestMasterPayload.ACTION_UPDATE
                        && currentScreen(client) instanceof de.quest.client.screen.ReparationScreen) return;

                List<QuestMasterScreen.CategoryView> categories = new ArrayList<>(payload.categories().size());
                for (Payloads.QuestMasterCategoryData category : payload.categories()) {
                    categories.add(new QuestMasterScreen.CategoryView(
                            category.categoryId(),
                            category.label(),
                            category.entryCount()
                    ));
                }

                List<QuestMasterScreen.EntryView> entries = new ArrayList<>(payload.entries().size());
                for (Payloads.QuestMasterEntryData entry : payload.entries()) {
                    entries.add(new QuestMasterScreen.EntryView(
                            entry.entryId(),
                            entry.categoryId(),
                            entry.title(),
                            entry.subtitle(),
                            entry.status(),
                            entry.partyShareable(),
                            entry.partyStatus(),
                            entry.descriptionLines(),
                            entry.objectiveLines(),
                            entry.rewardLines(),
                            entry.primaryAction(),
                            entry.primaryLabel(),
                            entry.primaryEnabled(),
                            entry.secondaryAction(),
                            entry.secondaryLabel(),
                            entry.secondaryEnabled(),
                            entry.locked()
                    ));
                }

                List<QuestMasterScreen.PartyMemberView> members = new ArrayList<>(payload.party().members().size());
                for (Payloads.QuestMasterPartyMemberData member : payload.party().members()) {
                    members.add(new QuestMasterScreen.PartyMemberView(
                            member.playerId(),
                            member.name(),
                            member.leader(),
                            member.self()
                    ));
                }

                List<QuestMasterScreen.PartyCandidateView> candidates = new ArrayList<>(payload.party().candidates().size());
                for (Payloads.QuestMasterPartyCandidateData candidate : payload.party().candidates()) {
                    candidates.add(new QuestMasterScreen.PartyCandidateView(
                            candidate.playerId(),
                            candidate.name(),
                            candidate.status(),
                            candidate.inviteable()
                    ));
                }

                QuestMasterScreen.QuestMasterData data = new QuestMasterScreen.QuestMasterData(
                        payload.entityId(),
                        payload.questMasterName(),
                        categories,
                        entries,
                        new QuestMasterScreen.PartyView(
                                payload.party().hasParty(),
                                payload.party().leader(),
                                payload.party().summary(),
                                members,
                                candidates
                        ),
                        payload.storyCooldownUntil()
                );

                if (payload.action() == Payloads.QuestMasterPayload.ACTION_OPEN) {
                    if (canOpen(client)) setScreen(client, new QuestMasterScreen(data));
                    return;
                }

                if (currentScreen(client) instanceof QuestMasterScreen screen) {
                    screen.updateData(data);
                    return;
                }
                if (currentScreen(client) instanceof de.quest.client.screen.StoryRewardOverviewScreen reward
                        && reward.parent() instanceof QuestMasterScreen screen) {
                    screen.updateData(data);
                    return;
                }

            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Payloads.TradeRouteMapPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (payload.action() == Payloads.TradeRouteMapPayload.ACTION_CLOSE) {
                    if (currentScreen(client) instanceof TradeRouteMapScreen) {
                        setScreen(client, null);
                    }
                    return;
                }
                if (payload.action() == Payloads.TradeRouteMapPayload.ACTION_MINIMAP_DISABLE) {
                    TradeRouteMinimapHud.disable();
                    return;
                }
                if (payload.action() == Payloads.TradeRouteMapPayload.ACTION_MINIMAP_ENABLE) {
                    TradeRouteMinimapHud.enable(payload);
                    return;
                }
                if (payload.action() == Payloads.TradeRouteMapPayload.ACTION_MINIMAP_UPDATE) {
                    TradeRouteMinimapHud.update(payload);
                    return;
                }
                boolean contracts = payload.action() == Payloads.TradeRouteMapPayload.ACTION_OPEN_CONTRACTS;
                if (contracts || payload.action() == Payloads.TradeRouteMapPayload.ACTION_OPEN) {
                    if (UiNavigation.discarded(client)) return;
                    if (currentScreen(client) instanceof TradeRouteMapScreen screen) {
                        screen.updateData(payload);
                        if (contracts) screen.showContracts();
                        else if (payload.focusRoute() >= 0) screen.focusRoute(payload.focusRoute());
                    } else if (canOpen(client)) {
                        var screen = new TradeRouteMapScreen(payload);
                        var request = UiNavigation.accepted(client);
                        String destination = request == null ? "" : request.context();
                        if (request != null && request.target() == de.quest.network.UiNavigationPayload.Target.CARAVAN_MAP) {
                            switch (destination) {
                                case "contracts" -> screen.showContracts();
                                case "caravans" -> screen.showCaravans();
                                case "bonds" -> screen.showBonds();
                                case "routes" -> { }
                                default -> screen.showMap();
                            }
                        } else if (contracts) screen.showContracts();
                        else if (payload.focusRoute() >= 0) screen.focusRoute(payload.focusRoute());
                        else if (!payload.manageable()) screen.showMap();
                        setScreen(client, screen);
                    }
                    return;
                }
                var screen = findView(client, TradeRouteMapScreen.class);
                if (!UiNavigation.discarded(client) && screen != null) screen.updateData(payload);
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.WayshrinePayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (currentScreen(client) instanceof WayshrineScreen screen) {
                    screen.updateData(payload);
                } else {
                    setScreen(client, new WayshrineScreen(payload));
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.NoticeBoardPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                var requests = findView(client, GuildNoticeBoardScreen.class);
                var story = findView(client, NoticeJourneyScreen.class);
                if (requests != null && requests.matches(payload.worldX(), payload.worldY(), payload.worldZ()))
                    requests.updateData(payload);
                if (story != null && story.matches(payload.worldX(), payload.worldY(), payload.worldZ()))
                    story.updateRequests(payload);
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.NoticeJourneyPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (UiNavigation.discarded(client)) return;
                var story = findView(client, NoticeJourneyScreen.class);
                if (story != null && story.matches(payload.worldX(), payload.worldY(), payload.worldZ())) {
                    story.updateData(payload);
                    if (currentScreen(client) instanceof GuildNoticeBoardScreen && payload.requests() == null)
                        setScreen(client, story);
                } else if (canOpen(client) && (payload.opening() || UiNavigation.accepted(client) != null)) {
                    setScreen(client, new NoticeJourneyScreen(payload));
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.RegionalDispatchPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (UiNavigation.discarded(client)) return;
                if (currentScreen(client) instanceof RegionalDispatchScreen screen && screen.matches(payload)) {
                    screen.updateData(payload);
                } else if (UiNavigation.accepted(client) != null) {
                    if (currentScreen(client) instanceof de.quest.client.screen.ReparationScreen trust) trust.suspendForDispatch();
                    setScreen(client, new RegionalDispatchScreen(payload));
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(VillageNetworkPayloads.CaravanMasterPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (currentScreen(client) instanceof CaravanMasterScreen screen) {
                    screen.updateData(payload);
                } else if (payload.opening() && canOpen(client)) {
                    setScreen(client, new CaravanMasterScreen(payload));
                }
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(Payloads.GuildPathPayload.ID, (payload, context) -> {
            var client = context.client();
            client.execute(() -> {
                if (currentScreen(client) instanceof GuildPathScreen screen) {
                    screen.updateData(payload);
                } else {
                    setScreen(client, new GuildPathScreen(payload));
                }
            });
        });
    }

    private static void playQuestFeedback(net.minecraft.client.Minecraft client, int tier) {
        VillageQuestClientConfig config = VillageQuestClientConfig.get();
        if (client == null || !config.questProgressSounds() || config.questProgressSoundVolume() <= 0.0f) {
            return;
        }
        float volume = config.questProgressSoundVolume();
        switch (tier) {
            case Payloads.QuestFeedbackPayload.PROGRESS -> client.getSoundManager().play(
                    SimpleSoundInstance.forUI(Holder.direct(SoundEvents.EXPERIENCE_ORB_PICKUP), 1.45f, 0.12f * volume));
            case Payloads.QuestFeedbackPayload.OBJECTIVE -> client.getSoundManager().play(
                    SimpleSoundInstance.forUI(Holder.direct(SoundEvents.AMETHYST_BLOCK_CHIME), 1.35f, 0.24f * volume));
            case Payloads.QuestFeedbackPayload.ACCEPTED -> client.getSoundManager().play(
                    SimpleSoundInstance.forUI(Holder.direct(SoundEvents.EXPERIENCE_ORB_PICKUP), 1.0f, 0.24f * volume));
            case Payloads.QuestFeedbackPayload.STAGE -> {
                client.getSoundManager().play(
                        SimpleSoundInstance.forUI(Holder.direct(SoundEvents.AMETHYST_BLOCK_CHIME), 1.15f, 0.30f * volume));
                client.getSoundManager().play(
                        SimpleSoundInstance.forUI(Holder.direct(SoundEvents.EXPERIENCE_ORB_PICKUP), 1.80f, 0.16f * volume));
            }
            case Payloads.QuestFeedbackPayload.AVAILABILITY -> client.getSoundManager().play(
                    SimpleSoundInstance.forUI(Holder.direct(SoundEvents.VILLAGER_YES), 1.08f, 0.28f * volume));
            default -> {
            }
        }
    }
}
