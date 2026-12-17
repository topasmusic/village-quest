package de.quest.kingdom;

import de.quest.commands.AdminCommands;
import de.quest.entity.KingdomNpcEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/** Read-only inspection of the closest registered village, visible to the invoking operator. */
public final class LivingWorldDiagnostics {
    private LivingWorldDiagnostics() {}

    public static int show(CommandSourceStack source) {
        var actor = source.getPlayer();
        var server = source.getServer();
        if (actor == null || !server.isSameThread() || !AdminCommands.canManageRespawn(source)) return 0;
        var world = actor.level();
        var state = LivingKingdomsState.get(server);
        var nearest = state.nearVillages(world.dimension().identifier().toString(), actor.blockPosition(), 64, 1);
        if (nearest.isEmpty()) {
            source.sendFailure(LivingWorldStories.text("diagnose_missing"));
            return 0;
        }
        var village = nearest.getFirst();
        long now = server.overworld().getGameTime();
        source.sendSuccess(() -> LivingWorldStories.text("diagnose_village", village.name(), village.id().toString()), false);
        for (var kind : LivingWorldPlaces.Kind.values()) {
            var binding = state.livingWorldPlaces().binding(village.id(), kind).orElse(null);
            var label = LivingWorldStories.text(kind == LivingWorldPlaces.Kind.RECEPTION ? "diagnose_reception" : "diagnose_workplace");
            if (binding == null) {
                source.sendSuccess(() -> LivingWorldStories.text("diagnose_unbound", label), false);
                continue;
            }
            var inspection = LivingWorldPlaces.inspect(state, village.id(), binding.anchor(), binding.layout(), binding.point(), now);
            var problem = inspection.problem();
            if (problem == null) {
                problem = kind == LivingWorldPlaces.Kind.WORKPLACE && !LivingWorldPlaces.surface(world, binding.point())
                        ? LivingWorldPlaces.Problem.SURFACE : LivingWorldPlaces.obstruction(world, inspection.geometry());
            }
            Component detail = LivingWorldStories.text(problem == null ? "diagnose_active" : problem.message());
            var point = binding.point();
            source.sendSuccess(() -> LivingWorldStories.text("diagnose_place", label, binding.layout().name(),
                    binding.revision(), point.getX(), point.getY(), point.getZ(), detail), false);
        }
        for (var role : new KingdomPersonRegistry.Role[]{
                KingdomPersonRegistry.Role.NELA, KingdomPersonRegistry.Role.TARIN, KingdomPersonRegistry.Role.BERA}) {
            var view = state.people().staff(village.id(), role).orElse(null);
            if (view == null) {
                source.sendSuccess(() -> LivingWorldStories.text("diagnose_unseen", role.name()), false);
                continue;
            }
            var body = view.body() == null ? null : world.getEntity(view.body());
            var presence = body instanceof KingdomNpcEntity npc
                    && world.isPositionEntityTicking(npc.blockPosition())
                    && KingdomNpcService.available(world, npc).filter(p -> view.id().equals(p.id())).isPresent()
                    ? LivingWorldStories.text("diagnose_present", view.generation())
                    : LivingWorldStories.text("diagnose_unconfirmed", view.presence().name());
            source.sendSuccess(() -> LivingWorldStories.text("diagnose_person", view.displayName(), view.id().toString(),
                    presence), false);
        }
        return 1;
    }
}
