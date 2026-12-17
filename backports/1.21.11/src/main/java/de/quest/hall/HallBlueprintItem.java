package de.quest.hall;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public final class HallBlueprintItem extends Item {
    public HallBlueprintItem(Properties properties) { super(properties); }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (context.getHand() != InteractionHand.MAIN_HAND || context.getClickedFace() != Direction.UP)
            return InteractionResult.PASS;
        if (context.getPlayer() instanceof ServerPlayer actor) {
            var clicked = context.getClickedPos();
            var ground = actor.level().getBlockState(clicked);
            boolean looseCover = HallConstruction.clearable(ground) && !ground.isAir();
            HallService.aim(actor,clicked.above(looseCover ? (HallConstruction.upperPlant(ground) ? 0 : 1) : 2));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult use(Level world, Player user, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (user instanceof ServerPlayer actor) HallService.useBlueprint(actor);
        return InteractionResult.SUCCESS;
    }
}
