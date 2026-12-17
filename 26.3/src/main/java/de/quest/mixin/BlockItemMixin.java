package de.quest.mixin;

import de.quest.data.QuestState;
import de.quest.content.block.GuildNoticePostBlock;
import de.quest.guildtown.GuildTownService;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tracks only block placements that actually succeeded. */
@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void villageQuest$rejectGuildNoticePostOverlap(BlockPlaceContext context,
                                                           CallbackInfoReturnable<InteractionResult> cir) {
        if (context != null && GuildNoticePostBlock.blocksPlacementAt(
                context.getLevel(), context.getClickedPos())) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Inject(method = "canPlace", at = @At("HEAD"), cancellable = true)
    private void villageQuest$protectHallCrystal(BlockPlaceContext context,
            net.minecraft.world.level.block.state.BlockState state, CallbackInfoReturnable<Boolean> cir) {
        var level=context.getLevel();
        var pos=context.getClickedPos();
        boolean reserved=de.quest.hall.HallFixtureBlock.blocksCrystalPlacement(level,pos);
        if (state.getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
            var head=pos.relative(state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING));
            reserved |= de.quest.hall.HallFixtureBlock.blocksCrystalPlacement(level,head);
        }
        if (reserved) cir.setReturnValue(false);
    }

    @Inject(method = "place", at = @At("RETURN"))
    private void villageQuest$trackSuccessfulPlacement(BlockPlaceContext context,
                                                       CallbackInfoReturnable<InteractionResult> cir) {
        if (!cir.getReturnValue().consumesAction()
                || !(context.getLevel() instanceof ServerLevel world)
                || !(context.getPlayer() instanceof ServerPlayer player)) {
            return;
        }

        BlockItem item = (BlockItem) (Object) this;
        if (item.getBlock() == net.minecraft.world.level.block.Blocks.SNOW)
            de.quest.hall.ConstructionSnow.recordPlacement(world,context.getClickedPos());
        QuestState.get(world.getServer()).markTerrainModified(world,context.getClickedPos());
        GuildTownService.onPlaceBlock(world, player, context.getClickedPos(), item.getDefaultInstance());
        de.quest.quest.special.LutteCoastalQuest.placed(world,player,context.getClickedPos());
        de.quest.ambient.EncounterQuestService.placed(world,player,context.getClickedPos());
    }
}
