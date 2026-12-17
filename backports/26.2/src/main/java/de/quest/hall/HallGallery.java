package de.quest.hall;

import de.quest.data.PersonalResetReceipts;
import de.quest.data.QuestState;
import de.quest.hall.HallProjects.Mode;
import de.quest.hall.HallProjects.Project;
import de.quest.network.HallPayload;
import de.quest.registry.ModBlocks;
import de.quest.reward.StoryReward;
import de.quest.reward.StoryRewardService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Exhibition records have no connection to a dropped stack or a block's entity data. */
public final class HallGallery extends SavedData {
    public static final String COMPLETION_RECEIPT = "hall.collection.1";
    private static final int COLLECTION_VERSION = 1;
    private static final SavedDataType<HallGallery> TYPE = new SavedDataType<>(
            Identifier.parse("village-quest:hall_gallery"), HallGallery::new,
            CompoundTag.CODEC.xmap(HallGallery::new, HallGallery::write), DataFixTypes.LEVEL);

    private final CompoundTag entries;
    private final boolean readable;

    private HallGallery() {
        entries = new CompoundTag();
        entries.putInt("schema", 1);
        readable = true;
    }

    private HallGallery(CompoundTag entries) {
        this.entries = entries.copy();
        readable = entries.getIntOr("schema", 0) == 1;
    }

    private CompoundTag write() { return entries.copy(); }

    static HallGallery get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    private static void recordCompletion(ServerPlayer player) {
        if (!StoryRewardService.canAct(player)) return;
        var quests = QuestState.get(player.level().getServer());
        var data = quests.getPlayerData(player.getUUID());
        if (PersonalResetReceipts.has(data, COMPLETION_RECEIPT)) return;
        PersonalResetReceipts.record(data, COMPLETION_RECEIPT);
        quests.setDirty();
        StoryRewardService.awardAtTurnIn(player, StoryReward.HALL_STANDARD);
    }

    private CompoundTag document(UUID owner) { return entries.getCompoundOrEmpty(owner.toString()); }
    boolean isPublic(UUID owner) { return readable && document(owner).getBooleanOr("public", false); }
    private int highest(UUID owner) { return readable ? document(owner).getIntOr("highest", 0) : 0; }

    private void save(UUID owner, CompoundTag after) {
        entries.put(owner.toString(), after);
        setDirty();
    }

    static List<Component> summary(ServerPlayer player, HallProjects ledger) {
        var gallery = get(player.level().getServer());
        var owner = player.getUUID();
        var rows = new ArrayList<Component>();
        var displayed = gallery.document(owner).getCompoundOrEmpty("displayed");
        int count = countExhibits(displayed);
        rows.add(HallService.text("collection", count, HallExhibits.target().size()));
        int title = gallery.highest(owner);
        if (title > 0) rows.add(HallService.text("title." + title));
        for (var kind : HallPlan.Kind.values()) {
            var project = ledger.owned(owner, kind);
            var group = HallExhibits.wing(kind);
            int installed = Math.toIntExact(group.stream().filter(exhibit -> displayed.contains(exhibit.id())).count());
            rows.add(HallService.text(project == null || project.mode != Mode.COMPLETE || !project.blessed ? "not_open" : "wing_count",
                    HallService.name(kind), installed, group.size()));
        }
        return rows;
    }

    static HallPayload.Collection collection(ServerPlayer player, HallProjects ledger) {
        var gallery = get(player.level().getServer());
        var owner = player.getUUID();
        var saved = gallery.readable ? gallery.document(owner).getCompoundOrEmpty("displayed") : new CompoundTag();
        var wings = new ArrayList<HallPayload.CollectionWing>();
        for (var kind : HallPlan.Kind.values()) {
            var project = ledger.owned(owner, kind);
            boolean open = project != null && canView(gallery, player, project);
            var exhibits = HallExhibits.wing(kind);
            int installed = 0;
            var slots = new ArrayList<HallPayload.ExhibitSlot>();
            for (var exhibit : exhibits) {
                boolean displayed = saved.contains(exhibit.id());
                if (displayed) installed++;
                var model = displayed ? gallery.rendered(player.level(), owner, exhibit.id())
                        : exhibit.proof().preview(player, null);
                if (model.isEmpty()) {
                    slots.add(HallPayload.ExhibitSlot.unknown());
                    continue;
                }
                var clean = exhibitIcon(model);
                if (!open) {
                    slots.add(new HallPayload.ExhibitSlot(HallPayload.ExhibitStatus.LOCKED, clean,
                            Component.empty(), Component.empty()));
                    continue;
                }
                slots.add(new HallPayload.ExhibitSlot(
                        displayed ? HallPayload.ExhibitStatus.DISPLAYED : HallPayload.ExhibitStatus.EARNED, clean,
                        HallService.text("provenance." + exhibit.context(), clean.getHoverName()),
                        displayed ? Component.empty() : HallService.text("hint." + exhibit.context(), clean.getHoverName())));
            }
            var unlock = open ? Component.empty() : HallService.collectionUnlock(player, ledger, kind);
            wings.add(new HallPayload.CollectionWing(kind, open, installed, unlock, List.copyOf(slots)));
        }
        return new HallPayload.Collection(countExhibits(saved), HallExhibits.target().size(), gallery.highest(owner), List.copyOf(wings));
    }

    private static ItemStack exhibitIcon(ItemStack model) {
        var clean = new ItemStack(model.getItem());
        var banner = model.get(DataComponents.BANNER_PATTERNS);
        var name = model.get(DataComponents.CUSTOM_NAME);
        if (banner != null) clean.set(DataComponents.BANNER_PATTERNS, banner);
        if (name != null) clean.set(DataComponents.CUSTOM_NAME, name);
        return clean;
    }

    static void visibility(ServerPlayer player) {
        var gallery = get(player.level().getServer());
        if (!gallery.readable) return;
        var owner = player.getUUID();
        var after = gallery.document(owner).copy();
        boolean visible = !gallery.isPublic(owner);
        after.putBoolean("public", visible);
        gallery.save(owner, after);
        player.sendSystemMessage(HallService.text(visible ? "public_on" : "public_off"));
    }

    private static boolean canView(HallGallery gallery, ServerPlayer viewer, Project project) {
        return gallery.readable && project.current() && project.mode == Mode.COMPLETE && project.blessed
                && (viewer.getUUID().equals(project.owner) || gallery.isPublic(project.owner));
    }

    static void use(ServerPlayer actor, Project building, BlockPos pos, ItemStack held, boolean projection) {
        var world = actor.level();
        var gallery = get(world.getServer());
        if (!canView(gallery, actor, building)) {
            actor.sendSystemMessage(HallService.text("private"));
            return;
        }
        var exhibit = exhibit(building, pos);
        if (exhibit == null) return;
        var owner = building.owner;
        boolean self = owner.equals(actor.getUUID());
        var presented = gallery.rendered(world, owner, exhibit.id());
        if (!presented.isEmpty()) {
            actor.sendSystemMessage(HallService.text("provenance." + exhibit.context(), presented.getHoverName()));
            return;
        }
        if (!self) {
            actor.sendSystemMessage(HallService.text("missing", exhibit.title()));
            return;
        }
        StoryRewardService.capture(actor, false);
        var model = (projection || !held.isEmpty()) ? exhibit.proof().preview(actor, projection ? null : held) : ItemStack.EMPTY;
        if (model.isEmpty()) {
            actor.sendSystemMessage(HallService.text("hint." + exhibit.context(), exhibit.title()));
            return;
        }
        gallery.add(actor, building, pos, exhibit, model);
    }

    static void stone(ServerPlayer player, Project project, BlockPos pos) {
        var world = player.level();
        var ledger = HallProjects.get(world.getServer());
        var gallery = get(world.getServer());
        if (!canView(gallery, player, project)) {
            player.sendSystemMessage(HallService.text(project.blessed ? "private" : "blessing_pending"));
            return;
        }
        world.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .55f, .88f);
        if (project.owner.equals(player.getUUID())) {
            var exhibit = HallExhibits.wing(HallPlan.Kind.GREAT_HALL).getFirst();
            var model = exhibit.proof().preview(player, null);
            if (!gallery.document(project.owner).getCompoundOrEmpty("displayed").contains(exhibit.id()) && !model.isEmpty())
                gallery.add(player, project, pos, exhibit, model);
            if (ServerPlayNetworking.canSend(player, HallPayload.Collection.ID)) HallService.collection(player);
            else {
                int count = countExhibits(gallery.document(project.owner).getCompoundOrEmpty("displayed"));
                HallService.showMemoryStone(player, HallService.text("memory_stone_progress", percent(count, HallExhibits.target().size())),
                        summary(player, ledger));
            }
        } else {
            int attained = gallery.highest(project.owner);
            List<Component> details = attained > 0 ? List.of(HallService.text("title." + attained)) : List.of();
            HallService.showMemoryStone(player, HallService.text("public_hall"), details);
        }
    }

    private void add(ServerPlayer player, Project project, BlockPos position, HallExhibits.Exhibit exhibit, ItemStack model) {
        var world = player.level();
        var after = document(player.getUUID()).copy();
        var displayed = after.getCompoundOrEmpty("displayed").copy();
        if (displayed.contains(exhibit.id())) return;
        // The packet representation carries permitted visuals only and is never placed in any inventory.
        var clean = exhibitIcon(model);
        try {
            var nbt = ItemStack.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, world.registryAccess()), clean).getOrThrow();
            displayed.put(exhibit.id(), nbt);
        } catch (RuntimeException invalid) {
            return;
        }
        int count = countExhibits(displayed);
        int currentRank = rank(count, HallExhibits.target().size());
        int priorRank = highest(player.getUUID());
        after.put("displayed", displayed);
        after.putInt("highest", Math.max(priorRank, currentRank));
        after.putInt("collection", COLLECTION_VERSION);
        save(player.getUUID(), after);
        world.playSound(null, position, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .75f, 1.04f);
        world.sendParticles(ParticleTypes.GLOW, position.getX() + .5, position.getY() + .9, position.getZ() + .5, 15, .3, .3, .3, .025);
        player.sendSystemMessage(HallService.text("presented", clean.getHoverName()));
        if (currentRank > priorRank) {
            player.sendSystemMessage(HallService.text("title." + currentRank));
            updateStone(world, project.owner, currentRank);
            if (currentRank == 4) recordCompletion(player);
        }
    }

    private static int countExhibits(CompoundTag displayed) {
        return Math.toIntExact(HallExhibits.target().stream().filter(displayed::contains).count());
    }

    static int percent(int count, int target) { return target <= 0 ? 0 : (int) Math.clamp(100L * count / target, 0, 100); }

    static int rank(int count, int target) { return percent(count, target) / 25; }

    private ItemStack rendered(ServerLevel world, UUID owner, String id) {
        var stored = document(owner).getCompoundOrEmpty("displayed").get(id);
        if (stored == null) return ItemStack.EMPTY;
        return ItemStack.CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, world.registryAccess()), stored).result()
                .orElse(ItemStack.EMPTY);
    }

    private static HallExhibits.Exhibit exhibit(Project project, BlockPos position) {
        var group = HallExhibits.wing(project.kind);
        var positions = project.plan().exhibits();
        for (int i = 0; i < Math.min(group.size(), positions.size()); i++)
            if (position.equals(project.at(positions.get(i)))) return group.get(i);
        return null;
    }

    private static final java.util.Set<ServerPlayer> VIEWED_SCAFFOLDS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    static void tick(MinecraftServer server, HallProjects ledger) {
        if (server.getTickCount() % 20 != 0) return;
        var world = server.overworld();
        var gallery = get(server);
        var projects = ledger.projects();
        for (var viewer : world.players()) {
            // Reconcile if the gallery was saved before the player's permanent reward receipt.
            if (gallery.highest(viewer.getUUID()) >= 4) recordCompletion(viewer);
            boolean showFigures = ServerPlayNetworking.canSend(viewer, HallPayload.Figures.ID);
            boolean showStones = ServerPlayNetworking.canSend(viewer, HallPayload.MemoryStones.ID);
            if (!showFigures && !showStones) continue;
            var models = new ArrayList<HallPayload.Figure>();
            var scaffolds = new ArrayList<HallPayload.Scaffold>();
            var stones = new ArrayList<BlockPos>();
            var viewerPos = viewer.blockPosition();
            for (var project : projects) {
                if (!project.origin.closerThan(viewerPos, 66)) continue;
                if (showStones && stones.size() < HallPayload.MemoryStones.LIMIT && project.kind == HallPlan.Kind.GREAT_HALL
                        && project.current() && project.mode == Mode.COMPLETE && project.plan().memoryStone() != null) {
                    var pos = project.at(project.plan().memoryStone());
                    if (pos.closerThan(viewerPos, 34) && reconcileStone(world, pos, gallery.highest(project.owner)))
                        stones.add(pos);
                }
                if (!showFigures) continue;
                int remaining = HallPayload.Figures.MAX_SCAFFOLDS-scaffolds.size();
                if (remaining>0 && project.origin.closerThan(viewerPos,40))
                    HallConstructionScene.props(world,project).stream().limit(remaining).forEach(scaffolds::add);
                if (models.size() >= 84 || !project.origin.closerThan(viewerPos, 44) || !canView(gallery, viewer, project))
                    continue;
                var rows = HallExhibits.wing(project.kind);
                var points = project.plan().exhibits();
                for (int index = 0; index < Math.min(rows.size(), points.size()) && models.size() < 96; index++) {
                    var pos = project.at(points.get(index));
                    if (!pos.closerThan(viewerPos, 28) || !world.hasChunkAt(pos)
                            || !world.getBlockState(pos).is(ModBlocks.EXHIBIT_PLINTH)) continue;
                    var row = rows.get(index);
                    var shown = gallery.rendered(world, project.owner, row.id());
                    models.add(new HallPayload.Figure(pos, shown.isEmpty() ? row.silhouette() : shown, shown.isEmpty()));
                }
            }
            boolean propsChanged = scaffolds.isEmpty() ? VIEWED_SCAFFOLDS.remove(viewer) : VIEWED_SCAFFOLDS.add(viewer);
            if (showFigures && (propsChanged || !models.isEmpty() || !scaffolds.isEmpty()))
                ServerPlayNetworking.send(viewer, new HallPayload.Figures(models, scaffolds));
            if (!stones.isEmpty()) ServerPlayNetworking.send(viewer, new HallPayload.MemoryStones(stones));
        }
    }

    static void updateStone(ServerLevel world, UUID owner, int rank) {
        var great = HallProjects.get(world.getServer()).owned(owner, HallPlan.Kind.GREAT_HALL);
        if (great != null && great.current() && great.mode == Mode.COMPLETE && great.plan().memoryStone() != null)
            reconcileStone(world, great.at(great.plan().memoryStone()), rank);
    }

    private static boolean reconcileStone(ServerLevel world, BlockPos pos, int rank) {
        if (!world.hasChunkAt(pos)) return false;
        var state = world.getBlockState(pos);
        if (!state.is(ModBlocks.MEMORY_STONE)) return false;
        int safeRank = Math.clamp(rank, 0, 4);
        if (state.getValue(HallFixtureBlock.LIGHT) != safeRank)
            world.setBlock(pos, state.setValue(HallFixtureBlock.LIGHT, safeRank), Block.UPDATE_ALL);
        return true;
    }

    static void updateStone(ServerLevel world, UUID owner) { updateStone(world, owner, get(world.getServer()).highest(owner)); }
}
