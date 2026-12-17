package de.quest.kingdom;

import de.quest.entity.KingdomNpcEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.item.component.SwingAnimation;

/** A visible beat during a proven, successfully delivered local observation. */
final class VillageMoment {
    private VillageMoment() {}

    static boolean available(ServerLevel world, KingdomNpcEntity body, long clock) {
        long daytime = Math.floorMod(clock, 24000);
        return daytime >= 1000 && daytime < 12000 && body.isAlive() && !body.isRemoved()
                && !body.isSleeping() && body.hurtTime == 0 && body.getTarget() == null
                && (body.getLastHurtByMob() == null || body.tickCount - body.getLastHurtByMobTimestamp() >= 200)
                && body.getNavigation() != null && body.getNavigation().isDone()
                && world.hasChunkAt(body.blockPosition()) && world.isPositionEntityTicking(body.blockPosition());
    }

    static void acknowledgeArrival(ServerLevel world, KingdomNpcEntity staff, KingdomNpcEntity visitor) {
        long clock = world.getOverworldClockTime();
        if (!available(world, staff, clock) || !available(world, visitor, clock)
                || staff.distanceToSqr(visitor) > 144 || !staff.hasLineOfSight(visitor) || !visitor.hasLineOfSight(staff)) return;
        look(staff, visitor);
        look(visitor, staff);
        staff.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
    }

    static void checkStores(ServerLevel world, LivingKingdomsState state, KingdomNpcEntity staff,
                            KingdomAnchorRegistry.AnchorView anchor) {
        if (!available(world, staff, world.getOverworldClockTime())) return;
        state.anchors().report(anchor.id()).stream()
                .flatMap(report -> report.stations().getOrDefault(BuildingScanner.Feature.BARREL, java.util.Set.of()).stream())
                .filter(pos -> pos.distSqr(staff.blockPosition()) <= 36 && world.hasChunkAt(pos))
                .min(java.util.Comparator.comparingDouble((net.minecraft.core.BlockPos pos) -> pos.distSqr(staff.blockPosition()))
                        .thenComparingLong(net.minecraft.core.BlockPos::asLong))
                .ifPresent(pos -> {
                    staff.getLookControl().setLookAt(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5);
                    staff.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
                });
    }

    static void markCooperation(ServerLevel world, LivingKingdomsState state, KingdomNpcEntity staff,
                                KingdomPersonRegistry.View person) {
        long clock = world.getOverworldClockTime();
        if (!available(world, staff, clock)) return;
        var role = person.role() == KingdomPersonRegistry.Role.LEADER
                ? KingdomPersonRegistry.Role.INNKEEPER : KingdomPersonRegistry.Role.LEADER;
        var colleague = state.people().staff(person.village(), role).orElse(null);
        if (colleague == null || colleague.body() == null || colleague.visit() != null
                || !(world.getEntity(colleague.body()) instanceof KingdomNpcEntity partner)
                || KingdomNpcService.available(world, partner).filter(p -> p.id().equals(colleague.id())).isEmpty()
                || !available(world, partner, clock) || staff.distanceToSqr(partner) > 36
                || !staff.hasLineOfSight(partner) || !partner.hasLineOfSight(staff)) return;
        look(staff, partner);
        look(partner, staff);
        partner.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT);
    }

    private static void look(KingdomNpcEntity body, KingdomNpcEntity target) {
        LookControl look = body.getLookControl();
        look.setLookAt(target.getX(), target.getEyeY(), target.getZ());
    }
}
