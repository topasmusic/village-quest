package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.*;
import org.junit.jupiter.api.*;

/** Message/action adapters with saved registries and mock API endpoints; no running game or ticks. */
final class WorldRemembersAdapterTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion(); net.minecraft.server.Bootstrap.bootStrap();
        for(var item:net.minecraft.core.registries.BuiltInRegistries.ITEM) item.builtInRegistryHolder().bindComponents(
                net.minecraft.core.component.DataComponentMap.builder().set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE,64)
                        .set(net.minecraft.core.component.DataComponents.ITEM_NAME,Component.literal(item.toString())).build());
    }
    static final class Fixture implements AutoCloseable {
        final ServerLevel world=mock(ServerLevel.class);
        final MinecraftServer server=mock(MinecraftServer.class);
        final ServerPlayer actor=mock(ServerPlayer.class);
        final KingdomNpcEntity npc=mock(KingdomNpcEntity.class);
        final LivingKingdomsState state;
        final QuestState quests=QuestState.TYPE.constructor().get();
        final org.mockito.MockedStatic<LivingKingdomsState> states=mockStatic(LivingKingdomsState.class);
        final org.mockito.MockedStatic<QuestState> quest=mockStatic(QuestState.class);
        final org.mockito.MockedStatic<KingdomNpcService> service=mockStatic(KingdomNpcService.class);
        final org.mockito.MockedStatic<NpcSpeechService> speech=mockStatic(NpcSpeechService.class);
        Fixture() { this(KingdomMarketPlacesTest.state(0)); }
        Fixture(LivingKingdomsState state) {
            this.state = state;
            when(world.getServer()).thenReturn(server); when(server.overworld()).thenReturn(world);
            when(server.isSameThread()).thenReturn(true); when(actor.level()).thenReturn(world);
            when(actor.getUUID()).thenReturn(UUID.randomUUID()); when(actor.isAlive()).thenReturn(true);
            when(actor.hasLineOfSight(npc)).thenReturn(true); when(npc.isAlive()).thenReturn(true);
            when(npc.blockPosition()).thenReturn(KingdomMarketPlacesTest.stand(0));
            when(world.hasChunkAt(any())).thenReturn(true); when(world.isPositionEntityTicking(any())).thenReturn(true);
            states.when(() -> LivingKingdomsState.get(server)).thenReturn(state);
            quest.when(() -> QuestState.get(server)).thenReturn(quests);
        }
        KingdomPersonRegistry.View body(KingdomPersonRegistry.Role role) {
            var town=KingdomMarketPlacesTest.TOWN; var pos=KingdomMarketPlacesTest.stand(0);
            if(role==KingdomPersonRegistry.Role.INNKEEPER || role==KingdomPersonRegistry.Role.STOREKEEPER) {
                var report=new BuildingScanner.Report(role.anchor,BuildingScanner.Status.VALID,Map.of(),Map.of(),Set.of(pos));
                assertEquals(KingdomAnchorRegistry.Result.APPLIED,state.anchors().bind(KingdomMarketPlacesTest.OWNER,town,0,UUID.randomUUID(),-1,
                        pos,Direction.NORTH,BuildingScanner.Range.BASIC,report,0,0));
            }
            var p=state.people().ensure(town,role,0).orElseThrow();
            if(role==KingdomPersonRegistry.Role.MARKET_TRADER) {
                KingdomMarketPlacesTest.assign(state,0,0);
                state.marketDays().observe(town,2000,0,1,List.of(KingdomMarketCatalog.plan(p,de.quest.shrine.VillageBondType.GRANARY)),true).orElseThrow();
            }
            var ticket=state.people().reserve(p.id(),p.revision(),UUID.randomUUID(),pos,0).orElseThrow();
            assertTrue(state.people().commit(ticket));
            var current=state.people().person(p.id()).orElseThrow();
            when(world.getEntity(ticket.body())).thenReturn(npc);
            service.when(() -> KingdomNpcService.available(world,npc)).thenReturn(Optional.of(current));
            service.when(() -> KingdomNpcService.tradeAllowed(world,actor,p.id(),town)).thenReturn(true);
            return current;
        }
        InnDrawingMemory.Binding drawing() {
            var p=body(KingdomPersonRegistry.Role.INNKEEPER); var center=new BlockPos(300,70,400);
            var site=verifiedDrawingSite(center);
            var binding=new InnDrawingMemory.Binding(UUID.randomUUID(),p.id(),p.village(),p.name(),site);
            assertTrue(state.innDrawing().curate(binding)); return binding;
        }
        InnDrawingMemory.Site verifiedDrawingSite(BlockPos center) {
            var site=new InnDrawingMemory.Site(UUID.randomUUID(),center,true);
            doAnswer(call -> {
                BlockPos pos=call.getArgument(0); int y=pos.getY()-center.getY();
                int x=Math.abs(pos.getX()-center.getX()),z=Math.abs(pos.getZ()-center.getZ());
                var block=y==-1?net.minecraft.world.level.block.Blocks.DEEPSLATE
                        :y==1?net.minecraft.world.level.block.Blocks.MOSSY_COBBLESTONE_WALL
                        :x==2 && z==2?net.minecraft.world.level.block.Blocks.CRACKED_STONE_BRICKS:net.minecraft.world.level.block.Blocks.COBBLESTONE_STAIRS;
                return block.defaultBlockState();
            }).when(world).getBlockState(any());
            state.innDrawing().observe(site.source(),center,true);
            return site;
        }
        boolean drawing(InnDrawingMemory.Binding b,String action) { return InnDrawingService.command(actor,b.person().toString(),b.id().toString(),action); }
        void spoken(boolean value) { speech.when(() -> NpcSpeechService.privateLine(eq(actor),eq(npc),any(Component.class),any(Component.class))).thenReturn(value); }
        @Override public void close() { speech.close(); service.close(); quest.close(); states.close(); }
    }
    @Test void marketQuestionsRecheckVisitBodyFreshStandSightAndPermissionBeforeDelivery() {
        for(int mode=0;mode<8;mode++) try(var f=new Fixture()) {
            var p=f.body(KingdomPersonRegistry.Role.MARKET_TRADER);
            var visit=f.state.markets().visit(p.village()).orElseThrow(); var expected=visit.id();
            f.spoken(true);
            switch(mode) {
                case 1 -> expected=UUID.randomUUID();
                case 2 -> when(f.npc.blockPosition()).thenReturn(new BlockPos(99,64,99));
                case 3 -> when(f.world.hasChunkAt(any())).thenReturn(false);
                case 4 -> when(f.actor.hasLineOfSight(f.npc)).thenReturn(false);
                case 5 -> f.service.when(() -> KingdomNpcService.tradeAllowed(f.world,f.actor,p.id(),p.village())).thenReturn(false);
                case 6 -> f.state.anchors().invalidateEvidence(KingdomMarketPlacesTest.ANCHOR);
                case 7 -> f.spoken(false);
            }
            assertEquals(mode==0,MarketDayEncounters.ask(f.world,f.actor,f.npc,p,expected));
            assertEquals(mode==0,f.quests.getPlayerData(f.actor.getUUID()).getTradeRouteString("kingdoms.market.familiar").contains(p.id().toString()));
            if(mode>0 && mode<7) f.speech.verifyNoInteractions();
        }
    }
    @Test void drawingAcceptanceAndReturnCommitOnlyAfterSpokenDeliveryAndRejectStaleActions() {
        try(var f=new Fixture(); var rewards=mockStatic(de.quest.reward.StoryRewardService.class)) {
            var b=f.drawing(); var data=f.quests.getPlayerData(f.actor.getUUID());
            assertFalse(InnDrawingService.command(f.actor,b.person().toString(),UUID.randomUUID().toString(),"accept"));
            assertFalse(f.drawing(b,"return")); assertTrue(InnDrawingProgress.empty(data));
            f.spoken(false); assertFalse(f.drawing(b,"accept")); assertTrue(InnDrawingProgress.empty(data));
            f.spoken(true); assertTrue(f.drawing(b,"accept")); assertFalse(f.drawing(b,"accept"));
            assertFalse(f.drawing(b,"return"));
            InnDrawingProgress.save(data,InnDrawingProgress.read(data).observed(1).observed(2));
            f.spoken(false); assertFalse(f.drawing(b,"return")); assertFalse(f.state.innDrawing().recognized());
            f.spoken(true); assertTrue(f.drawing(b,"return")); assertTrue(f.state.innDrawing().recognized());
            assertTrue(InnDrawingService.journal(data).isEmpty());
            assertFalse(f.drawing(b,"return")); assertEquals(InnDrawingProgress.Stage.COMPLETE,InnDrawingProgress.read(data).stage());
            rewards.verify(()->de.quest.reward.StoryRewardService.awardAtTurnIn(f.actor,
                    de.quest.reward.StoryReward.FRAMED_RUIN_DRAWING),times(1));
        }
    }
    @Test void verifiedDrawingSupportsDeliberateActionsWhenBackgroundScansUsedTheirBudget() {
        try(var f=new Fixture()) {
            var innkeeper=f.body(KingdomPersonRegistry.Role.INNKEEPER);
            var center=KingdomMarketPlacesTest.POS.offset(-8,0,-83);
            f.verifiedDrawingSite(center);
            var data=f.quests.getPlayerData(f.actor.getUUID());
            assertTrue(KingdomStaffDialogue.remember(data,innkeeper.id()));
            var budget=KingdomBuildingService.workBudget(f.server);
            assertTrue(budget.takeBlocks(budget.blocks()-16));

            var offer=InnDrawingService.dialogue(f.world,f.actor,innkeeper,data);
            assertNotNull(offer,"An intact ruin with saved provenance is eligible for the drawing dialogue");
            InnDrawingService.delivered(f.state,data,offer);
            f.spoken(true);

            var floor=center.below();
            var air=net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            var deepslate=net.minecraft.world.level.block.Blocks.DEEPSLATE.defaultBlockState();
            when(f.world.getBlockState(floor)).thenReturn(air,deepslate);
            assertFalse(f.drawing(offer.binding(),"accept"));
            assertTrue(InnDrawingProgress.empty(data));
            assertTrue(f.drawing(offer.binding(),"accept"));
            assertEquals(InnDrawingProgress.Stage.INVESTIGATING,InnDrawingProgress.read(data).stage());

            when(f.actor.isShiftKeyDown()).thenReturn(true);
            when(f.actor.getLookAngle()).thenReturn(new Vec3(0,-1,0));
            for(var motif : List.of(center.offset(2,0,2), center.offset(1,-1,0))) {
                var point=Vec3.atCenterOf(motif);
                var hit=new BlockHitResult(point,Direction.UP,motif,false);
                when(f.actor.getEyePosition()).thenReturn(point.add(0,1,0));
                when(f.world.clip(any())).thenReturn(hit);
                assertEquals(InteractionResult.SUCCESS,InnDrawingService.examine(f.world,f.actor,hit));
            }
            assertEquals(3,InnDrawingProgress.read(data).observations());
            assertEquals(16,budget.blocks());
        }
    }
    @Test void drawingSkipsDamagedCloserSiteBeforeBindingAndKeepsBoundCoordinates() {
        try(var f=new Fixture()) {
            var innkeeper=f.body(KingdomPersonRegistry.Role.INNKEEPER);
            var near=KingdomMarketPlacesTest.POS.north(80);
            var far=KingdomMarketPlacesTest.POS.north(110);
            f.verifiedDrawingSite(near);
            f.verifiedDrawingSite(far);
            var data=f.quests.getPlayerData(f.actor.getUUID());
            KingdomStaffDialogue.remember(data,innkeeper.id());
            var air=net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            when(f.world.getBlockState(near.below())).thenReturn(air);

            var offer=InnDrawingService.dialogue(f.world,f.actor,innkeeper,data);
            assertNotNull(offer);
            assertEquals(far,offer.binding().site().center());
            InnDrawingService.delivered(f.state,data,offer);
            f.spoken(true);
            assertTrue(f.drawing(offer.binding(),"accept"));
            when(f.world.getBlockState(far.below())).thenReturn(air);
            assertEquals(far,InnDrawingService.dialogue(f.world,f.actor,innkeeper,data).binding().site().center());
            assertEquals(far,InnDrawingProgress.read(data).center());
        }
    }

    @Test void regionalSupplyShowsActualRewardItemsOnlyOnTheReadyChoice() {
        var label=Component.literal("Supply");
        var conversation=InnQuestChoices.choice(label,"/vq local_story speaker supply");
        assertTrue(conversation.rewards().isEmpty());
        var done=InnQuestChoices.choice(label,"/vq local_story speaker supply_return");
        assertEquals(de.quest.network.InnQuestChoicesPayload.Kind.TURN_IN,done.kind());
        assertEquals(List.of(6,3),done.rewards().stream().map(net.minecraft.world.item.ItemStack::getCount).toList());
        assertTrue(done.rewards().getFirst().is(net.minecraft.world.item.Items.BREAD));
        assertTrue(done.rewards().getLast().is(net.minecraft.world.item.Items.COOKED_MUTTON));
    }
    @Test void drawingUsesCurrentBodyAndDoesNotActThroughAnAbsentOrSupersededBody() {
        try(var f=new Fixture()) {
            var b=f.drawing(); var p=f.state.people().person(b.person()).orElseThrow(); f.spoken(true);
            when(f.world.getEntity(p.body())).thenReturn(null); assertFalse(f.drawing(b,"accept"));
            var replacement=mock(KingdomNpcEntity.class);
            when(f.world.getEntity(p.body())).thenReturn(replacement); when(replacement.isAlive()).thenReturn(true);
            when(replacement.blockPosition()).thenReturn(KingdomMarketPlacesTest.stand(0)); when(f.actor.hasLineOfSight(replacement)).thenReturn(true);
            assertFalse(f.drawing(b,"accept")); // Unrecognized replacement has no canonical ticket.
            f.service.when(() -> KingdomNpcService.available(f.world,replacement)).thenReturn(Optional.of(p));
            f.speech.when(() -> NpcSpeechService.privateLine(eq(f.actor),eq(replacement),any(Component.class),any(Component.class))).thenReturn(true);
            assertTrue(f.drawing(b,"accept")); assertEquals(b.person(),InnDrawingProgress.read(f.quests.getPlayerData(f.actor.getUUID())).person());
        }
    }
    @Test void drawingCannotAcceptWhileDeadSleepingUnloadedOrOutOfSight() {
        for(int mode=0;mode<5;mode++) try(var f=new Fixture()) {
            var b=f.drawing(); f.spoken(true);
            switch(mode) {
                case 0 -> when(f.npc.isAlive()).thenReturn(false);
                case 1 -> when(f.npc.isSleeping()).thenReturn(true);
                case 2 -> when(f.world.isPositionEntityTicking(any())).thenReturn(false);
                case 3 -> when(f.actor.hasLineOfSight(f.npc)).thenReturn(false);
                case 4 -> when(f.actor.isSpectator()).thenReturn(true);
            }
            assertFalse(f.drawing(b,"accept")); assertTrue(InnDrawingProgress.empty(f.quests.getPlayerData(f.actor.getUUID())));
            f.speech.verifyNoInteractions();
        }
    }
    @Test void observationRejectsMissedRaycastAndRequiresDeliberateSneaking() {
        try(var f=new Fixture()) {
            var b=f.drawing(); var data=f.quests.getPlayerData(f.actor.getUUID()); InnDrawingProgress.save(data,InnDrawingProgress.begin(b));
            var pos=b.site().center().offset(2,0,2); var point=Vec3.atCenterOf(pos);
            var hit=new BlockHitResult(point,Direction.UP,pos,false);
            assertEquals(InteractionResult.PASS,InnDrawingService.examine(f.world,f.actor,hit));
            when(f.actor.isShiftKeyDown()).thenReturn(true); when(f.actor.getEyePosition()).thenReturn(point.add(0,1,0));
            when(f.actor.getLookAngle()).thenReturn(new Vec3(0,-1,0));
            when(f.world.clip(any())).thenReturn(BlockHitResult.miss(point,Direction.UP,pos));
            assertEquals(InteractionResult.PASS,InnDrawingService.examine(f.world,f.actor,hit));
            assertEquals(0,InnDrawingProgress.read(data).observations());
        }
    }

    @Test void visibleDrawingOfferBindsWithoutSpokenGreetingAndSneakingRecoversTheMarketStory() {
        try (var f = new Fixture()) {
            var innkeeper=f.body(KingdomPersonRegistry.Role.INNKEEPER);
            var site=f.verifiedDrawingSite(KingdomMarketPlacesTest.POS.north(90));
            var town = innkeeper.village();
            var data = f.quests.getPlayerData(f.actor.getUUID());
            KingdomStaffDialogue.remember(data,innkeeper.id());
            assertTrue(f.state.marketStory().start(town));
            when(f.actor.getInventory()).thenReturn(mock(net.minecraft.world.entity.player.Inventory.class));
            when(f.world.dimension()).thenReturn(net.minecraft.world.level.Level.OVERWORLD);
            when(f.world.registryAccess()).thenReturn(net.minecraft.core.RegistryAccess.EMPTY);
            when(f.world.getChunkSource()).thenReturn(mock(net.minecraft.server.level.ServerChunkCache.class));
            when(f.npc.getLookControl()).thenReturn(mock(net.minecraft.world.entity.ai.control.LookControl.class));
            when(f.npc.getDisplayName()).thenReturn(Component.literal("Juna"));
            when(f.npc.getUUID()).thenReturn(innkeeper.body());
            var life = mock(de.quest.village.VillageLifeState.class);
            when(life.status(any())).thenReturn(de.quest.village.VillageLifeState.Status.ACTIVE);
            var spoken = new ArrayList<String>();
            f.speech.when(() -> NpcSpeechService.allowInteraction(f.world,f.actor,f.npc)).thenReturn(true);
            f.speech.when(() -> NpcSpeechService.privateLine(eq(f.actor), eq(f.npc), any(Component.class), any(Component.class)))
                    .thenAnswer(call -> {
                        spoken.add(call.<Component>getArgument(2).getString());
                        return !spoken.getLast().startsWith("quest.village-quest.inn_drawing.hint");
                    });
            try (var lives = mockStatic(de.quest.village.VillageLifeState.class);
                 var artifacts = mockStatic(ArtifactJourneyService.class);
                 var crisis = mockStatic(KingdomCrisisService.class);
                 var stories = mockStatic(KingdomStoryService.class);
                 var autonomy = mockStatic(KingdomAutonomyService.class);
                 var networking = mockStatic(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.class);
                 var friends = mockStatic(de.quest.quest.special.FriendsQuestService.class);
                 var portrait = mockStatic(NpcPortrait.class)) {
                portrait.when(() -> NpcPortrait.texture(f.npc)).thenReturn(de.quest.network.InnQuestChoicesPayload.NO_PORTRAIT);
                networking.when(() -> net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(f.actor,
                        de.quest.network.InnQuestChoicesPayload.ID)).thenReturn(true);
                lives.when(() -> de.quest.village.VillageLifeState.get(f.server)).thenReturn(life);
                f.service.when(() -> KingdomNpcService.interact(f.world, f.actor, f.npc)).thenCallRealMethod();
                KingdomNpcService.interact(f.world, f.actor, f.npc);
                assertTrue(spoken.getLast().startsWith("quest.village-quest.inn_drawing.hint"), spoken.toString());
                assertEquals(site.center(),f.state.innDrawing().binding().site().center());
                networking.when(() -> net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.canSend(f.actor,
                        de.quest.network.InnQuestChoicesPayload.ID)).thenReturn(false);
                when(f.actor.isShiftKeyDown()).thenReturn(true);
                KingdomNpcService.interact(f.world, f.actor, f.npc);
                assertTrue(spoken.getLast().startsWith("message.village-quest.market_story."), spoken.toString());
            }
        }
    }

    @Test void theMarketLinkRechecksTheLocalSpeakerAndKeepsTheNextStepInTheJournal() {
        try (var f = new Fixture()) {
            var innkeeper = f.body(KingdomPersonRegistry.Role.INNKEEPER);
            var town = innkeeper.village();
            when(f.actor.getUUID()).thenReturn(KingdomMarketPlacesTest.OWNER);
            when(f.world.dimension()).thenReturn(net.minecraft.world.level.Level.OVERWORLD);
            when(f.npc.getUUID()).thenReturn(innkeeper.body());
            var data = f.quests.getPlayerData(f.actor.getUUID());
            var speaker = innkeeper.body().toString();
            assertFalse(VillageMarketStoryService.discuss(f.actor, speaker, true));
            data.setMilestoneFlag(KingdomBuildingService.BUILDINGS_UNLOCK, true);
            assertTrue(VillageMarketStoryService.discuss(f.actor, speaker, false));
            assertTrue(VillageMarketStoryService.journal(f.world, f.actor).isEmpty());
            when(f.actor.distanceToSqr(f.npc)).thenReturn(37d);
            assertFalse(VillageMarketStoryService.discuss(f.actor, speaker, true));
            when(f.actor.distanceToSqr(f.npc)).thenReturn(36d);
            when(f.world.getEntity(innkeeper.body())).thenReturn(null);
            assertFalse(VillageMarketStoryService.discuss(f.actor, speaker, true));
            assertNull(f.state.marketStory().get(town));
            when(f.world.getEntity(innkeeper.body())).thenReturn(f.npc);
            assertTrue(VillageMarketStoryService.discuss(f.actor, speaker, true));
            assertEquals("special:market_place", VillageMarketStoryService.journal(f.world, f.actor).getFirst().entry().id());
            assertEquals(KingdomMarketPlaces.Result.APPLIED, KingdomMarketPlacesTest.assign(f.state, 0, 0));
            assertTrue(VillageMarketStoryService.journal(f.world, f.actor).isEmpty());
            assertFalse(VillageMarketStoryService.discuss(f.actor, speaker, true));
        }
    }

    @Test void marketSpeechOnlyNamesItemsThatActuallyHaveSaleStock() {
        var unknown = new KingdomMarketLedger.Goods("unknown", net.minecraft.resources.Identifier.withDefaultNamespace("missing_vq_test_item"), 1, 1, 0, 1, 0);
        var bread = new KingdomMarketLedger.Goods("bread", net.minecraft.resources.Identifier.withDefaultNamespace("bread"), 1, 2, 0, 1, 0);
        var wheatRequest = new KingdomMarketLedger.Goods("wheat", net.minecraft.resources.Identifier.withDefaultNamespace("wheat"), 1, 0, 2, 1, 1);
        var trader = new KingdomMarketLedger.TraderView(UUID.randomUUID(), UUID.randomUUID(), 10,
                List.of(new KingdomMarketLedger.GoodsView(unknown, 1, 0), new KingdomMarketLedger.GoodsView(bread, 0, 0),
                        new KingdomMarketLedger.GoodsView(wheatRequest, 0, 0)));
        assertTrue(MarketDayEncounters.stockedItems(trader).isEmpty());
        var restocked = new KingdomMarketLedger.TraderView(trader.person(), trader.home(), 10,
                List.of(trader.goods().getFirst(), new KingdomMarketLedger.GoodsView(bread, 1, 0)));
        assertEquals(List.of(net.minecraft.world.item.Items.BREAD), MarketDayEncounters.stockedItems(restocked));
    }

    @Test void pulseSupplyHistoryIsBoundedAndIndependentForTwoListeners() {
        var first = new de.quest.data.PlayerQuestData();
        var second = new de.quest.data.PlayerQuestData();
        var town = UUID.randomUUID();
        for (int i = 0; i < 20; i++) VillagePulse.rememberSupply(first, town + "/" + i + "/stable");
        assertFalse(VillagePulse.alreadyHeard(first, town + "/3/stable"));
        assertTrue(VillagePulse.alreadyHeard(first, town + "/4/stable"));
        assertTrue(VillagePulse.alreadyHeard(first, town + "/19/stable"));
        assertFalse(VillagePulse.alreadyHeard(second, town + "/19/stable"));
    }
}
