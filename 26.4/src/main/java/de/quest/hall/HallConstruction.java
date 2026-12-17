package de.quest.hall;

import de.quest.hall.HallProjects.Mode;
import de.quest.hall.HallProjects.Project;
import de.quest.registry.ModBlocks;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;

/** Bounded construction on loaded chunks. A position and its checkpoint are serialized together. */
final class HallConstruction {
    private static AttachmentType<CompoundTag> workAttachment;
    private static final int WORK_PER_TICK = 6;
    private static final int SCAN_PER_VISIT = 64;
    private static final int CATCH_UP_PER_PROJECT = 3;
    private static final int WRITE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final class Claims {
        static final boolean EXTERNAL = FabricLoader.getInstance().getAllMods().stream().anyMatch(mod -> {
            String id = mod.getMetadata().getId();
            return id.contains("claim") || id.equals("flan") || id.equals("goml") || id.equals("ftbchunks")
                    || id.equals("griefdefender") || id.equals("worldguard");
        });
    }

    private HallConstruction() {}

    static void install() {
        ConstructionSnow.install();
        HallCrateMarkers.install();
        workAttachment = AttachmentRegistry.create(Identifier.parse("village-quest:hall_work"),
                builder -> builder.persistent(CompoundTag.CODEC));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(HallConstruction::tick);
    }

    record Obstacle(String reason, BlockPos pos) {}

    enum CellAction { ACCEPT, PLACE, BLOCKED }

    static CellAction cellAction(BlockState expected, BlockState actual, boolean vacant, boolean supported,
                                 boolean clearOfEntities, boolean permitted) {
        if (!permitted) return CellAction.BLOCKED;
        if (actual.equals(expected)) return CellAction.ACCEPT;
        return vacant && supported && clearOfEntities ? CellAction.PLACE : CellAction.BLOCKED;
    }

    static boolean canRecreate(boolean hasReceipt,boolean billable) {
        return !hasReceipt || !billable;
    }

    static int progressPercent(int built, int total, boolean complete) {
        return complete ? 100 : Math.clamp(100 * built / Math.max(1, total), 0, 99);
    }

    static boolean allowed(ServerLevel level, ServerPlayer player, BlockPos pos) {
        if (Claims.EXTERNAL || level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        if (player != null) return level.mayInteract(player, pos);
        if (!(level.getServer() instanceof net.minecraft.server.dedicated.DedicatedServer dedicated)
                || dedicated.getPlayerList().getOps().isEmpty() || dedicated.spawnProtectionRadius() <= 0) return true;
        var spawn = level.getRespawnData();
        return level.dimension() != spawn.dimension() || Math.max(Math.abs(pos.getX() - spawn.pos().getX()),
                Math.abs(pos.getZ() - spawn.pos().getZ())) > dedicated.spawnProtectionRadius();
    }

    static Obstacle survey(ServerLevel level, ServerPlayer player, HallProjects ledger, Project proposal) {
        var bounds = proposal.bounds();
        if (proposal.parent != null) {
            var parent = ledger.project(proposal.parent);
            if (parent == null || !parent.owner.equals(proposal.owner) || parent.kind != HallPlan.Kind.GREAT_HALL
                    || parent.mode != Mode.COMPLETE || !parent.current() || !parent.blessed)
                return new Obstacle("entrance", proposal.origin);
        }
        var chest = proposal.cratePositions();
        for (var job : ledger.projects()) {
            if (job.mode == Mode.ARCHIVED || job.mode == Mode.CANCELED && job.refund.isEmpty() || !job.current()) continue;
            var existingBounds = job.bounds();
            var existingChest = job.cratePositions();
            if (bounds.overlaps(existingBounds) || existingChest.stream().anyMatch(bounds::contains)
                    || chest.stream().anyMatch(pos -> existingBounds.contains(pos) || existingChest.contains(pos))) {
                return new Obstacle("overlap", job.origin);
            }
        }
        for (var pos : chest) {
            var checked = chestSpace(level, player, proposal, pos);
            if (checked != null) return checked;
        }
        for (var cursor : BlockPos.betweenClosed(bounds.min(), bounds.max())) {
            var checked = clear(level, player, proposal, cursor, "occupied");
            if (checked != null) return checked;
        }
        for (var work : proposal.plan().work()) {
            if (work.phase() != 0) break;
            var under = proposal.at(work.pos()).below();
            if (!supported(level, under)) return new Obstacle("foundation", under.immutable());
        }
        var approach = HallPlan.approach(proposal.origin, proposal.rotation);
        if (!supported(level, approach.below(2))) return new Obstacle("foundation", approach.below(2));
        var checked = clear(level, player, proposal, approach, "entrance");
        return checked != null ? checked : clear(level, player, proposal, approach.above(), "entrance");
    }

    private static Obstacle clear(ServerLevel level, ServerPlayer player, Project job, BlockPos pos, String occupiedReason) {
        if (!allowed(level, player, pos)) return new Obstacle("rights", pos.immutable());
        if (!level.hasChunkAt(pos)) return new Obstacle("unloaded", pos.immutable());
        var state = level.getBlockState(pos);
        if (!vacant(level, pos, state)) return new Obstacle(occupiedReason, pos.immutable());
        var other = plantPartner(level, pos, state);
        if (other != null && !(authorizedPlantCell(level, player, job, other)
                || occupiedReason.equals("entrance") && entranceClearance(job, other)
                        && allowed(level, player, other) && vacant(level, other)))
            return new Obstacle(occupiedReason, other);
        return null;
    }

    private static boolean supported(ServerLevel level, BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) == null
                && level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
    }

    private static boolean vacant(ServerLevel level, BlockPos pos) {
        return vacant(level, pos, level.getBlockState(pos));
    }

    private static boolean vacant(ServerLevel level, BlockPos pos, BlockState state) {
        return clearable(state) && level.getBlockEntity(pos) == null
                && (!state.is(Blocks.SNOW) || !ConstructionSnow.placedByPlayer(level,pos));
    }

    static boolean clearable(BlockState state) {
        return state.getFluidState().isEmpty() && (state.isAir() || state.is(Blocks.SNOW)
                || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN) || state.is(Blocks.SHORT_DRY_GRASS)
                || state.is(Blocks.TALL_DRY_GRASS) || state.is(Blocks.DEAD_BUSH) || state.is(Blocks.BUSH)
                || state.is(Blocks.PINK_PETALS) || state.is(Blocks.WILDFLOWERS) || state.is(Blocks.LEAF_LITTER)
                || state.is(Blocks.TALL_GRASS) || state.is(Blocks.LARGE_FERN) || state.is(Blocks.SUNFLOWER)
                || state.is(Blocks.LILAC) || state.is(Blocks.ROSE_BUSH) || state.is(Blocks.PEONY)
                || state.getBlock() instanceof FlowerBlock
                   && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("minecraft"));
    }

    static boolean upperPlant(BlockState state) {
        return state.hasProperty(DoublePlantBlock.HALF) && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER;
    }

    private static BlockPos plantPartner(ServerLevel level, BlockPos pos, BlockState current) {
        if (!(current.getBlock() instanceof DoublePlantBlock)) return null;
        var adjacent = upperPlant(current) ? pos.below() : pos.above();
        if (level.isOutsideBuildHeight(adjacent) || !level.hasChunkAt(adjacent)) return null;
        var same = level.getBlockState(adjacent);
        return same.is(current.getBlock()) && upperPlant(same) != upperPlant(current) ? adjacent : null;
    }

    private static boolean entranceClearance(Project job, BlockPos pos) {
        var entry = HallPlan.approach(job.origin, job.rotation);
        return pos.equals(entry) || pos.equals(entry.above());
    }

    private static boolean authorizedPlantCell(ServerLevel level, ServerPlayer player, Project job, BlockPos pos) {
        return allowed(level, player, pos) && level.hasChunkAt(pos) && vacant(level, pos)
                && (job.bounds().contains(pos)
                    || job.cratePositions().stream().anyMatch(crate -> pos.equals(crate) || pos.equals(crate.above())));
    }

    static boolean placeBlock(ServerLevel level, ServerPlayer player, Project job, BlockPos pos, BlockState replacement) {
        var other = plantPartner(level, pos, level.getBlockState(pos));
        if (other != null && !authorizedPlantCell(level, player, job, other)) return false;
        if (!level.setBlock(pos, replacement, WRITE_FLAGS)) return false;
        if (replacement.getBlock() instanceof net.minecraft.world.level.block.WallBannerBlock
                && level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.BannerBlockEntity banner) {
            var patterns = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BANNER_PATTERN);
            var layers = new net.minecraft.world.level.block.entity.BannerPatternLayers.Builder()
                    .addIfRegistered(patterns, net.minecraft.world.level.block.entity.BannerPatterns.BORDER, net.minecraft.world.item.DyeColor.YELLOW)
                    .addIfRegistered(patterns, net.minecraft.world.level.block.entity.BannerPatterns.RHOMBUS_MIDDLE, net.minecraft.world.item.DyeColor.YELLOW)
                    .build();
            var stack = new net.minecraft.world.item.ItemStack(replacement.getBlock().asItem());
            stack.set(net.minecraft.core.component.DataComponents.BANNER_PATTERNS, layers);
            banner.applyComponentsFromItemStack(stack);
            banner.setChanged();
            level.sendBlockUpdated(pos, replacement, replacement, Block.UPDATE_CLIENTS);
        }
        // The construction flags skip shape updates, so clear only the other half of this plant.
        if (other != null) level.setBlock(other, Blocks.AIR.defaultBlockState(), WRITE_FLAGS);
        return true;
    }

    private static Obstacle chestSpace(ServerLevel level, ServerPlayer player, Project job, BlockPos pos) {
        var obstruction = clear(level, player, job, pos, "occupied");
        if (obstruction != null) return obstruction;
        if (!supported(level, pos.below())) return new Obstacle("foundation", pos.below());
        return level.getEntities((Entity) null, new AABB(pos), e -> !e.isSpectator()).isEmpty()
                ? null : new Obstacle("occupied", pos);
    }

    private static BlockState chestState(Project job, int index) {
        var state = ModBlocks.BUILDER_CRATE.defaultBlockState();
        if (!job.doubleCrate) return state;
        return state.setValue(HorizontalDirectionalBlock.FACING, job.rotation.rotate(Direction.NORTH))
                .setValue(ChestBlock.TYPE, index == 0 ? ChestType.LEFT : ChestType.RIGHT);
    }

    static boolean hasChest(ServerLevel level, Project job) {
        var positions = job.cratePositions();
        for (int index = 0; index < positions.size(); index++) {
            var pos = positions.get(index);
            if (!level.hasChunkAt(pos) || !level.getBlockState(pos).equals(chestState(job, index))) return false;
        }
        return true;
    }

    static Obstacle crate(ServerLevel level, ServerPlayer player, Project job) {
        var positions = job.cratePositions();
        for (int index = 0; index < positions.size(); index++) {
            var pos = positions.get(index);
            if (!allowed(level, player, pos)) return new Obstacle("rights", pos);
            if (!level.hasChunkAt(pos)) return new Obstacle("unloaded", pos);
            if (!level.getBlockState(pos).equals(chestState(job, index))) {
                var obstruction = chestSpace(level, player, job, pos);
                if (obstruction != null) return obstruction;
            }
        }
        for (int index = 0; index < positions.size(); index++) {
            var pos = positions.get(index);
            var expected = chestState(job, index);
            if (!level.getBlockState(pos).equals(expected)) {
                if (!placeBlock(level, player, job, pos, expected)) return new Obstacle("occupied", pos);
                HallCrateMarkers.claim(level,pos,job.id,false);
            }
        }
        return null;
    }

    static boolean repairFixture(ServerPlayer player, Project job, int index) {
        if (!job.current() || job.mode != Mode.COMPLETE) return false;
        var level = player.level();
        var step = job.plan().work().get(index);
        var pos = job.at(step.pos());
        if (!step.block().getNamespace().equals("village-quest") || !pos.closerThan(player.blockPosition(), 5)
                || !level.hasChunkAt(pos) || !allowed(level, player, pos) || !vacant(level, pos)
                || !recorded(level, job, index, pos)
                || !level.getEntities((Entity) null, new AABB(pos), e -> !e.isSpectator()).isEmpty()) return false;
        return placeBlock(level, player, job, pos, step.state(job.rotation));
    }

    static void tick(MinecraftServer server) {
        var level = server.overworld();
        var ledger = HallProjects.get(server);
        long now = level.getGameTime();
        var jobs = ledger.projects().stream()
                .filter(p -> p.mode == Mode.ACTIVE || p.crateCleanup || p.announcedPhases > p.notifiedPhases).toList();
        int workBudget = WORK_PER_TICK;
        boolean handledNotice = false;
        for (int visited = 0; visited < Math.min(jobs.size(), WORK_PER_TICK) && workBudget > 0; visited++) {
            var job = jobs.get(Math.floorMod(ledger.roundRobin++, jobs.size()));
            if (!job.current()) continue;
            var player = server.getPlayerList().getPlayer(job.owner);
            if (!handledNotice && player != null && job.announcedPhases > job.notifiedPhases) {
                notifyPhases(server, player, ledger, job);
                handledNotice = true;
            }
            if (job.pendingCrate) {
                rollbackExpansion(level,player,ledger,job);
                continue;
            }
            if (job.crateCleanup) retireCrate(level, player, ledger, job);
            if (job.mode != Mode.ACTIVE) continue;
            var plan = job.plan();
            int minutes = job.kind == HallPlan.Kind.GREAT_HALL ? 25 : 9;
            int interval = Math.max(3, (20 * 60 * minutes + plan.work().size() - 1) / plan.work().size());
            boolean ownerBlocked = de.quest.data.PersonalResetService.blocksActions(level, job.owner)
                    || de.quest.shrine.VillageIntroRequestService.blocksActions(level, job.owner)
                    || !de.quest.data.QuestState.get(server).getPlayerData(job.owner).storyLanesWritable();
            int ceiling = ownerBlocked || job.obstruction != null ? 0 : interval * job.fundedRun();
            if (job.workClock.observe(now, ceiling)) ledger.setDirty();
            if (ownerBlocked || !ready(level, job)) {
                job.lastWork = Long.MIN_VALUE;
                continue;
            }
            if (now < job.nextWork) continue;
            if (!job.recovered) {
                recover(level, job);
                ledger.setDirty();
                workBudget--;
                continue;
            }
            if (job.done == plan.work().size()) {
                finish(level, player, ledger, job);
                workBudget--;
                continue;
            }
            for (int i = 0; i < CATCH_UP_PER_PROJECT && workBudget > 0; i++) {
                if (job.fundedRun() <= 0 || (job.obstruction == null && job.workClock.credit < interval)) break;
                workBudget--;
                if (!place(level, player, ledger, job)) break;
                job.workClock.credit = Math.max(0, job.workClock.credit - interval);
                ledger.setDirty();
            }
        }
    }

    static boolean ready(ServerLevel level, Project job) {
        var bounds = job.bounds();
        for (int x = bounds.min().getX() >> 4; x <= bounds.max().getX() >> 4; x++)
            for (int z = bounds.min().getZ() >> 4; z <= bounds.max().getZ() >> 4; z++)
                if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    private static void recover(ServerLevel level, Project job) {
        var plan = job.plan();
        for (int steps = 0; steps < SCAN_PER_VISIT && job.probe < plan.work().size(); steps++) {
            int index = job.probe;
            var step = plan.work().get(index);
            if (!recorded(level, job, index, job.at(step.pos()))) {
                if (job.done != index) job.workClock.reset();
                job.done = index;
                job.recovered = true;
                return;
            }
            job.probe++;
        }
        if (job.probe == plan.work().size()) {
            if (job.done != job.probe) job.workClock.reset();
            job.done = job.probe;
            job.recovered = true;
        }
    }

    private static boolean place(ServerLevel level, ServerPlayer player, HallProjects ledger, Project job) {
        var plan = job.plan();
        var step = plan.work().get(job.done);
        var pos = job.at(step.pos());
        if (!reconcileCell(level, player, job, step, job.done, pos)) {
            obstruct(level, player, ledger, job, job.done, pos);
            return false;
        }
        job.done++;
        job.lastWork = level.getGameTime();
        job.obstruction = null;
        ledger.setDirty();
        if (job.done < plan.work().size() && plan.work().get(job.done).phase() != step.phase())
            job.announcedPhases = Math.max(job.announcedPhases, job.completedPhases());
        if (job.done % 8 == 0) {
            level.sendParticles(ParticleTypes.POOF, pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 3, .24, .22, .24, .015);
            SoundEvents.WOOD.placeSound().ifPresent(sound ->
                    level.playSound(null, pos, sound, SoundSource.BLOCKS, .35f, .8f));
        }
        return true;
    }

    static boolean reconcileCell(ServerLevel level, ServerPlayer player, Project job, HallPlan.Work step,
                                         int index, BlockPos pos) {
        if (!allowed(level, player, pos)) return false;
        var expected = step.state(job.rotation);
        var actual = level.getBlockState(pos);
        boolean hasReceipt = recorded(level, job, index, pos);
        if (actual.equals(expected)) {
            // Dedicated fixtures and block entities carry additional state that ordinary blocks lack.
            if (!hasReceipt && (step.material() == null || expected.hasBlockEntity())) return false;
            if (!hasReceipt) mark(level, job, index, pos);
            return true;
        }
        // A billable cell with a durable placement receipt might already have dropped loot.
        // Recreate only unspent work. An exact manually restored block satisfies the original receipt.
        if (!canRecreate(hasReceipt,step.material()!=null)) return false;
        boolean supported = (step.phase() != 0 || supported(level, pos.below())) && expected.canSurvive(level, pos);
        boolean clearOfEntities = level.getEntities((Entity) null, new AABB(pos), entity -> !entity.isSpectator()
                && !(entity instanceof de.quest.entity.KingdomNpcEntity worker && worker.isConstructionWorker())).isEmpty();
        if (cellAction(expected, actual, vacant(level, pos), supported, clearOfEntities, true) != CellAction.PLACE
                || !job.funded(step.phase()) || !placeBlock(level, player, job, pos, expected)
                || !level.getBlockState(pos).equals(expected)) return false;
        if (!hasReceipt) mark(level, job, index, pos);
        return true;
    }

    private static void finish(ServerLevel level, ServerPlayer player, HallProjects ledger, Project job) {
        var plan = job.plan();
        for (int scanned = 0; scanned < SCAN_PER_VISIT && job.finishProbe < plan.work().size(); scanned++, job.finishProbe++) {
            int index = job.finishProbe;
            var step = plan.work().get(index);
            var pos = job.at(step.pos());
            if (!reconcileCell(level, player, job, step, index, pos)) {
                // Start a new verification pass after resolving the obstruction.
                job.finishProbe = 0;
                obstruct(level, player, ledger, job, index, pos);
                return;
            }
            job.obstruction = null;
        }
        if (job.finishProbe < plan.work().size()) return;
        // A block scanned on a previous tick can be altered while the rest of the site is verified.
        for (int i=0;i<plan.work().size();i++) {
            var step=plan.work().get(i);
            var pos=job.at(step.pos());
            if (!level.getBlockState(pos).equals(step.state(job.rotation))) {
                job.finishProbe=0;
                obstruct(level,player,ledger,job,i,pos);
                return;
            }
        }
        job.refundable(plan.work().size()).forEach((item,count) -> job.refund.merge(item,count,Integer::sum));
        job.mode = Mode.COMPLETE;
        job.crateCleanup = true;
        job.workClock.reset();
        HallConstructionScene.remove(level.getServer(),job.id);
        job.obstruction = null;
        ledger.setDirty();
        job.announcedPhases = 4;
    }

    static void rollbackExpansion(ServerLevel level,ServerPlayer owner,HallProjects ledger,Project job) {
        if (!job.pendingCrate || job.cratePositions().stream().anyMatch(pos -> chunk(level,pos)==null)) return;
        for (var pos : job.cratePositions()) {
            if (!HallCrateMarkers.owns(level,pos,job.id,false) || !level.getBlockState(pos).is(ModBlocks.BUILDER_CRATE)) continue;
            if (!allowed(level,owner,pos) || !level.removeBlock(pos,false)) return;
        }
        level.getChunkSource().save(true);
        ledger.dropReservation(job);
        HallMaterials.persistLedger(level.getServer(),ledger);
    }

    private static void retireCrate(ServerLevel level, ServerPlayer owner, HallProjects ledger, Project job) {
        var positions = job.cratePositions();
        if (positions.stream().anyMatch(pos -> chunk(level,pos)==null)) return;
        var removable = positions.stream().filter(pos -> HallCrateMarkers.owns(level,pos,job.id,false)
                && level.getBlockState(pos).is(ModBlocks.BUILDER_CRATE) && level.getBlockEntity(pos)==null).toList();
        if (!removable.isEmpty()) {
            if (removable.stream().anyMatch(pos -> !allowed(level,owner,pos))
                    || !HallMaterials.persistLedger(level.getServer(),ledger)) return;
            for (var pos : removable) if (!level.removeBlock(pos,false)) return;
        }
        job.crateCleanup = false;
        ledger.setDirty();
    }

    private static void notifyPhases(MinecraftServer server, ServerPlayer player, HallProjects ledger, Project job) {
        if (job.notifiedPhases >= job.announcedPhases) return;
        int previous = job.notifiedPhases;
        job.notifiedPhases++;
        if (!HallMaterials.persistLedger(server, ledger)) {
            job.notifiedPhases = previous;
            return;
        }
        int count = job.notifiedPhases;
        boolean finished = count == 4;
        var notice = finished ? HallService.text("finished", HallService.name(job.kind))
                : HallService.text("phase_complete", HallService.text("section." + (count-1)), HallService.text("section." + count));
        player.sendSystemMessage(notice.copy().withStyle(finished ? net.minecraft.ChatFormatting.GOLD
                : net.minecraft.ChatFormatting.GREEN), false);
        if (de.quest.config.ClientPreferenceService.questProgressSounds(player)) {
            float volume = de.quest.config.ClientPreferenceService.questProgressSoundVolume(player);
            if (volume > 0) player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                    net.minecraft.core.Holder.direct(finished ? SoundEvents.PLAYER_LEVELUP : SoundEvents.EXPERIENCE_ORB_PICKUP),
                    SoundSource.PLAYERS, player.getX(),player.getY(),player.getZ(),
                    (finished ? .7f : .38f) * volume, finished ? .9f : 1.1f, player.level().getRandom().nextLong()));
        }
    }

    private static void obstruct(ServerLevel level, ServerPlayer player, HallProjects ledger, Project job, int index, BlockPos pos) {
        if (!pos.equals(job.obstruction)) {
            var step=job.plan().work().get(index);
            de.quest.VillageQuest.LOGGER.info("Hall construction held: kind={}, version={}, connection={}, rotation={}, phase={}, "
                            + "index={}, workCursor={}, local={}, world={}, expected={}, actual={}, receipt={}",
                    job.kind,job.version,job.connection,job.rotation,step.phase(),index,job.done,step.pos().toShortString(),
                    pos.toShortString(),step.state(job.rotation),level.getBlockState(pos),recorded(level,job,index,pos));
            if (player!=null) player.sendSystemMessage(HallService.text("obstruction",pos.toShortString()));
        }
        job.obstruction = pos;
        job.lastWork = Long.MIN_VALUE;
        job.workClock.reset();
        job.nextWork = level.getGameTime() + 40;
        ledger.setDirty();
    }

    static boolean cancel(ServerPlayer player, HallProjects ledger, Project job) {
        var level = player.level();
        if (!job.current() || !ready(level, job) || !HallMaterials.reconcile(player, ledger)) return false;
        level.getChunkSource().save(true);
        // Count every saved chunk receipt, including a prefix hole after independent chunk saves.
        job.refund.putAll(job.refundable(index -> {
            var pos = job.at(job.plan().work().get(index).pos());
            return recorded(level, job, index, pos);
        }));
        job.mode = Mode.CANCELED;
        HallConstructionScene.remove(level.getServer(),job.id);
        return HallMaterials.persistLedger(level.getServer(), ledger);
    }

    private static LevelChunk chunk(ServerLevel world, BlockPos pos) {
        return world.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
    }

    static boolean recorded(ServerLevel world, Project project, int index, BlockPos pos) {
        var host = chunk(world, pos);
        if (host == null) return false;
        var journal = ((AttachmentTarget) host).getAttached(workAttachment);
        if (journal == null) return false;
        return recorded(journal,project.id.toString(),index);
    }

    static boolean repairRecorded(ServerLevel world,Project project,int index,BlockPos pos) {
        var host=chunk(world,pos);
        if (host==null) return false;
        var journal=((AttachmentTarget)host).getAttached(workAttachment);
        return journal!=null && recorded(journal,repairKey(project),index);
    }

    private static String repairKey(Project project) { return project.id + ":repair:" + project.repairSequence; }

    private static boolean recorded(CompoundTag journal,String key,int index) {
        var bits = journal.getLongArray(key).orElse(null);
        int word = index >>> 6;
        return bits != null && word < bits.length && (bits[word] & (1L << (index & 63))) != 0;
    }

    private static void mark(ServerLevel world, Project project, int index, BlockPos pos) {
        mark(world,project.id.toString(),index,pos);
    }

    static void markRepair(ServerLevel world,Project project,int index,BlockPos pos) {
        mark(world,repairKey(project),index,pos);
    }

    private static void mark(ServerLevel world,String key,int index,BlockPos pos) {
        var host = chunk(world, pos);
        if (host == null) throw new IllegalStateException("Construction chunk unloaded during its server tick");
        var target = (AttachmentTarget) host;
        var prior = target.getAttached(workAttachment);
        var journal = prior == null ? new CompoundTag() : prior.copy();
        var bits = journal.getLongArray(key).orElseGet(() -> new long[0]);
        int word = index >>> 6;
        if (word >= bits.length) bits = java.util.Arrays.copyOf(bits, word + 1);
        bits[word] |= 1L << (index & 63);
        journal.putLongArray(key, bits);
        target.setAttached(workAttachment, journal);
        host.markUnsaved();
    }
}
