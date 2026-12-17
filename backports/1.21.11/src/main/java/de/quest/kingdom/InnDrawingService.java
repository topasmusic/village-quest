package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.quest.story.StoryQuestKeys;
import de.quest.quest.story.StoryQuestService;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** One optional exploration, with deliberate observations and a return to its original person. */
public final class InnDrawingService {
    public static final String TRACKER="special:inn_drawing";
    record Dialogue(Component line,InnDrawingMemory.Binding binding,InnDrawingProgress.Entry recalled,boolean localReaction) {}
    private InnDrawingService() {}

    /** Existing story placement is the provenance. This never places or searches for a structure. */
    public static void placed(ServerLevel world,UUID source,BlockPos center) {
        if(world==world.getServer().overworld()) LivingKingdomsState.get(world.getServer()).innDrawing().observe(source,center,false);
    }
    private static boolean loaded(ServerLevel world,BlockPos center) {
        for(int x=(center.getX()-3)>>4;x<=(center.getX()+3)>>4;x++)
            for(int z=(center.getZ()-3)>>4;z<=(center.getZ()+3)>>4;z++)
                if(!world.hasChunkAt(new BlockPos(x*16,center.getY(),z*16))) return false;
        return true;
    }
    /** The actual 7x3x7 template is rotationally symmetric in these two persistent motifs. */
    static boolean intact(java.util.function.Function<BlockPos,net.minecraft.world.level.block.state.BlockState> block,BlockPos center) {
        for(var offset:List.of(BlockPos.ZERO,new BlockPos(1,0,0),new BlockPos(-1,0,0),new BlockPos(0,0,1),new BlockPos(0,0,-1)))
            if(!block.apply(center.offset(offset).below()).is(Blocks.DEEPSLATE)) return false;
        for(int x:new int[]{-2,2}) for(int z:new int[]{-2,2}) {
            if(!block.apply(center.offset(x,0,z)).is(Blocks.CRACKED_STONE_BRICKS)
                    || !block.apply(center.offset(x,1,z)).is(Blocks.MOSSY_COBBLESTONE_WALL)
                    || !block.apply(center.offset(x<0?-3:3,0,z)).is(Blocks.COBBLESTONE_STAIRS)
                    || !block.apply(center.offset(x,0,z<0?-3:3)).is(Blocks.COBBLESTONE_STAIRS)) return false;
        }
        return true;
    }
    private static boolean verifiedSiteUsable(ServerLevel world,BlockPos center) {
        // Check a known site's motif using only currently loaded chunks.
        return !loaded(world,center) || intact(world::getBlockState,center);
    }
    private static Boolean inspectDuringScan(ServerLevel world,BlockPos center) {
        if(!loaded(world,center) || !KingdomBuildingService.workBudget(world.getServer()).takeBlocks(21)) return null;
        return intact(world::getBlockState,center);
    }
    /** Runs inside the existing bounded player observation list, not a new tick listener. */
    static void observe(ServerLevel world,ServerPlayer actor) {
        if(world!=world.getServer().overworld() || !actor.isAlive() || actor.isSpectator()) return;
        var state=LivingKingdomsState.get(world.getServer()); var memory=state.innDrawing();
        if(memory.readOnly()) return;
        var data=QuestState.get(world.getServer()).getPlayerData(actor.getUUID());
        var personal=InnDrawingProgress.read(data);
        if(personal!=null && (memory.binding()==null || personal.matches(memory.binding()))
                && actor.blockPosition().distSqr(personal.center())<=64*64
                && memory.sites().stream().noneMatch(s -> s.center().equals(personal.center()))) {
            // A separately saved personal dossier can recover only its exact physically rechecked site.
            if(Boolean.TRUE.equals(inspectDuringScan(world,personal.center()))) memory.observe(actor.getUUID(),personal.center(),true);
        }
        BlockPos legacy=null;
        if(data.getTradeRouteInt("reserved_heartstone_ruin_placed")==1)
            legacy=new BlockPos(data.getTradeRouteInt("reserved_heartstone_ruin_x"),data.getTradeRouteInt("reserved_heartstone_ruin_y"),data.getTradeRouteInt("reserved_heartstone_ruin_z"));
        else if(StoryQuestService.hasStoryFlag(world,actor.getUUID(),StoryQuestKeys.SHRINES_RUIN_PLACED))
            legacy=new BlockPos(StoryQuestService.getQuestInt(world,actor.getUUID(),StoryQuestKeys.SHRINES_TARGET_X),StoryQuestService.getQuestInt(world,actor.getUUID(),StoryQuestKeys.SHRINES_TARGET_Y),StoryQuestService.getQuestInt(world,actor.getUUID(),StoryQuestKeys.SHRINES_TARGET_Z));
        BlockPos recorded=legacy;
        if(recorded!=null && actor.blockPosition().distSqr(recorded)<=64*64 && memory.sites().stream().noneMatch(s -> s.center().equals(recorded))) placed(world,actor.getUUID(),recorded);
        var candidate=memory.sites().stream().filter(s -> actor.blockPosition().distSqr(s.center())<=64*64)
                .min(Comparator.comparingDouble(s -> actor.blockPosition().distSqr(s.center()))).orElse(null);
        if(candidate!=null) {
            Boolean valid=inspectDuringScan(world,candidate.center()); if(valid!=null) memory.observe(candidate.source(),candidate.center(),valid);
        }
    }
    static Dialogue dialogue(ServerLevel world,ServerPlayer actor,KingdomPersonRegistry.View person,PlayerQuestData data) {
        if(world!=world.getServer().overworld() || person.visit()!=null || person.guest()>=0) return null;
        var state=LivingKingdomsState.get(world.getServer()); var memory=state.innDrawing();
        if(memory.readOnly()) return null;
        var binding=memory.binding();
        if(person.role()!=KingdomPersonRegistry.Role.INNKEEPER) {
            if(binding==null || !memory.recognized() || !binding.village().equals(person.village())
                    || person.role()!=KingdomPersonRegistry.Role.STOREKEEPER && person.role()!=KingdomPersonRegistry.Role.LEADER
                    || data.getTradeRouteString("kingdoms.inn_drawing.local_heard").equals(binding.id().toString())) return null;
            return new Dialogue(t("local_reaction",binding.name()),binding,null,true);
        }
        if(!KingdomStaffDialogue.seen(data,person.id())) return null;
        var progress=InnDrawingProgress.read(data);
        boolean recovering=binding==null && progress!=null;
        if(binding==null) {
            var town=state.village(person.village()).orElse(null); if(town==null || progress==null && !InnDrawingProgress.empty(data)) return null;
            var site=recovering?memory.sites().stream().filter(s -> s.verified() && s.center().equals(progress.center())).findFirst().orElse(null)
                    :memory.sites().stream().filter(InnDrawingMemory.Site::verified)
                    .filter(s -> s.center().distSqr(town.arrival())>=64*64 && s.center().distSqr(town.arrival())<=2048*2048)
                    .sorted(Comparator.comparingDouble(s -> s.center().distSqr(town.arrival())))
                    .filter(s -> verifiedSiteUsable(world,s.center())).findFirst().orElse(null);
            if(site==null) return null;
            if(recovering && !verifiedSiteUsable(world,site.center())) return null;
            binding=recovering?InnDrawingProgress.recoverBinding(progress,person,memory.sites())
                    :new InnDrawingMemory.Binding(UUID.randomUUID(),person.id(),person.village(),person.name(),site);
        }
        if(binding==null) return null;
        if(!binding.person().equals(person.id())) return null;
        if(progress==null && !InnDrawingProgress.empty(data)) return null;
        if(progress==null) return new Dialogue(t("hint").append(" ").append(action(binding,"accept")),binding,null,false);
        if(!progress.matches(binding)) return null;
        if(progress.stage()==InnDrawingProgress.Stage.COMPLETE) {
            if(progress.recalled() && !recovering) return null;
            return new Dialogue(t("reunion"),binding,progress.recall(),false);
        }
        if(progress.stage()==InnDrawingProgress.Stage.ENDED) return new Dialogue(t("ended").append(" ").append(action(binding,"resume")),binding,null,false);
        String key=progress.stage()==InnDrawingProgress.Stage.BLOCKED?"blocked":progress.observations()==3?"ready":"waiting";
        return new Dialogue(t(key).append(" ").append(action(binding,progress.observations()==3?"return":"sketch"))
                .append(" ").append(action(binding,"end")),binding,null,false);
    }
    static void delivered(LivingKingdomsState state,PlayerQuestData data,Dialogue dialogue) {
        if(state.innDrawing().curate(dialogue.binding())) {
            if(dialogue.recalled()!=null) InnDrawingProgress.save(data,dialogue.recalled());
            if(dialogue.recalled()!=null && dialogue.recalled().stage()==InnDrawingProgress.Stage.COMPLETE) state.innDrawing().recognize(dialogue.binding().id());
            if(dialogue.localReaction()) data.setTradeRouteString("kingdoms.inn_drawing.local_heard",dialogue.binding().id().toString());
        }
    }
    private static Component action(InnDrawingMemory.Binding binding,String action) {
        return t("action."+action).withStyle(s -> s.withColor(0x78B8CC).withClickEvent(new ClickEvent.RunCommand(
                "/vq drawing "+binding.person()+" "+binding.id()+" "+action)));
    }
    private static boolean local(ServerLevel world,ServerPlayer actor,InnDrawingMemory.Binding binding) {
        var state=LivingKingdomsState.get(world.getServer()); var person=state.people().person(binding.person()).orElse(null);
        if(person==null || person.body()==null || person.visit()!=null || !(world.getEntity(person.body()) instanceof KingdomNpcEntity npc)
                || !npc.isAlive() || npc.isRemoved() || npc.isSleeping() || npc.hurtTime>0 || npc.getTarget()!=null
                || !world.hasChunkAt(npc.blockPosition()) || !world.isPositionEntityTicking(npc.blockPosition())
                || actor.distanceToSqr(npc)>64 || !actor.hasLineOfSight(npc)
                || KingdomNpcService.available(world,npc).filter(p -> p.id().equals(binding.person())).isEmpty()
                || state.anchors().official(binding.village(),BuildingScanner.Role.INN).filter(a -> state.anchors().mayContinue(a.id(),world.getServer().overworld().getGameTime())).isEmpty()) return false;
        return !KingdomNpcService.refuses(world,actor,npc);
    }
    public static boolean command(ServerPlayer actor,String person,String id,String action) {
        if(actor==null || !actor.level().getServer().isSameThread() || !actor.isAlive() || actor.isSpectator()) return false;
        var world=actor.level(); var state=LivingKingdomsState.get(world.getServer());
        var quests=QuestState.get(world.getServer()); var data=quests.getPlayerData(actor.getUUID());
        var binding=state.innDrawing().binding(); var entry=InnDrawingProgress.read(data);
        if(binding==null || !binding.person().toString().equals(person) || !binding.id().toString().equals(id)
                || entry!=null && !entry.matches(binding)) return unavailable(actor);
        if(action.equals("sketch") && entry!=null) { for(var line:details(entry)) actor.sendSystemMessage(line); return true; }
        if(action.equals("examine") && entry!=null) return examine(world,actor,look(world,actor))!=InteractionResult.PASS;
        if(world!=world.getServer().overworld() || !local(world,actor,binding)) return unavailable(actor);
        var npc=(KingdomNpcEntity)world.getEntity(state.people().person(binding.person()).orElseThrow().body());
        InnDrawingProgress.Entry changed;
        Component line;
        switch(action) {
            case "accept" -> {
                if(entry!=null || !InnDrawingProgress.empty(data)) return unavailable(actor);
                var site=state.innDrawing().sites().stream().filter(s -> s.center().equals(binding.site().center()) && s.verified()).findFirst().orElse(null);
                if(site==null || !verifiedSiteUsable(world,site.center())) return unavailable(actor);
                changed=InnDrawingProgress.begin(binding); line=t("intro");
            }
            case "return" -> {
                if(entry==null || entry.observations()!=3 || entry.stage()==InnDrawingProgress.Stage.COMPLETE || entry.stage()==InnDrawingProgress.Stage.ENDED) return unavailable(actor);
                changed=entry.stage(InnDrawingProgress.Stage.COMPLETE); line=t("conclusion");
            }
            case "end" -> {
                if(entry==null || entry.stage()==InnDrawingProgress.Stage.COMPLETE || entry.stage()==InnDrawingProgress.Stage.ENDED) return unavailable(actor);
                changed=entry.stage(InnDrawingProgress.Stage.ENDED); line=t("end");
            }
            case "resume" -> {
                if(entry==null || entry.stage()!=InnDrawingProgress.Stage.ENDED) return unavailable(actor);
                changed=entry.stage(InnDrawingProgress.Stage.INVESTIGATING); line=t("resume");
            }
            default -> { return unavailable(actor); }
        }
        if(!NpcSpeechService.privateLine(actor,npc,line,line)) return false;
        InnDrawingProgress.save(data,changed); quests.setDirty();
        if(changed.stage()==InnDrawingProgress.Stage.COMPLETE) {
            state.innDrawing().recognize(binding.id());
            de.quest.reward.StoryRewardService.awardAtTurnIn(actor,de.quest.reward.StoryReward.FRAMED_RUIN_DRAWING);
            if (actor.connection!=null) {
                de.quest.quest.QuestBookHelper.refreshQuestBook(world,actor);
                de.quest.quest.QuestTrackerService.refresh(world,actor);
            }
        }
        for(var detail:details(changed)) actor.sendSystemMessage(detail);
        return true;
    }
    private static BlockHitResult look(ServerLevel world,ServerPlayer actor) {
        return world.clip(new ClipContext(actor.getEyePosition(),actor.getEyePosition().add(actor.getLookAngle().scale(5)),ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,actor));
    }
    static int observation(BlockPos center,BlockPos hit) {
        int x=hit.getX()-center.getX(),y=hit.getY()-center.getY(),z=hit.getZ()-center.getZ();
        if(y==0 && Math.abs(x)==2 && Math.abs(z)==2 || y==0 && (Math.abs(x)==3 && Math.abs(z)==2 || Math.abs(x)==2 && Math.abs(z)==3)) return 1;
        return y==-1 && Math.abs(x)+Math.abs(z)==1?2:0;
    }
    public static InteractionResult examine(ServerLevel world,ServerPlayer actor,BlockHitResult hit) {
        if(actor.level()!=world || world!=world.getServer().overworld() || !world.getServer().isSameThread() || !actor.isAlive() || actor.isSpectator() || !actor.isShiftKeyDown()) return InteractionResult.PASS;
        var quests=QuestState.get(world.getServer()); var data=quests.getPlayerData(actor.getUUID()); var entry=InnDrawingProgress.read(data);
        if(entry==null || entry.stage()==InnDrawingProgress.Stage.COMPLETE || entry.stage()==InnDrawingProgress.Stage.ENDED
                || !entry.matches(LivingKingdomsState.get(world.getServer()).innDrawing().binding()) || hit==null || hit.getType()!=HitResult.Type.BLOCK) return InteractionResult.PASS;
        int bit=observation(entry.center(),hit.getBlockPos());
        if(bit==0 || actor.getEyePosition().distanceToSqr(hit.getLocation())>36) return InteractionResult.PASS;
        var actual=look(world,actor);
        if(actual.getType()!=HitResult.Type.BLOCK || !actual.getBlockPos().equals(hit.getBlockPos())) return InteractionResult.PASS;
        if(!loaded(world,entry.center())) { actor.sendSystemMessage(t("check_later")); return InteractionResult.SUCCESS; }
        if(!intact(world::getBlockState,entry.center())) {
            InnDrawingProgress.save(data,entry.stage(InnDrawingProgress.Stage.BLOCKED)); quests.setDirty();
            actor.sendSystemMessage(t("changed")); return InteractionResult.SUCCESS;
        }
        if((entry.observations()&bit)!=0 && entry.stage()!=InnDrawingProgress.Stage.BLOCKED) { actor.sendSystemMessage(t("already")); return InteractionResult.SUCCESS; }
        var changed=entry.observed(bit); InnDrawingProgress.save(data,changed); quests.setDirty();
        actor.sendSystemMessage(t(bit==1?"observed_steps":"observed_cross"));
        if(changed.observations()==3) actor.sendSystemMessage(t("go_back",entry.name()));
        return InteractionResult.SUCCESS;
    }
    public static boolean active(PlayerQuestData data) {
        var entry=InnDrawingProgress.read(data); return entry!=null && entry.stage()!=InnDrawingProgress.Stage.COMPLETE && entry.stage()!=InnDrawingProgress.Stage.ENDED;
    }
    private static List<Component> details(InnDrawingProgress.Entry entry) {
        var lines=new ArrayList<Component>();
        lines.add(t("owner",entry.name())); lines.add(t("location",entry.center().getX(),entry.center().getY(),entry.center().getZ()));
        lines.add(t("clue_steps")); lines.add(t("clue_cross"));
        lines.add(t("progress",Integer.bitCount(entry.observations()),2));
        lines.add(t("status."+entry.stage().name().toLowerCase(Locale.ROOT),entry.name()));
        if(entry.stage()==InnDrawingProgress.Stage.COMPLETE) lines.add(t("journal_end"));
        else lines.add(t("controls",Component.keybind("key.sneak"),Component.keybind("key.use")));
        return lines;
    }
    public static boolean abandon(ServerPlayer actor) {
        var quests = QuestState.get(actor.level().getServer());
        var data = quests.getPlayerData(actor.getUUID());
        var drawing = InnDrawingProgress.read(data);
        if (drawing == null || drawing.stage() == InnDrawingProgress.Stage.COMPLETE) return false;
        data.setTradeRouteString(InnDrawingProgress.KEY, "");
        quests.setDirty();
        return true;
    }

    public static List<JournalActiveQuest> journal(PlayerQuestData data) {
        var entry=InnDrawingProgress.read(data);
        if(entry==null || entry.stage()==InnDrawingProgress.Stage.COMPLETE) return List.of();
        var lines=new ArrayList<>(details(entry));
        var status=lines.remove(5);
        lines.add(new de.quest.quest.QuestObjectiveProgress.Part(t("objective_steps"),entry.observations()&1,1).line());
        lines.add(new de.quest.quest.QuestObjectiveProgress.Part(t("objective_cross"),(entry.observations()>>1)&1,1).line());
        lines.add(new de.quest.quest.QuestObjectiveProgress.Part(t("objective_return",entry.name()),0,1).line());
        return List.of(new JournalActiveQuest(new TrackerEntry(TRACKER,"special",t("title"),status),lines,-1));
    }
    private static boolean unavailable(ServerPlayer actor) { actor.sendSystemMessage(t("unavailable")); return false; }
    private static MutableComponent t(String key,Object... args) { return Component.translatable("quest.village-quest.inn_drawing."+key,args); }
}
