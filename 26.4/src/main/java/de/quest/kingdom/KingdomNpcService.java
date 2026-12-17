package de.quest.kingdom;

import de.quest.entity.KingdomNpcEntity;
import de.quest.network.InnQuestChoicesPayload;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Native callbacks always validate the canonical generation before exposing a person. */
public final class KingdomNpcService {
    static final String TRADE_DIALOG_ACTION = "/vq _npc_trade";
    private KingdomNpcService() {}
    public static void register() {
        KingdomNpcController.register();
        CrownCompactsDefence.register();
        ServerEntityEvents.ENTITY_LOAD.register(KingdomNpcService::loaded);
        ServerEntityEvents.ENTITY_UNLOAD.register(KingdomNpcService::unloaded);
    }
    private static void loaded(Entity entity,ServerLevel world) {
        if (!(entity instanceof KingdomNpcEntity npc) || npc.isPreview()) return;
        if (npc.isConstructionWorker()) return;
        var registry=LivingKingdomsState.get(world.getServer()).people();
        npc.setNoAi(true);
        if(!reactivate(world,npc)) {
            // Known superseded generations from virtual travel are retired, not allowed to linger at home.
            npc.identity().ticket(npc.getUUID()).ifPresent(ticket -> registry.person(ticket.person()).filter(p ->
                    p.generation()!=ticket.generation() || !java.util.Objects.equals(p.body(),ticket.body())).ifPresent(p -> npc.discard()));
        }
    }
    static boolean reactivate(ServerLevel world,KingdomNpcEntity npc) {
        var state=LivingKingdomsState.get(world.getServer()); var registry=state.people();
        var ticket=npc.identity().ticket(npc.getUUID());
        if(ticket.isPresent() && state.tavernGuests().readOnly() && registry.person(ticket.get().person()).filter(p -> p.guest()>=0).isPresent()) return false;
        if(ticket.isEmpty() || registry.person(ticket.get().person()).flatMap(person -> state.village(person.village()))
                .filter(town -> town.legacyKey().dimension().equals(world.dimension().identifier().toString())).isEmpty()
                || !registry.markLoaded(ticket.get().person(),ticket.get().generation(),ticket.get().body())) return false;
        var person=registry.person(ticket.get().person()).orElseThrow();
        if(person.guest()>=0 && state.tavernGuests().active(person.village())!=person.guest()) {
            registry.dismiss(person.id(),person.generation(),person.body()); npc.discard(); return false;
        }
        npc.setNoAi(false); npc.refreshAppearance(registry.person(ticket.get().person()).orElseThrow()); return true;
    }
    private static void unloaded(Entity entity,ServerLevel world) {
        if (!(entity instanceof KingdomNpcEntity npc) || npc.isPreview()) return;
        if (npc.isConstructionWorker()) return;
        npc.identity().ticket(npc.getUUID()).ifPresent(ticket -> LivingKingdomsState.get(world.getServer()).people()
                .unloaded(ticket.person(),ticket.generation(),ticket.body(),npc.blockPosition()));
    }
    public static void died(ServerLevel world,KingdomNpcEntity npc) {
        available(world,npc).filter(p -> p.guest()>=0).ifPresent(p -> LivingKingdomsState.get(world.getServer()).tavernGuests().end(p.village(),world.getOverworldClockTime()));
        npc.identity().ticket(npc.getUUID()).ifPresent(ticket -> LivingKingdomsState.get(world.getServer()).people()
                .died(ticket.person(),ticket.generation(),ticket.body()));
    }
    public static Optional<KingdomPersonRegistry.View> available(ServerLevel world,KingdomNpcEntity npc) {
        var state=LivingKingdomsState.get(world.getServer()); var registry=state.people();
        return npc.identity().ticket(npc.getUUID()).filter(ticket -> registry.available(ticket.person(),ticket.generation(),ticket.body()))
                .flatMap(ticket -> registry.person(ticket.person())).filter(person -> person.guest()<0 || state.tavernGuests().active(person.village())==person.guest()).filter(person -> state.village(person.village())
                        .filter(v -> v.legacyKey().dimension().equals(world.dimension().identifier().toString())).isPresent());
    }
    public static UUID reputationIdentity(UUID person,long generation) {
        return UUID.nameUUIDFromBytes(("kingdom-person/"+person+"/"+generation).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    public static boolean tradeAllowed(ServerLevel world,ServerPlayer actor,UUID person,UUID village) {
        if(!de.quest.reputation.SocialReputationService.enabled()) return true;
        var town=LivingKingdomsState.get(world.getServer()).village(village);
        if(town.isEmpty()) return false;
        var quests=de.quest.data.QuestState.get(world.getServer()); var social=quests.getPlayerData(actor.getUUID()).socialReputation();
        var identity=LivingKingdomsState.get(world.getServer()).people().person(person).map(p -> reputationIdentity(p.id(),p.generation())).orElse(person);
        return !social.traderWarningActive(identity,quests.socialServerTick()) && de.quest.reputation.SocialReputationRules.decision(
                de.quest.reputation.SocialReputationRules.ServiceKind.CARAVAN_TRADE,social,town.get().legacyKey()).allowed();
    }
    public static boolean refuses(ServerLevel world,ServerPlayer actor,KingdomNpcEntity npc) {
        var person=available(world,npc); if(person.isEmpty() || !de.quest.reputation.SocialReputationService.enabled()) return false;
        var quests=de.quest.data.QuestState.get(world.getServer()); var p=person.get();
        if(quests.getPlayerData(actor.getUUID()).socialReputation().traderWarningActive(reputationIdentity(p.id(),p.generation()),quests.socialServerTick())) {
            NpcSpeechService.privateRefusal(actor,npc,p.id()); return true;
        }
        return false;
    }
    public static void interact(ServerLevel world,ServerPlayer actor,KingdomNpcEntity npc) {
        if (!npc.isAlive() || npc.isSleeping() || actor.isSpectator() || actor.distanceToSqr(npc)>64) return;
        var person=available(world,npc); if (person.isEmpty()) return;
        if (!NpcSpeechService.allowInteraction(world,actor,npc)) return;
        var view=person.get();
        if(view.guest()>=0) { KingdomTavernGuestService.interact(world,actor,npc,view); return; }
        var state=LivingKingdomsState.get(world.getServer());
        npc.getLookControl().setLookAt(actor.getX(),actor.getEyeY(),actor.getZ());
        if(refuses(world,actor,npc)) return;
        var quests=de.quest.data.QuestState.get(world.getServer()); var data=quests.getPlayerData(actor.getUUID());
        boolean atTarinStall=view.role()==KingdomPersonRegistry.Role.TARIN
                && state.people().serviceRole(view,world.getGameTime())==BuildingScanner.Role.MARKET;
        boolean questContact=!de.quest.ferry.PhaseBAdventure.topics(actor,data,view.role(),view.village()).isEmpty()
                || view.role()==KingdomPersonRegistry.Role.INNKEEPER && de.quest.ferry.FerryWizard.wantsVaultMap(world,data);
        boolean marketContact=view.role()==KingdomPersonRegistry.Role.MARKET_TRADER || atTarinStall;
        UUID host=view.visit()==null?view.village():view.visit();
        boolean canTrade=marketContact && tradeAllowed(world,actor,view.id(),host);
        if ((questContact || view.role().profile != null && (!marketContact || atTarinStall))
                && offerQuestTopics(world,actor,npc,view,canTrade)) return;
        if (atTarinStall && LivingWorldStories.actionableAtStall(world,actor,npc,view)) {
            LivingWorldStories.talk(world,actor,npc,view);
            if (canTrade && ServerPlayNetworking.canSend(actor,InnQuestChoicesPayload.ID)
                    && !QuestActionDialogs.addToRecent(actor,npc,tradeChoice()))
                QuestActionDialogs.send(actor,new InnQuestChoicesPayload(npc.getDisplayName(),Component.empty(),
                        NpcPortrait.texture(npc),java.util.List.of(tradeChoice())),npc);
            return;
        }
        if(marketContact) {
            if(!canTrade) {
                var line=Component.translatable("message.village-quest.market.case_unresolved",view.name());
                NpcSpeechService.privateLine(actor,npc,line,line); return;
            }
            if (actor.connection != null && ServerPlayNetworking.canSend(actor,InnQuestChoicesPayload.ID))
                showMarketDialogue(world,actor,npc,view);
            else tradeFromDialogue(world,actor,npc);
            return;
        }
        if(view.role().profile != null) {
            LivingWorldStories.talk(world, actor, npc, view);
            var stories = LocalStoryConversations.invitation(world,actor,npc,view);
            if (stories != null) {
                var choices = InnQuestChoices.menu(stories, true);
                if (choices != null && ServerPlayNetworking.canSend(actor, InnQuestChoicesPayload.ID))
                    QuestActionDialogs.send(actor, choices, npc);
                else actor.sendSystemMessage(stories);
            }
            return;
        }
        var home=state.village(view.village()).orElseThrow();
        var life=de.quest.village.VillageLifeState.get(world.getServer()).status(home.legacyKey());
        var line=Component.translatable(KingdomStaffDialogue.key(view,life,KingdomStaffDialogue.seen(data,view.id())),view.name(),home.name());
        var artifactLine=ArtifactJourneyService.dialogue(world,actor,view);
        KingdomStaffInformation.FreightNews freightNews = null;
        VillageReturnMemory.Update returnVisit = null;
        Component staffNote = null;
        if(artifactLine!=null) line=artifactLine.copy();
        else if(view.visit()==null && !npc.isSleeping() && actor.hasLineOfSight(npc)) {
            var information=switch(view.role()) {
                case INNKEEPER -> KingdomStaffInformation.inn(state,view.village(),world.getServer().overworld().getGameTime(),p -> {
                    var body=world.getEntity(p.body());
                    if(!(body instanceof KingdomNpcEntity trader) || !trader.isAlive() || trader.isSleeping()
                            || !world.hasChunkAt(trader.blockPosition()) || !world.isPositionEntityTicking(trader.blockPosition())
                            || available(world,trader).filter(current -> current.id().equals(p.id())).isEmpty()) return false;
                    return state.marketDays().place(view.village(),p.id(),world.getServer().overworld().getGameTime())
                            .filter(place -> trader.blockPosition().distSqr(place.position())<=64).isPresent();
                });
                case STOREKEEPER -> java.util.Optional.<Component>empty();
                default -> Optional.<Component>empty();
            };
            staffNote = information.orElse(null);
            if (view.role() == KingdomPersonRegistry.Role.STOREKEEPER) {
                var routes = de.quest.caravan.KingdomRouteConnections.read(state, de.quest.village.VillageLifeState.get(world.getServer()), actor.getUUID(), data);
                freightNews = KingdomStaffInformation.freightNews(state, data, actor.getUUID(), view.village(), routes);
                var details = freightNews == null ? KingdomStaffInformation.store(state, actor.getUUID(), view.village(), routes).orElse(null) : freightNews.line();
                var opportunity = RegionalTradeOpportunities.atStorehouse(world, actor, state, quests, routes, view.village());
                staffNote = freightNews != null || opportunity == null ? details : opportunity;
            }
            var past=MarketDayEncounters.past(world,actor,view);
            if(staffNote == null) staffNote = past;
        }
        var reaction = artifactLine == null && view.visit() == null && !npc.isSleeping() && actor.hasLineOfSight(npc)
                ? KingdomProjectReactions.select(state, quests.kingdomProjects(), data, actor.getUUID(),
                    view.village(), view.role(), () -> de.quest.village.LivingVillageNetworkState.get(world.getServer()),
                    world.getServer().overworld().getGameTime()) : null;
        var market = VillageMarketStoryService.dialogue(world, actor, npc, view, data);
        boolean sneaking = actor.isShiftKeyDown();
        boolean leader = view.role() == KingdomPersonRegistry.Role.LEADER;
        boolean askMarket = sneaking && market != null && !leader;
        boolean canTalk = actor.hasLineOfSight(npc);
        if (!sneaking && canTalk && leader && artifactLine==null
                && NativeCompactMeetings.resumeDialogue(world,actor,state,npc,view)) return;
        var crisis = !askMarket && canTalk && (leader || sneaking)
                ? KingdomCrisisService.dialogue(actor,npc,view) : null;
        if (crisis != null && artifactLine != null && !sneaking
                && !KingdomCrisisService.unheardLeader(actor, crisis)) crisis = null;
        var drawing = !askMarket && crisis == null && artifactLine == null && canTalk
                ? InnDrawingService.dialogue(world,actor,view,data) : null;
        if (!askMarket && crisis == null && drawing == null && artifactLine == null && canTalk && !leader && !sneaking)
            crisis = KingdomCrisisService.dialogue(actor,npc,view);
        var marketStory = askMarket || crisis == null && drawing == null && (artifactLine == null || sneaking) ? market : null;
        if (marketStory != null) line = marketStory.line().copy();
        else if (drawing != null) line = drawing.line().copy();
        else if (crisis != null) line = crisis.line().copy();
        boolean normalVisit = marketStory == null && drawing == null && crisis == null && artifactLine == null;
        if (normalVisit && view.visit() == null && canTalk && !npc.isSleeping() && actor.distanceToSqr(npc) <= 36
                && world.hasChunkAt(npc.blockPosition()))
            returnVisit = VillageReturnMemory.atStaff(world, state, quests, data, actor.getUUID(), view);
        Component returnLine = returnVisit == null ? null : returnVisit.line();
        Component note = normalVisit ? staffNote(returnLine, reaction == null ? null : reaction.line(), staffNote) : null;
        if (normalVisit && note == null && sneaking && canTalk && view.visit() == null
                && (view.role() == KingdomPersonRegistry.Role.LEADER || view.role() == KingdomPersonRegistry.Role.INNKEEPER)) {
            var tarin = state.people().staff(home.id(), KingdomPersonRegistry.Role.TARIN).orElse(null);
            if (tarin != null) note = LivingWorldStories.tarinLocation(state, world, actor, tarin);
        }
        if (note != null) line = line.copy().append(" ").append(note);
        var chat = market != null && market.action() != null
                ? line.copy().append(" ").append(market.action()) : line;
        var localStory = LocalStoryConversations.invitation(world, actor, npc, view);
        if (localStory != null) chat = chat.copy().append(" ").append(localStory);
        var choices = InnQuestChoices.menu(chat, true);
        boolean crisisMenu=crisis!=null && marketStory==null && drawing==null && actor.connection!=null
                && ServerPlayNetworking.canSend(actor,InnQuestChoicesPayload.ID);
        if (choices != null && !ServerPlayNetworking.canSend(actor, InnQuestChoicesPayload.ID)) choices = null;
        if (choices != null) {
            line = InnQuestChoices.withoutChoices(line);
            chat = InnQuestChoices.withoutChoices(chat);
        }
        boolean spoken=NpcSpeechService.privateLine(actor,npc,line,crisisMenu?Component.empty():chat);
        if (crisisMenu) {
            KingdomCrisisService.delivered(actor,crisis);
            var next=KingdomCrisisService.guidance(actor).goal();
            var conversation=next.equals(Component.empty())?line:line.copy().append("\n\n").append(next);
            var destination=KingdomCrisisService.destination(actor,next);
            QuestActionDialogs.send(actor,new InnQuestChoicesPayload(npc.getDisplayName(),conversation,
                    NpcPortrait.texture(npc),choices==null?List.of():choices.choices(),true,false,destination),npc);
        } else if (choices != null) QuestActionDialogs.send(actor,
                new InnQuestChoicesPayload(choices.heading(), line, choices.portrait(), choices.choices()), npc);
        if (spoken && normalVisit && returnVisit != null) {
            returnVisit.remember(data);
            quests.setDirty();
        }
        if (drawing!=null && (spoken || choices!=null && choices.choices().stream()
                .anyMatch(choice -> choice.command().startsWith("/vq drawing ")))) {
            InnDrawingService.delivered(state,data,drawing);
            quests.setDirty();
        }
        if(spoken && crisis!=null && !crisisMenu) KingdomCrisisService.delivered(actor,crisis);
        if (spoken && marketStory != null) {
            VillageMarketStoryService.remember(data, view.village(), marketStory.marker());
            quests.setDirty();
            if (marketStory.action()==null && view.village().toString().equals(VillageMarketStoryService.rewardProof(state,data)))
                de.quest.reward.StoryRewardService.awardAtTurnIn(actor,de.quest.reward.StoryReward.MERCHANT_SIGN);
        }
        if (spoken && reaction != null && note == reaction.line()) {
            reaction.remember(data);
            quests.setDirty();
        }
        if (spoken && freightNews != null && note == freightNews.line()) {
            freightNews.remember(data);
            quests.setDirty();
        }
        if(spoken && normalVisit && note==null && localStory==null && !npc.isSleeping() && actor.hasLineOfSight(npc)
                && (view.role()==KingdomPersonRegistry.Role.INNKEEPER || view.role()==KingdomPersonRegistry.Role.STOREKEEPER))
            actor.sendSystemMessage(Component.translatable("message.village-quest.kingdom.staff_info.details")
                    .withStyle(s -> s.withColor(0x78B8CC).withClickEvent(new net.minecraft.network.chat.ClickEvent.RunCommand("/vq routes"))),false);
        if(spoken && artifactLine==null && actor.hasLineOfSight(npc) && KingdomStaffDialogue.remember(data,view.id())) quests.setDirty();
        var anchor=state.anchors().official(view.village(),view.role().anchor);
        if (!spoken || view.presence()==KingdomPersonRegistry.Presence.VISITING || anchor.isEmpty()
                || !state.anchors().mayContinue(anchor.get().id(),world.getServer().overworld().getGameTime())
                || !actor.hasLineOfSight(npc)) return;
        de.quest.quest.special.FriendsQuestService.residentContact(world,actor,view.village(),npc.blockPosition());
        KingdomAutonomyService.talk(actor,npc,view);
        if (view.role() == KingdomPersonRegistry.Role.LEADER) {
            KingdomAttackService.talk(actor, npc, view.village());
            KingdomProjectKnowledge.talk(world, actor, view);
        }
        KingdomStoryProgress.Deed deed=switch(view.role()) {
            case LEADER -> KingdomStoryProgress.Deed.MEET_LEADER;
            case INNKEEPER -> KingdomStoryProgress.Deed.MEET_INNKEEPER;
            case STOREKEEPER -> KingdomStoryProgress.Deed.MEET_STOREKEEPER;
            case MARKET_TRADER, NELA, TARIN, BERA -> null;
        };
        if (deed!=null) {
            state.recognition().contribute(view.village(), deed, actor.getUUID(), view.id());
            KingdomStoryService.recordConfirmed(world,actor,view.village(),deed,"dialogue:"+view.id());
        }
    }

    private static boolean offerQuestTopics(ServerLevel world,ServerPlayer actor,KingdomNpcEntity npc,
                                             KingdomPersonRegistry.View view,boolean canTrade) {
        var local=LocalStoryConversations.invitation(world,actor,npc,view);
        var personal=LivingWorldStories.dialogueChoices(world,actor,npc,view);
        var conversation=Component.empty();
        if (local!=null) conversation.append(local);
        conversation.append(personal);
        var choices = InnQuestChoices.menu(conversation,true);
        if (choices==null || !ServerPlayNetworking.canSend(actor,InnQuestChoicesPayload.ID)) return false;
        QuestActionDialogs.send(actor,canTrade?withTrade(choices):choices,npc);
        return true;
    }

    static void showMarketDialogue(ServerLevel world,ServerPlayer actor,KingdomNpcEntity npc,KingdomPersonRegistry.View person) {
        var question = MarketDayEncounters.question(LivingKingdomsState.get(world.getServer()),person);
        var choices = new java.util.ArrayList<>(InnQuestChoices.collect(question));
        choices.add(tradeChoice());
        var greeting = Component.translatable("screen.village-quest.quest_dialog.market_choice");
        QuestActionDialogs.send(actor,new InnQuestChoicesPayload(npc.getDisplayName(),greeting,NpcPortrait.texture(npc),choices),npc);
    }

    private static InnQuestChoicesPayload withTrade(InnQuestChoicesPayload menu) {
        var choices=new java.util.ArrayList<>(menu.choices());
        if (choices.size()==InnQuestChoicesPayload.MAX_CHOICES) choices.removeLast();
        choices.add(tradeChoice());
        return new InnQuestChoicesPayload(menu.heading(),menu.dialogue(),menu.portrait(),choices);
    }

    private static InnQuestChoicesPayload.Choice tradeChoice() {
        return new InnQuestChoicesPayload.Choice(Component.translatable("screen.village-quest.quest_dialog.trade"),
                TRADE_DIALOG_ACTION,false,InnQuestChoicesPayload.Kind.TRADE);
    }

    static boolean tradeFromDialogue(ServerLevel world,ServerPlayer actor,KingdomNpcEntity npc) {
        var person=available(world,npc).orElse(null);
        if (person==null || refuses(world,actor,npc)) return false;
        if (!KingdomMarketUiService.open(world,actor,npc)) {
            actor.sendSystemMessage(Component.translatable("screen.village-quest.market.feedback.closed"), true);
            return false;
        }
        marketGreeting(world,actor,npc,person);
        return true;
    }
    static Component staffNote(Component returnLine, Component projectLine, Component information) {
        if (returnLine != null) return returnLine;
        return projectLine != null ? projectLine : information;
    }

    private static void marketGreeting(ServerLevel world,ServerPlayer actor,KingdomNpcEntity npc,KingdomPersonRegistry.View person) {
        var state=LivingKingdomsState.get(world.getServer()); var quests=de.quest.data.QuestState.get(world.getServer()); var data=quests.getPlayerData(actor.getUUID());
        var home=state.village(person.village()).orElseThrow(); UUID host=person.visit()==null?person.village():person.visit();
        var remembered=new java.util.ArrayList<>(java.util.Arrays.asList(data.getTradeRouteString("kingdoms.market.familiar").split(",")));
        boolean again=remembered.contains(person.id().toString()); remembered.removeIf(id -> id.isBlank() || id.equals(person.id().toString()));
        var profile=state.marketHomes().profile(home.id());
        String variant=state.marketTravel().evening(host,person.id())?"evening":state.relations().distrusts(actor.getUUID(),home.id())?"careful"
                :de.quest.reputation.SocialReputationService.enabled() && data.socialReputation().localTrust(home.legacyKey())>=40?"trusted"
                :(again?"again.":"hello.")+person.personality();
        var line=Component.translatable("message.village-quest.market_travel."+variant,person.name(),home.name());
        var reaction = person.visit() == null && !npc.isSleeping() && actor.hasLineOfSight(npc)
                ? KingdomProjectReactions.select(state, quests.kingdomProjects(), data, actor.getUUID(),
                    person.village(), person.role(), () -> de.quest.village.LivingVillageNetworkState.get(world.getServer()),
                    world.getServer().overworld().getGameTime()) : null;
        if (reaction != null) line.append(" ").append(reaction.line());
        if (NpcSpeechService.privateLine(actor,npc,line,line)) {
            remembered.addFirst(person.id().toString()); data.setTradeRouteString("kingdoms.market.familiar",String.join(",",remembered.stream().limit(8).toList()));
            if(profile.isPresent()) de.quest.shrine.VillageContactService.establish(data,home,profile.get().type());
            if(reaction!=null) reaction.remember(data);
            quests.setDirty();
        }
    }
}
