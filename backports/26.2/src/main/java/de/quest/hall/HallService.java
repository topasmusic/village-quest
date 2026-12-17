package de.quest.hall;

import static com.mojang.brigadier.arguments.StringArgumentType.getString;
import static com.mojang.brigadier.arguments.StringArgumentType.word;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.ferry.FerryRuneAdventure;
import de.quest.ferry.PhaseBAdventure;
import de.quest.guildtown.GuildTownProgress;
import de.quest.guildtown.GuildTownStory;
import de.quest.hall.HallProjects.Mode;
import de.quest.hall.HallProjects.Project;
import de.quest.kingdom.KingdomPersonRegistry.Role;
import de.quest.network.HallPayload;
import de.quest.registry.ModBlocks;
import de.quest.registry.ModItems;
import de.quest.reward.StoryReward;
import de.quest.reward.StoryRewardService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Rotation;

public final class HallService {
    private static final String HEARD = PersonalResetReceipts.PREFIX + "hall.heard";
    private static final String PLAN = PersonalResetReceipts.PREFIX + "hall.plan";
    private static final String OWNER = "villageQuestBlueprintOwner";
    private static final int CONFIRM_RANGE = 9, SURVEY_RANGE = 48;
    private static final Map<UUID, Selection> SELECTIONS = new HashMap<>();
    private static final Map<UUID, HallPayload.Construction> OPEN = new HashMap<>();
    private record CancelPrompt(UUID project,long until) {}
    private static final Map<UUID,CancelPrompt> CANCEL_PROMPTS = new HashMap<>();
    private static final Map<UUID, Long> MATERIAL_COOLDOWNS = new HashMap<>();
    private record Selection(HallPlan.Kind kind, Rotation rotation, BlockPos at, boolean moving,
                             UUID parent, String connection, HallConstruction.Obstacle obstacle, HallPayload.PreviewMode mode) {
        Selection(HallPlan.Kind kind, Rotation rotation, BlockPos at, boolean moving) {
            this(kind, rotation, at, moving, null, "", null, HallPayload.PreviewMode.VISIBLE);
        }

        Selection withObstacle(HallConstruction.Obstacle current) {
            return new Selection(kind, rotation, at, moving, parent, connection, current, mode);
        }
        Selection withMode(HallPayload.PreviewMode next) {
            return new Selection(kind, rotation, at, moving, parent, connection, obstacle, next);
        }
    }
    public record Topic(String id, Component label) {}

    private HallService() {}

    public static MutableComponent text(String key, Object... args) {
        return Component.translatable("quest.village-quest.hall." + key, args);
    }

    public static Component name(HallPlan.Kind kind) { return text("wing." + kind.id()); }

    /** Only a walkable station inside Bera's existing certified area may be used for a visit. */
    public static BlockPos dedicationVisit(ServerLevel world, java.util.Set<BlockPos> floor, BlockPos station) {
        var ledger = HallProjects.get(world.getServer());
        for (var site : ledger.projects()) {
            if (site.kind != HallPlan.Kind.GREAT_HALL || site.mode != Mode.COMPLETE || site.blessed || !site.current()) continue;
            long now=world.getGameTime();
            if (site.dedicationUntil>0 && now>=site.dedicationUntil) continue;
            var approach = HallPlan.approach(site.origin,site.rotation);
            if (!approach.closerThan(station,15)) continue;
            var owner = world.getServer().getPlayerList().getPlayer(site.owner);
            if (owner == null || owner.level() != world || !owner.isAlive() || owner.isSpectator()
                    || !owner.blockPosition().closerThan(approach,16)) continue;
            for (var target : List.of(approach,approach.below(),approach.above())) {
                if (floor.contains(target) && world.isPositionEntityTicking(target)
                        && world.getBlockState(target).getCollisionShape(world,target).isEmpty()
                        && world.getBlockState(target.above()).getCollisionShape(world,target.above()).isEmpty()
                        && world.getFluidState(target).isEmpty()) {
                    if (site.dedicationUntil==0) {
                        site.dedicationUntil=now+20*60*10;
                        ledger.setDirty();
                        owner.sendSystemMessage(text("dedication_visit"));
                    }
                    return target;
                }
            }
        }
        return null;
    }

    public static List<de.quest.quest.JournalActiveQuest> journal(ServerPlayer player) {
        if (!eligible(player) || !data(player).hasTradeRouteFlag(HEARD)) return List.of();
        var ledger = HallProjects.get(player.level().getServer());
        var main = ledger.owned(player.getUUID(), HallPlan.Kind.GREAT_HALL);
        boolean hasPlan = hasBlueprint(player, null);
        var lines = new ArrayList<Component>();
        lines.add(text(!hasPlan ? "journal_plan" : main == null ? "journal_foundation"
                : main.mode != Mode.COMPLETE ? "journal_build" : !main.blessed ? "blessing_pending" : "journal_stone"));
        if (main != null && main.blessed) lines.addAll(HallGallery.summary(player, ledger));
        return List.of(new de.quest.quest.JournalActiveQuest(new de.quest.quest.TrackerEntry(
                "special:hall_legacy", "special", text("title"), lines.getFirst()), lines,
                hasPlan ? de.quest.network.Payloads.JournalActionPayload.ACTION_HALL : -1));
    }

    public static List<de.quest.network.JourneyPayload.Node> journey(ServerPlayer player) {
        var path = de.quest.network.JourneyPayload.Path.LEGEND;
        var ledger = HallProjects.get(player.level().getServer());
        var data = data(player);
        boolean hasPlan = hasBlueprint(player, null);
        boolean canOpen = hasPlan && eligible(player);
        var entries = new ArrayList<de.quest.network.JourneyPayload.Node>();
        var action = de.quest.network.Payloads.JournalActionPayload.ACTION_HALL;
        for (var kind : HallPlan.Kind.values()) {
            var project = ledger.owned(player.getUUID(), kind);
            boolean main = kind == HallPlan.Kind.GREAT_HALL;
            var status = de.quest.network.JourneyPayload.Status.LOCKED;
            Component hint;
            if (project != null && project.mode == Mode.COMPLETE) {
                status = project.blessed ? de.quest.network.JourneyPayload.Status.COMPLETED : de.quest.network.JourneyPayload.Status.READY;
                hint = project.blessed ? Component.empty() : text("blessing_pending");
            } else if (project != null && (project.mode == Mode.ACTIVE || project.mode == Mode.PAUSED)) {
                status = project.mode == Mode.PAUSED ? de.quest.network.JourneyPayload.Status.PAUSED : de.quest.network.JourneyPayload.Status.ACTIVE;
                hint = text("journal_build");
            } else if (known(player, ledger, kind) && canOpen && ledger.readable()) {
                status = de.quest.network.JourneyPayload.Status.AVAILABLE;
                hint = text("journal_foundation");
            } else if (main) {
                hint = text(data.hasTradeRouteFlag(HEARD) ? "journal_plan" : "find_nela");
            } else {
                hint = text(!ledger.readable() ? "saved_blocked" : "journal_stone");
            }
            var row = new de.quest.network.JourneyPayload.Node(path, status, name(kind), hint, "", canOpen ? action : -1)
                    .identified("hall:" + kind.id());
            if (status == de.quest.network.JourneyPayload.Status.LOCKED || status == de.quest.network.JourneyPayload.Status.AVAILABLE)
                row = row.withRequirements(requirements(player, ledger, kind));
            entries.add(row);
        }
        var main = ledger.owned(player.getUUID(), HallPlan.Kind.GREAT_HALL);
        boolean dedicated = main != null && main.blessed && main.mode == Mode.COMPLETE;
        var collectionStatus = PersonalResetReceipts.has(data, HallGallery.COMPLETION_RECEIPT)
                ? de.quest.network.JourneyPayload.Status.COMPLETED
                : dedicated ? de.quest.network.JourneyPayload.Status.ACTIVE : de.quest.network.JourneyPayload.Status.LOCKED;
        entries.add(new de.quest.network.JourneyPayload.Node(path, collectionStatus,
                de.quest.quest.JourneyView.text("collection"),
                dedicated ? HallGallery.summary(player, ledger).getFirst() : text("requirements.short.dedicated"),
                "", canOpen ? action : -1).identified("hall:collection"));
        return List.copyOf(entries);
    }

    public static void journeyOffers(ServerPlayer player, PlayerQuestData data,
                                      List<de.quest.quest.JourneyOpportunityNotifier.Offer> offers) {
        if (!hasBlueprint(player, null)) return;
        var ledger = HallProjects.get(player.level().getServer());
        if (!ledger.readable()) return;
        var main = ledger.owned(player.getUUID(), HallPlan.Kind.GREAT_HALL);
        if (main == null || !main.blessed || main.mode != Mode.COMPLETE) return;
        for (var kind : HallPlan.Kind.values()) {
            if (kind == HallPlan.Kind.GREAT_HALL || !wingEvidence(data, kind)) continue;
            offers.add(new de.quest.quest.JourneyOpportunityNotifier.Offer("hall." + kind.id(), name(kind),
                    de.quest.quest.JourneyView.text("notice.hall"), true,
                    eligible(player) && ledger.owned(player.getUUID(), kind) == null));
        }
    }

    public static void register() {
        // Register persistent attachments before any chunk or player document is read.
        HallMaterials.install();
        HallConstruction.install();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            var ledger=HallProjects.get(server);
            HallConstructionScene.tick(server,ledger);
            HallGallery.tick(server,ledger);
        });
        HallRestoration.install();
        ServerTickEvents.END_SERVER_TICK.register(HallService::refreshPreviews);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (OPEN.isEmpty() || server.getTickCount() % 10 != 0) return;
            var ledger = HallProjects.get(server);
            for (var id : List.copyOf(OPEN.keySet())) {
                var actor = server.getPlayerList().getPlayer(id);
                var job = ledger.project(OPEN.get(id).project());
                if (actor == null || !eligible(actor) || job == null || !job.current() || !job.owner.equals(id)
                        || job.mode == Mode.CANCELED || job.mode == Mode.ARCHIVED
                        || job.cratePositions().stream().noneMatch(pos -> near(actor,pos,7))) {
                    OPEN.remove(id);
                    continue;
                }
                sendConstruction(actor, job, false);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> {
            OPEN.remove(handler.player.getUUID());
            CANCEL_PROMPTS.remove(handler.player.getUUID());
            SELECTIONS.remove(handler.player.getUUID());
            MATERIAL_COOLDOWNS.remove(handler.player.getUUID());
        }));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            OPEN.clear();
            CANCEL_PROMPTS.clear();
            SELECTIONS.clear();
            MATERIAL_COOLDOWNS.clear();
        });
    }

    public static List<Topic> topics(ServerPlayer actor, PlayerQuestData data, Role role, UUID village) {
        if (!eligible(actor)) return List.of();
        boolean trusted = PhaseBAdventure.trusted(data, village);
        if (role == Role.NELA && trusted && !data.hasTradeRouteFlag(HEARD))
            return List.of(new Topic("hall_tradition", text("tradition")));
        if (role != Role.BERA) return List.of();
        var topics = new ArrayList<Topic>();
        if (HallProjects.get(actor.level().getServer()).projects().stream().anyMatch(p ->
                p.owner.equals(actor.getUUID()) && p.mode == Mode.COMPLETE && p.current() && !p.blessed))
            topics.add(new Topic("hall_bless", text("bless")));
        if (trusted && data.hasTradeRouteFlag(HEARD)) topics.add(new Topic("hall_plan", text("plans")));
        return topics;
    }

    public static boolean discuss(ServerPlayer actor, PlayerQuestData data, Role role, UUID village, String topic) {
        if (topics(actor, data, role, village).stream().noneMatch(option -> option.id().equals(topic))) return false;
        var ledger = HallProjects.get(actor.level().getServer());
        if (topic.equals("hall_tradition")) {
            data.setTradeRouteFlag(HEARD, true);
            QuestState.get(actor.level().getServer()).setDirty();
            actor.sendSystemMessage(text("nela_intro"));
        } else if (topic.equals("hall_bless")) {
            for (var p : ledger.projects()) {
                if (!p.owner.equals(actor.getUUID()) || p.mode != Mode.COMPLETE || !p.current() || p.blessed) continue;
                p.blessed = true;
            }
            ledger.setDirty();
            HallGallery.updateStone(actor.level(), actor.getUUID());
            actor.sendSystemMessage(text("blessed"));
        } else {
            if (!grantBlueprint(actor, data)) return say(actor, "free_slot") != 0;
            actor.sendSystemMessage(text("bera_intro"));
            menu(actor);
        }
        return true;
    }

    private static boolean grantBlueprint(ServerPlayer actor, PlayerQuestData data) {
        if (de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(actor)) {
            actor.sendSystemMessage(Component.translatable("reward.village-quest.delivery_held"),false);
            return false;
        }
        boolean held = false;
        for (int slot = 0; slot < actor.getInventory().getContainerSize() && !held; slot++)
            held = bound(actor, actor.getInventory().getItem(slot));
        if (!held && !bound(actor, actor.getOffhandItem())) {
            var blueprint = new ItemStack(ModItems.HALL_BLUEPRINT);
            CustomData.update(DataComponents.CUSTOM_DATA, blueprint, tag -> tag.putString(OWNER, actor.getUUID().toString()));
            boolean pending=de.quest.reward.VanillaRewardService.queuedItems(actor.level(),actor)
                    .stream().anyMatch(stack -> bound(actor,stack));
            if (!pending) {
                if (actor.getInventory().getFreeSlot()<0
                        || !de.quest.reward.VanillaRewardService.queueItems(actor.level(),actor,List.of(blueprint))) return false;
                de.quest.reward.VanillaRewardService.scheduleDelivery(actor);
            }
        }
        data.setTradeRouteFlag(PLAN, true);
        QuestState.get(actor.level().getServer()).setDirty();
        return true;
    }

    private static PlayerQuestData data(ServerPlayer actor) {
        return QuestState.get(actor.level().getServer()).getPlayerData(actor.getUUID());
    }

    static boolean eligible(ServerPlayer actor) {
        return StoryRewardService.canAct(actor) && actor.level() == actor.level().getServer().overworld();
    }

    private static boolean bound(ServerPlayer owner, ItemStack stack) {
        return stack.is(ModItems.HALL_BLUEPRINT) && owner.getUUID().toString().equals(
                stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getStringOr(OWNER, ""));
    }

    static boolean hasBlueprint(ServerPlayer actor, ItemStack held) {
        return data(actor).hasTradeRouteFlag(PLAN) && (held == null || bound(actor, held));
    }

    static boolean known(ServerPlayer actor, HallProjects ledger, HallPlan.Kind kind) {
        var data = data(actor);
        if (!data.hasTradeRouteFlag(PLAN)) return false;
        if (kind == HallPlan.Kind.GREAT_HALL) return true;
        var main = ledger.owned(actor.getUUID(), HallPlan.Kind.GREAT_HALL);
        if (main == null || !main.blessed || main.mode != Mode.COMPLETE) return false;
        return wingEvidence(data, kind);
    }

    private static boolean wingEvidence(PlayerQuestData data, HallPlan.Kind kind) {
        return switch (kind) {
            case RELICS -> FerryRuneAdventure.earnedTreasure(data);
            case MASTERS -> StoryRewardService.entitled(data, StoryReward.MASTER_BUILDER_HAMMER)
                    || StoryRewardService.entitled(data, StoryReward.RECEPTION_BELL)
                    || StoryRewardService.entitled(data, StoryReward.TRADER_BOOK);
            case KINGS -> StoryRewardService.entitled(data, StoryReward.FOUNDING_CHARTER);
            case STORIES -> PersonalResetReceipts.has(data, "raphael.melody")
                    || StoryRewardService.entitled(data, StoryReward.FRAMED_RUIN_DRAWING);
            case GUILD -> GuildTownProgress.finaleClaimed(data) || java.util.Arrays.stream(GuildTownStory.values())
                    .anyMatch(story -> PersonalResetReceipts.has(data, "town.story_memory_" + story.key()));
            case GREAT_HALL -> true;
        };
    }

    private static Component requirements(ServerPlayer actor, HallProjects ledger, HallPlan.Kind kind) {
        var data = data(actor);
        var result = Component.literal(hasBlueprint(actor, null) ? "✓ " : "○ ").append(text("requirements.short.plan"));
        if (kind == HallPlan.Kind.GREAT_HALL) return result;
        var main = ledger.owned(actor.getUUID(), HallPlan.Kind.GREAT_HALL);
        boolean dedicated = main != null && main.blessed && main.mode == Mode.COMPLETE;
        result.append("\n").append(dedicated ? "✓ " : "○ ").append(text("requirements.short.dedicated")).append("\n");
        return result.append(wingEvidence(data, kind) ? "✓ " : "○ ")
                .append(kind == HallPlan.Kind.GUILD ? de.quest.quest.JourneyView.text("require.hall_guild")
                        : text("requirements." + kind.id()));
    }

    public static int menu(ServerPlayer actor) {
        if (!eligible(actor) || !hasBlueprint(actor, null)) return say(actor, "find_nela");
        StoryRewardService.capture(actor, false);
        var ledger = HallProjects.get(actor.level().getServer());
        if (!ledger.readable()) return say(actor, "saved_blocked");
        var rows = new ArrayList<HallPayload.Row>();
        var cards = new ArrayList<HallPayload.ProjectCard>();
        for (var kind : HallPlan.Kind.values()) {
            var project = ledger.owned(actor.getUUID(), kind);
            var actions = new ArrayList<HallPayload.Row>();
            if (project == null) {
                boolean unlocked = known(actor,ledger,kind);
                var condition = requirements(actor, ledger, kind);
                if (unlocked) actions.add(row(name(kind), "select", "select "+kind.id()));
                else rows.add(readOnly(text("locked", name(kind), text("unlock." + kind.id()))));
                rows.addAll(actions);
                cards.add(new HallPayload.ProjectCard(kind,HallPlan.get(kind).version(),unlocked
                        ? HallPayload.ProjectState.AVAILABLE : HallPayload.ProjectState.LOCKED,0,condition,actions));
                continue;
            }
            actions.add(row(text("site_at", name(kind), project.crate().toShortString()), "site", "site " + project.id));
            var buildingCondition=HallRestoration.condition(actor.level().getServer().overworld(),project);
            if (project.mode == Mode.COMPLETE) {
                String denied=HallRestoration.restriction(actor,project,buildingCondition);
                actions.add(new HallPayload.Row(denied.isEmpty()?Component.empty():text("restoration."+denied),
                        text("action.restoration"),"restoration "+project.id));
                if (kind==HallPlan.Kind.GREAT_HALL && known(actor,ledger,kind)) actions.add(row(name(kind),"move","move "+kind.id()));
            }
            rows.addAll(actions);
            var plan = project.plan();
            int phase = project.done < plan.work().size() ? plan.work().get(project.done).phase() : -1;
            int required = phase < 0 ? 0 : plan.cost(phase).values().stream().mapToInt(Integer::intValue).sum();
            int supplied = phase < 0 ? 0 : plan.cost(phase).keySet().stream()
                    .mapToInt(item -> project.delivered(phase, item)).sum();
            cards.add(new HallPayload.ProjectCard(kind,project.version,project.mode == Mode.COMPLETE
                    ? HallPayload.ProjectState.COMPLETE : HallPayload.ProjectState.BUILDING,project.done,
                    text("build."+project.mode.name().toLowerCase(Locale.ROOT)),actions,
                    Optional.of(project.mode==Mode.COMPLETE?project.origin:project.crate()),
                    buildingCondition,
                    phase < 0 ? Optional.empty() : Optional.of(new HallPayload.Funding(phase, supplied, required))));
        }
        int firstExtra=rows.size();
        var selection = SELECTIONS.get(actor.getUUID());
        if (selection != null && selection.kind() != HallPlan.Kind.GREAT_HALL) {
            var main = ledger.owned(actor.getUUID(), HallPlan.Kind.GREAT_HALL);
            var exits = main!=null?HallExpansionPlanner.sockets(main):List.of("east","west","rear");
            for (var side : exits) rows.add(row(text("join." + side), "snap", "attach " + side));
        }
        if (selection != null && selection.at() != null) {
            rows.add(row(text("placement.resume"), "open", "resume"));
            rows.add(row(text("placement.cancel_draft"), "discard_draft", "clear"));
        }
        rows.add(row(text("collection_title"), "open", "collection"));
        rows.add(row(text(HallGallery.get(actor.level().getServer()).isPublic(actor.getUUID())
                ? "projects.visitors_open" : "projects.visitors_closed"), "toggle", "public"));
        for (var project : ledger.projects()) {
            if (project.owner.equals(actor.getUUID()) && project.mode == Mode.CANCELED && !project.refund.isEmpty() && rows.size() < 60)
                rows.add(row(text("refund_at", project.crate().toShortString()), "site", "site " + project.id));
        }
        if (ServerPlayNetworking.canSend(actor,HallPayload.Projects.ID)) {
            OPEN.remove(actor.getUUID());
            ServerPlayNetworking.send(actor,new HallPayload.Projects(cards,List.copyOf(rows.subList(firstExtra,rows.size()))));
        } else show(actor, text("title"), text("plans_help"), rows);
        return 1;
    }

    public static void navigate(ServerPlayer actor, de.quest.network.UiNavigationPayload.Target target, String context, int sequence) {
        switch (target) {
            case WORKSHOP -> {
                if (!de.quest.quest.QuestBookHelper.isJournalOpen(actor.getUUID()) && !context.isEmpty()) return;
                menu(actor);
            }
            case HALL_PLAN -> {
                var kind = HallPlan.Kind.read(context);
                if (kind == null) return;
                if (HallProjects.get(actor.level().getServer()).owned(actor.getUUID(), kind) != null) menu(actor);
                else choose(actor, kind.id(), false);
            }
            case HALL_MOVE -> {
                if (HallPlan.Kind.GREAT_HALL.id().equals(context)) choose(actor, context, true);
            }
            case HALL_COLLECTION -> collection(actor);
            case HALL_RESTORATION -> restoration(actor, context);
            case HALL_DRAFT_RESUME -> resume(actor);
            case HALL_DRAFT_CLEAR -> clear(actor);
            case HALL_ATTACH -> attach(actor, context);
            case HALL_PLACEMENT_CONFIRM -> placementAction(actor, HallPayload.PlacementAction.Kind.CONFIRM);
            case HALL_EXPANSION, HALL_EXPANSION_CONFIRM -> {
                var args = context.split(" ", 3);
                if (args.length < 2) return;
                var kind = HallPlan.Kind.read(args[1]);
                if (kind == null) return;
                try {
                    expansionAction(actor, new HallPayload.ExpansionAction(UUID.fromString(args[0]), kind,
                            args.length == 3 ? args[2] : "",
                            target == de.quest.network.UiNavigationPayload.Target.HALL_EXPANSION_CONFIRM, sequence));
                } catch (IllegalArgumentException invalid) { return; }
            }
            case HALL_SITE_ACTION -> {
                var args = context.split(" ", 3);
                if (args.length < 2) return;
                switch (args[0]) {
                    case "site", "restore", "pause", "cancel", "cancel_confirm" ->
                            useSite(actor, args[1], args[0], null);
                    case "supply", "supply_all" -> {
                        var crate = OPEN.get(actor.getUUID());
                        if (crate != null && crate.project().toString().equals(args[1]))
                            useSite(actor, args[1], args[0], args.length == 3 ? args[2] : "");
                    }
                    case "refund" -> { if (args.length == 3) useSite(actor, args[1], args[0], args[2]); }
                    default -> { }
                }
            }
            case HALL_VISITORS -> {
                if (!eligible(actor) || !hasBlueprint(actor, null)) return;
                HallGallery.visibility(actor);
                menu(actor);
            }
            default -> { }
        }
    }

    private static int restoration(ServerPlayer actor, String id) {
        Project job;
        try { job = HallProjects.get(actor.level().getServer()).project(UUID.fromString(id)); }
        catch (IllegalArgumentException invalid) { return 0; }
        var condition=job==null?HallPayload.BuildingCondition.UNCHECKED:
                HallRestoration.condition(actor.level().getServer().overworld(),job);
        String denied=HallRestoration.restriction(actor,job,condition);
        if (!denied.isEmpty()) return say(actor,"restoration."+denied);
        HallRestoration.show(actor, job);
        return 1;
    }

    static void aim(ServerPlayer actor, BlockPos entrance) {
        if (!eligible(actor) || !hasBlueprint(actor, actor.getMainHandItem())) return;
        var selected = SELECTIONS.get(actor.getUUID());
        if (selected == null) {
            menu(actor);
            return;
        }
        if (selected.kind()==HallPlan.Kind.GREAT_HALL)
            preview(actor,new Selection(selected.kind(),selected.rotation(),entrance.immutable(),selected.moving()));
    }

    static void useBlueprint(ServerPlayer actor) {
        var selection = SELECTIONS.get(actor.getUUID());
        if (selection != null && selection.at() != null && selection.mode() == HallPayload.PreviewMode.INACTIVE
                && hasBlueprint(actor, actor.getMainHandItem())) resume(actor);
        else menu(actor);
    }

    private static Rotation turn(Rotation rotation) {
        return switch (rotation) {
            case NONE -> Rotation.CLOCKWISE_90;
            case CLOCKWISE_90 -> Rotation.CLOCKWISE_180;
            case CLOCKWISE_180 -> Rotation.COUNTERCLOCKWISE_90;
            case COUNTERCLOCKWISE_90 -> Rotation.NONE;
        };
    }

    private static int choose(ServerPlayer actor, String id, boolean moving) {
        if (!eligible(actor) || !hasBlueprint(actor, null)) return say(actor, "find_nela");
        var plan = HallPlan.Kind.read(id);
        var ledger = HallProjects.get(actor.level().getServer());
        if (plan == null || !ledger.readable() || !known(actor, ledger, plan)) return 0;
        var existing = ledger.owned(actor.getUUID(), plan);
        if (existing != null && (!moving || existing.mode != Mode.COMPLETE)) return useSite(actor, existing.id.toString(), "site", null);
        if (moving && existing == null) return 0;
        clear(actor);
        if (plan!=HallPlan.Kind.GREAT_HALL) return moving ? say(actor,"planner.already") : HallExpansionPlanner.open(actor,plan);
        SELECTIONS.put(actor.getUUID(), new Selection(plan, Rotation.NONE, null, moving));
        var hint = text(moving ? "aim_move" : "aim");
        if (ServerPlayNetworking.canSend(actor, HallPayload.Preview.ID)) actor.sendSystemMessage(hint, true);
        else actor.sendSystemMessage(hint);
        return 1;
    }

    private static int attach(ServerPlayer actor, String side) {
        var choice = SELECTIONS.get(actor.getUUID());
        if (!eligible(actor) || !hasBlueprint(actor, actor.getMainHandItem()) || choice == null || choice.kind() == HallPlan.Kind.GREAT_HALL) return 0;
        var main = HallProjects.get(actor.level().getServer()).owned(actor.getUUID(), HallPlan.Kind.GREAT_HALL);
        if (main == null || !main.current() || !main.blessed || main.mode != Mode.COMPLETE) return 0;
        var proposal=HallExpansionPlanner.proposal(main,choice.kind(),side);
        if (proposal==null) return 0;
        return preview(actor, new Selection(choice.kind(),proposal.rotation,proposal.origin,choice.moving(),
                main.id, side, null, HallPayload.PreviewMode.VISIBLE));
    }

    private static int preview(ServerPlayer actor, Selection choice) {
        if (!near(actor, choice.at(), CONFIRM_RANGE)) return say(actor, "near_blueprint");
        var ledger = HallProjects.get(actor.level().getServer());
        var obstruction = HallConstruction.survey(actor.level(), actor, ledger, proposal(actor, choice));
        return showPreview(actor, choice.withObstacle(obstruction));
    }

    private static int showPreview(ServerPlayer actor, Selection choice) {
        SELECTIONS.put(actor.getUUID(), choice);
        var status = previewStatus(choice);
        sendPreview(actor, choice, status);
        if (!ServerPlayNetworking.canSend(actor,HallPayload.Preview.ID)) actor.sendSystemMessage(status);
        return 1;
    }

    private static Component previewStatus(Selection choice) {
        var obstruction = choice.obstacle();
        return obstruction == null ? text("preview_ready")
                : text("site_error", text("site_error." + obstruction.reason()), obstruction.pos().toShortString());
    }

    public static boolean editingBlueprint(ServerPlayer player) {
        var choice = SELECTIONS.get(player.getUUID());
        return choice != null && choice.at() != null && choice.mode().editing() && eligible(player);
    }

    private static void refreshPreviews(MinecraftServer server) {
        // Stagger open previews across ticks and send only changes to their survey result.
        int tick = Math.floorMod(server.getTickCount(), 10);
        for (var it = SELECTIONS.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            var choice = entry.getValue();
            var actor = server.getPlayerList().getPlayer(entry.getKey());
            if (actor == null || !eligible(actor)) {
                it.remove();
                if (actor != null) sendPreview(actor, choice.withMode(HallPayload.PreviewMode.CLEARED), Component.empty());
                continue;
            }
            if (choice.at() == null || !choice.mode().editing() || !near(actor, choice.at(), SURVEY_RANGE)
                    || Math.floorMod(entry.getKey().hashCode(), 10) != tick
                    || !ServerPlayNetworking.canSend(actor, HallPayload.Preview.ID)) continue;
            var obstruction = HallConstruction.survey(actor.level(), actor, HallProjects.get(server), proposal(actor, choice));
            if (Objects.equals(choice.obstacle(), obstruction)) continue;
            var updated = choice.withObstacle(obstruction);
            entry.setValue(updated);
            sendPreview(actor, updated, previewStatus(updated));
        }
    }

    private static Project proposal(ServerPlayer actor, Selection choice) {
        var project = new Project(UUID.randomUUID(), actor.getUUID(), choice.kind(), HallPlan.get(choice.kind()).version(), choice.at(), choice.rotation());
        project.doubleCrate = true;
        project.mirrorCrate = mirrorChest(choice);
        project.parent = choice.parent();
        project.connection = choice.connection();
        return project;
    }

    public static void placementAction(ServerPlayer actor, HallPayload.PlacementAction.Kind action) {
        switch (action) {
            case ROTATE -> rotate(actor);
            case CONFIRM -> confirm(actor);
            case EXIT -> changeMode(actor, HallPayload.PreviewMode.INACTIVE);
            case CANCEL -> {
                if (editingBlueprint(actor)) clear(actor);
            }
            case TOGGLE_VISIBILITY -> {
                var selection = SELECTIONS.get(actor.getUUID());
                if (selection != null) changeMode(actor, selection.mode() == HallPayload.PreviewMode.HIDDEN
                        ? HallPayload.PreviewMode.VISIBLE : HallPayload.PreviewMode.HIDDEN);
            }
        }
    }

    private static void changeMode(ServerPlayer actor, HallPayload.PreviewMode mode) {
        if (!editingBlueprint(actor)) return;
        var selection = SELECTIONS.get(actor.getUUID()).withMode(mode);
        SELECTIONS.put(actor.getUUID(), selection);
        sendPreview(actor, selection, previewStatus(selection));
    }

    private static int resume(ServerPlayer actor) {
        var selection = SELECTIONS.get(actor.getUUID());
        if (!eligible(actor) || !hasBlueprint(actor, null) || selection == null || selection.at() == null) return 0;
        var updated = selection.withMode(HallPayload.PreviewMode.VISIBLE);
        if (near(actor, updated.at(), SURVEY_RANGE))
            updated = updated.withObstacle(HallConstruction.survey(actor.level(), actor,
                    HallProjects.get(actor.level().getServer()), proposal(actor, updated)));
        return showPreview(actor, updated);
    }

    private static int rotate(ServerPlayer actor) {
        var selection = SELECTIONS.get(actor.getUUID());
        if (!editingBlueprint(actor) || selection.mode() != HallPayload.PreviewMode.VISIBLE || selection.parent() != null
                || !hasBlueprint(actor, null)) return 0;
        var rotated = new Selection(selection.kind(), turn(selection.rotation()), selection.at(), selection.moving());
        var obstruction = near(actor, rotated.at(), SURVEY_RANGE) ? HallConstruction.survey(actor.level(), actor,
                HallProjects.get(actor.level().getServer()), proposal(actor, rotated)) : null;
        return showPreview(actor, rotated.withObstacle(obstruction));
    }

    private static int confirm(ServerPlayer actor) {
        if (!editingBlueprint(actor) || !hasBlueprint(actor, null)) return 0;
        var choice = SELECTIONS.get(actor.getUUID());
        if (choice.mode() != HallPayload.PreviewMode.VISIBLE) return 0;
        if (!near(actor, choice.at(), CONFIRM_RANGE)) return 0;
        var inventory = actor.getInventory();
        boolean ownsPlan = bound(actor, actor.getOffhandItem());
        for (int slot=0; !ownsPlan && slot<inventory.getContainerSize(); slot++)
            ownsPlan = bound(actor, inventory.getItem(slot));
        if (!ownsPlan) {
            actor.sendSystemMessage(text("find_nela"), true);
            return 0;
        }
        var ledger = HallProjects.get(actor.level().getServer());
        if (!ledger.readable() || !known(actor, ledger, choice.kind()) || !HallMaterials.reconcile(actor, ledger)) return say(actor, "saved_blocked");
        var prior = ledger.owned(actor.getUUID(), choice.kind());
        if (prior != null && (!choice.moving() || prior.mode != Mode.COMPLETE)) return say(actor, "already_building");
        var job = proposal(actor, choice);
        var obstruction = HallConstruction.survey(actor.level(), actor, ledger, job);
        if (obstruction != null) return showPreview(actor, choice.withObstacle(obstruction));
        if (prior != null) prior.mode = Mode.ARCHIVED;
        ledger.add(job);
        if (!HallMaterials.persistLedger(actor.level().getServer(), ledger)) return say(actor, "saved_blocked");
        var chestObstruction = HallConstruction.crate(actor.level(), actor, job);
        clear(actor);
        if (chestObstruction != null) {
            show(actor,name(job.kind),text("site_error",text("site_error."+chestObstruction.reason()),
                    chestObstruction.pos().toShortString()),List.of());
            return 0;
        }
        showConfirmed(actor,job);
        return 1;
    }

    private static void clear(ServerPlayer actor) {
        var choice = SELECTIONS.remove(actor.getUUID());
        if (choice != null) sendPreview(actor, choice.withMode(HallPayload.PreviewMode.CLEARED), Component.empty());
    }

    private static boolean mirrorChest(Selection choice) {
        return "west".equals(choice.connection()) || "east_choir".equals(choice.connection());
    }

    private static void sendPreview(ServerPlayer actor, Selection choice, Component status) {
        var obstacle = choice.obstacle();
        if (ServerPlayNetworking.canSend(actor, HallPayload.Preview.ID)) ServerPlayNetworking.send(actor,
                new HallPayload.Preview(choice.mode(), choice.kind(), choice.at() == null ? BlockPos.ZERO : choice.at(),
                        choice.rotation(), choice.parent() == null ? 0 : mirrorChest(choice) ? 3 : 1, status,
                        obstacle == null ? Optional.empty() : Optional.of(obstacle.pos())));
    }

    static void fixture(ServerPlayer actor, BlockPos pos, HallFixtureBlock.Fixture kind, ItemStack held) {
        if (!eligible(actor) || !near(actor, pos, Math.min(6, actor.blockInteractionRange() + .5))) return;
        var ledger = HallProjects.get(actor.level().getServer());
        if (kind == HallFixtureBlock.Fixture.CRATE) {
            var identity=HallCrateMarkers.identity(actor.level(),pos);
            if (identity.endsWith(":repair")) {
                var job=ledger.projects().stream().filter(site -> pos.equals(site.repairCrate)
                        && HallCrateMarkers.owns(actor.level(),pos,site.id,true)).findFirst().orElse(null);
                if (HallRestoration.accessible(actor,job)) HallRestoration.show(actor,job);
                else say(actor,"private");
                return;
            }
        }
        for (var job : ledger.projects()) {
            if (!job.current() || job.mode == Mode.ARCHIVED) continue;
            if (kind == HallFixtureBlock.Fixture.CRATE && job.cratePositions().contains(pos) && job.owner.equals(actor.getUUID())) {
                if (!HallMaterials.reconcile(actor, ledger)) {
                    say(actor, "saved_blocked");
                    return;
                }
                actor.level().playSound(null, pos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, .45f, 1f);
                showSite(actor, job);
                return;
            }
            if (kind == HallFixtureBlock.Fixture.CRATE || job.mode != Mode.COMPLETE || !job.bounds().contains(pos)) continue;
            if (kind == HallFixtureBlock.Fixture.STONE && job.kind == HallPlan.Kind.GREAT_HALL
                    && job.plan().memoryStone() != null && pos.equals(job.at(job.plan().memoryStone())))
                HallGallery.stone(actor, job, pos);
            if (kind == HallFixtureBlock.Fixture.PLINTH)
                HallGallery.use(actor, job, pos, held, actor.isShiftKeyDown() && held.isEmpty());
            return;
        }
        say(actor, "no_site");
    }

    private static void sendConstruction(ServerPlayer actor, Project job, boolean opening) {
        var plan = job.plan();
        var choices = materials(job);
        boolean chest = HallConstruction.hasChest(actor.level(), job);
        boolean manage = (job.mode == Mode.ACTIVE || job.mode == Mode.PAUSED) && chest
                && job.cratePositions().stream().allMatch(pos -> HallConstruction.allowed(actor.level(), actor, pos));
        var inventory = manage ? HallMaterials.available(actor, job) : java.util.Set.<Identifier>of();
        var phases = new ArrayList<HallPayload.Phase>();
        int start = 0;
        for (int phase = 0; phase < 4; phase++) {
            int end = plan.end(phase);
            var rows = new ArrayList<HallPayload.Material>();
            for (int index = 0; index < choices.size(); index++) {
                var item = choices.get(index);
                int need = plan.cost(phase).getOrDefault(item, 0);
                if (need > 0) rows.add(new HallPayload.Material(item, index, job.delivered(phase, item), need, inventory.contains(item)));
            }
            phases.add(new HallPayload.Phase(Math.clamp(job.done - start, 0, end - start), end - start, List.copyOf(rows)));
            start = end;
        }
        Component status = text("build." + job.mode.name().toLowerCase(Locale.ROOT));
        if (!chest && (job.mode == Mode.ACTIVE || job.mode == Mode.PAUSED)) status = text("restore_crate");
        else if (job.obstruction != null) status = text("obstruction", job.obstruction.toShortString());
        else if (job.mode == Mode.ACTIVE && job.done < plan.work().size())
            status = !HallConstruction.ready(actor.level(),job) ? text("site_chunk_pause")
                    : text(job.funded(plan.work().get(job.done).phase()) ? "build.building" : "build.waiting");
        var view = new HallPayload.Construction(job.id, job.kind, plan.version(), status, List.copyOf(phases),
                job.mode == Mode.PAUSED, manage, !chest && (job.mode == Mode.ACTIVE || job.mode == Mode.PAUSED), opening,
                job.mode == Mode.COMPLETE);
        if (!view.equals(OPEN.put(actor.getUUID(), view)) || opening) ServerPlayNetworking.send(actor, view);
    }

    private static int showSite(ServerPlayer actor, Project job) {
        if (!job.current()) return say(actor, "saved_blocked");
        if (job.mode != Mode.CANCELED && job.mode != Mode.COMPLETE && ServerPlayNetworking.canSend(actor, HallPayload.Construction.ID)) {
            sendConstruction(actor, job, true);
            return 1;
        }
        var plan = job.plan();
        var rows = new ArrayList<HallPayload.Row>();
        var base = job.id.toString();
        String mode = job.mode.name().toLowerCase(Locale.ROOT);
        int percent = HallConstruction.progressPercent(job.done, plan.work().size(), job.mode == Mode.COMPLETE);
        var status = text("site_status", text("build." + mode), percent);
        if (job.mode == Mode.ACTIVE || job.mode == Mode.PAUSED) {
            int phase = Math.min(3, job.done < plan.work().size() ? plan.work().get(job.done).phase() : 3);
            if (job.obstruction != null) status = text("obstruction", job.obstruction.toShortString());
            else if (job.mode == Mode.ACTIVE) status = !HallConstruction.ready(actor.level(), job)
                    ? text("site_chunk_pause") : text("site_status", text(job.funded(phase) ? "build.building" : "build.waiting"), percent);
            rows.add(readOnly(text("current_phase", text("section." + phase))));
            var materials = materials(job);
            int total = plan.costs().stream().flatMap(row -> row.values().stream()).mapToInt(Integer::intValue).sum();
            int funded = total - materials.stream().mapToInt(job::remaining).sum();
            rows.add(readOnly(text("funding", funded, total, 100 * funded / total)));
            for (int index = 0; index < materials.size(); index++) {
                var material = materials.get(index);
                int required = plan.cost(phase).getOrDefault(material, 0);
                int amount = job.remaining(material);
                if (amount == 0 && required == 0) continue;
                rows.add(row(text("material", HallMaterialBudget.name(material), job.delivered(phase, material), required, amount),
                        amount > 0 ? "supply" : "", amount > 0 ? "supply " + base + " " + index : ""));
            }
            rows.add(row(text("pause_help"), job.mode == Mode.PAUSED ? "resume" : "pause", "pause " + base));
            rows.add(row(text("cancel_help"), "cancel", "cancel " + base));
        } else if (job.mode == Mode.CANCELED || job.mode == Mode.COMPLETE) {
            if (job.mode == Mode.COMPLETE) rows.add(readOnly(text(job.blessed ? "visit_plinths" : "blessing_pending")));
            var materials = materials(job);
            for (int index = 0; index < materials.size(); index++) {
                var item = materials.get(index);
                int count = job.refund.getOrDefault(item, 0);
                if (count > 0) rows.add(row(text("refund", new ItemStack(BuiltInRegistries.ITEM.getValue(item)).getHoverName(), count),
                        "take", "refund " + base + " " + index));
            }
        }
        if ((job.mode == Mode.ACTIVE || job.mode == Mode.PAUSED) && !HallConstruction.hasChest(actor.level(), job))
            rows.add(row(text("restore_crate"), "restore", "restore " + base));
        rows.add(row(text("refresh_help"), "refresh", "site " + base));
        show(actor, ModBlocks.BUILDER_CRATE.getName().append(" · ").append(name(job.kind)), status, rows);
        return 1;
    }

    private static List<Identifier> materials(Project job) {
        var sorted = new TreeSet<Identifier>();
        job.plan().costs().forEach(cost -> sorted.addAll(cost.keySet()));
        sorted.addAll(job.refund.keySet());
        return List.copyOf(sorted);
    }

    private static int useSite(ServerPlayer actor, String id, String action, String requested) {
        if (!eligible(actor)) return 0;
        var ledger = HallProjects.get(actor.level().getServer());
        Project project;
        try { project = ledger.project(UUID.fromString(id)); }
        catch (IllegalArgumentException invalid) { return 0; }
        if (project == null || project.pendingCrate || !project.current() || !project.owner.equals(actor.getUUID()) || project.mode == Mode.ARCHIVED) return 0;
        if (action.equals("close_site")) {
            OPEN.computeIfPresent(actor.getUUID(), (key, view) -> view.project().equals(project.id) ? null : view);
            return 1;
        }
        if (project.cratePositions().stream().noneMatch(pos -> near(actor, pos, 7)))
            return say(actor, "near_crate", project.crate().toShortString());
        if (!HallMaterials.reconcile(actor, ledger)) return say(actor, "saved_blocked");
        if (action.equals("site")) {
            CANCEL_PROMPTS.remove(actor.getUUID());
            return showSite(actor, project);
        }
        if (action.equals("restore")) {
            if (project.mode != Mode.ACTIVE && project.mode != Mode.PAUSED) return 0;
            var obstruction = HallConstruction.crate(actor.level(), actor, project);
            if (obstruction != null) return say(actor, "site_error", text("site_error." + obstruction.reason()),
                    obstruction.pos().toShortString());
            return showSite(actor, project);
        }
        if (!action.equals("refund") && (!HallConstruction.hasChest(actor.level(), project)
                || project.cratePositions().stream().anyMatch(pos -> !HallConstruction.allowed(actor.level(), actor, pos))))
            return say(actor, "restore_crate");
        boolean building = project.mode == Mode.ACTIVE || project.mode == Mode.PAUSED;
        switch (action) {
            case "pause" -> {
                if (!building) return 0;
                project.mode = project.mode == Mode.ACTIVE ? Mode.PAUSED : Mode.ACTIVE;
                project.workClock.reset();
                project.lastWork = Long.MIN_VALUE;
                project.nextWork = 0;
                if (project.mode == Mode.ACTIVE) project.finishProbe = 0;
                if (!HallMaterials.persistLedger(actor.level().getServer(), ledger)) return say(actor, "saved_blocked");
            }
            case "cancel" -> {
                if (!building) return 0;
                CANCEL_PROMPTS.put(actor.getUUID(),new CancelPrompt(project.id,actor.level().getGameTime()+600));
                show(actor, name(project.kind), text("cancel_confirm"), List.of(
                        row(text("cancel_help"), "confirm", "cancel_confirm " + project.id),
                        row(text("continue_build"), "site", "site " + project.id)));
                return 1;
            }
            case "cancel_confirm" -> {
                var prompt=CANCEL_PROMPTS.remove(actor.getUUID());
                if (prompt==null || !prompt.project().equals(project.id) || prompt.until()<actor.level().getGameTime()) return 0;
                if (!building || !HallConstruction.cancel(actor, ledger, project)) return say(actor, "saved_blocked");
            }
            case "supply_all" -> {
                if (!building || !transferReady(actor)) return 0;
                int count = HallMaterials.deposit(actor, ledger, project, null);
                if (count < 0) return say(actor, "saved_blocked");
                if (count == 0) say(actor, "nothing_to_supply");
            }
            case "supply", "refund" -> {
                if (action.equals("supply") ? !building : project.mode != Mode.CANCELED && project.mode != Mode.COMPLETE) return 0;
                var choices = materials(project);
                int index;
                try { index = Integer.parseInt(requested); }
                catch (NumberFormatException invalid) { return 0; }
                if (index < 0 || index >= choices.size()) return 0;
                if (!transferReady(actor)) return 0;
                var material = choices.get(index);
                int count = action.equals("supply") ? HallMaterials.deposit(actor, ledger, project, material)
                        : HallMaterials.refund(actor, ledger, project, material);
                if (count < 0) return say(actor, "saved_blocked");
                if (count == 0) say(actor, action.equals("supply") ? "nothing_to_supply" : "free_slot");
                else say(actor, action.equals("supply") ? "supplied" : "returned", count,
                        new ItemStack(BuiltInRegistries.ITEM.getValue(material)).getHoverName());
            }
            default -> { return 0; }
        }
        return showSite(actor, project);
    }

    private static boolean transferReady(ServerPlayer actor) {
        long now = actor.level().getGameTime();
        if (now < MATERIAL_COOLDOWNS.getOrDefault(actor.getUUID(), 0L)) return false;
        MATERIAL_COOLDOWNS.put(actor.getUUID(), now + 6);
        return true;
    }

    static void showConfirmed(ServerPlayer actor,Project job) {
        show(actor,name(job.kind),text("site_confirmed",job.crate().toShortString()),List.of());
    }

    public static void expansionAction(ServerPlayer actor,HallPayload.ExpansionAction action) {
        HallExpansionPlanner.action(actor,action);
    }

    public static void restorationAction(ServerPlayer actor,HallPayload.RepairAction action) {
        HallRestoration.action(actor,action);
    }

    private static int repair(ServerPlayer actor) {
        if (!eligible(actor)) return 0;
        var ledger = HallProjects.get(actor.level().getServer());
        for (var project : ledger.projects()) {
            if (!project.owner.equals(actor.getUUID()) || project.mode != Mode.COMPLETE || !project.current()
                    || !project.origin.closerThan(actor.blockPosition(), 35)) continue;
            for (int index = 0; index < project.plan().work().size(); index++) {
                if (!HallConstruction.repairFixture(actor, project, index)) continue;
                HallGallery.updateStone(actor.level(), project.owner);
                return say(actor, "fixture_restored");
            }
        }
        return say(actor, "no_repair");
    }

    static Component collectionUnlock(ServerPlayer actor, HallProjects ledger, HallPlan.Kind kind) {
        var project = ledger.owned(actor.getUUID(), kind);
        var steps = requirements(actor, ledger, kind).copy();
        if (project != null && project.mode == Mode.COMPLETE && !project.blessed)
            return steps.append("\n○ ").append(text("blessing_pending"));
        if (known(actor, ledger, kind)) return steps.append("\n○ ").append(text("collection.finish_hall"));
        return steps;
    }

    static int collection(ServerPlayer actor) {
        if (!eligible(actor) || !hasBlueprint(actor, null)) return 0;
        var ledger = HallProjects.get(actor.level().getServer());
        if (ServerPlayNetworking.canSend(actor, HallPayload.Collection.ID)) {
            OPEN.remove(actor.getUUID());
            ServerPlayNetworking.send(actor, HallGallery.collection(actor, ledger));
            return 1;
        }
        var rows = HallGallery.summary(actor, ledger).stream().map(HallService::readOnly).toList();
        show(actor, text("collection_title"), text("collection_help").append(" ").append(text("collection_version")), rows);
        return 1;
    }

    static void showMemoryStone(ServerPlayer actor, Component status, List<Component> details) {
        show(actor, text("memory_stone_title"), status, details.stream().map(HallService::readOnly).toList());
    }

    private static HallPayload.Row row(Component label, String button, String command) {
        return new HallPayload.Row(label, button.isEmpty() ? Component.empty() : text("action." + button), command);
    }

    private static HallPayload.Row readOnly(Component text) { return row(text, "", ""); }

    private static void show(ServerPlayer actor, Component title, Component status, List<HallPayload.Row> rows) {
        OPEN.remove(actor.getUUID());
        if (ServerPlayNetworking.canSend(actor, HallPayload.Site.ID)) {
            ServerPlayNetworking.send(actor, new HallPayload.Site(title, status, rows));
            return;
        }
        actor.sendSystemMessage(title.copy().append(" ").append(status));
        for (var row : rows) actor.sendSystemMessage(row.label().copy().append(row.command().isEmpty() ? Component.empty() :
                Component.literal(" ").append(row.button().copy().withStyle(s -> s.withColor(0x7EBED2)
                        .withClickEvent(new ClickEvent.RunCommand("/vq hall " + row.command()))))));
    }

    private static boolean near(ServerPlayer actor, BlockPos pos, double reach) {
        return pos.distToCenterSqr(actor.getX(), actor.getY(), actor.getZ()) <= reach * reach && actor.level().hasChunkAt(pos);
    }

    private static int say(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(text(key, args));
        return 1;
    }

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        var root = literal("hall").executes(c -> menu(c.getSource().getPlayerOrException()))
                .then(literal("select").then(argument("kind", word()).executes(c -> choose(c.getSource().getPlayerOrException(), getString(c, "kind"), false))))
                .then(literal("move").then(argument("kind", word()).executes(c -> choose(c.getSource().getPlayerOrException(), getString(c, "kind"), true))))
                .then(literal("attach").then(argument("side", word()).executes(c -> attach(c.getSource().getPlayerOrException(), getString(c, "side")))))
                .then(literal("confirm").executes(c -> confirm(c.getSource().getPlayerOrException())))
                .then(literal("clear").executes(c -> { clear(c.getSource().getPlayerOrException()); return 1; }))
                .then(literal("resume").executes(c -> resume(c.getSource().getPlayerOrException())))
                .then(literal("rotate").executes(c -> rotate(c.getSource().getPlayerOrException())))
                .then(literal("restoration").then(argument("project",word()).executes(c ->
                        restoration(c.getSource().getPlayerOrException(), getString(c,"project")))))
                .then(literal("repair").executes(c -> repair(c.getSource().getPlayerOrException())))
                .then(literal("collection").executes(c -> collection(c.getSource().getPlayerOrException())))
                .then(literal("public").executes(c -> {
                    var actor = c.getSource().getPlayerOrException();
                    if (!eligible(actor) || !hasBlueprint(actor, null)) return 0;
                    HallGallery.visibility(actor);
                    return menu(actor);
                }));
        for (String action : List.of("site", "restore", "pause", "cancel", "cancel_confirm", "supply_all", "close_site"))
            root.then(literal(action).then(argument("project", word()).executes(c ->
                    useSite(c.getSource().getPlayerOrException(), getString(c, "project"), action, null))));
        for (String action : List.of("supply", "refund"))
            root.then(literal(action).then(argument("project", word()).then(argument("material", word()).executes(c ->
                    useSite(c.getSource().getPlayerOrException(), getString(c, "project"), action, getString(c, "material"))))));
        return root;
    }
}
