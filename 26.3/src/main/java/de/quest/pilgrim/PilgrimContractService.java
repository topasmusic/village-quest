package de.quest.pilgrim;

import de.quest.reward.VanillaRewardService;
import de.quest.archive.GuildArchiveService;
import de.quest.archive.GuildArchiveService.ArchiveItem;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.economy.CurrencyService;
import de.quest.economy.ProsperityService;
import de.quest.economy.QuestExperienceService;
import de.quest.party.QuestPartyService;
import de.quest.quest.DifficultyObjectiveMode;
import de.quest.quest.DifficultyObjectiveState;
import de.quest.quest.QuestBookHelper;
import de.quest.quest.QuestTrackerService;
import de.quest.quest.daily.DailyQuestService;
import de.quest.quest.repeatable.RepeatableRewardTuning;
import de.quest.quest.repeatable.RepeatableTargetProfile;
import de.quest.quest.repeatable.RepeatableTargetTuning;
import de.quest.quest.special.SurveyorCompassQuestService;
import de.quest.quest.story.VillageProjectService;
import de.quest.quest.story.VillageProjectType;
import de.quest.reputation.ReputationService;
import de.quest.registry.ModItems;
import de.quest.util.Texts;
import de.quest.util.TimeUtil;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

public final class PilgrimContractService {
    public static final String ACTION_ENTRY_ID = "__pilgrim_contract__";

    private static final String FLAG_ADMIN_UNLOCK = "pilgrim_contract_admin_unlock";
    private static final String FLAG_READY = "pilgrim_contract_ready";
    private static final String FLAG_SUPPRESS_OFFER = "pilgrim_contract_suppress_offer";
    private static final String FLAG_COMPLETED_PREFIX = "pilgrim_contract_completed.";
    private static final String KEY_OBJECTIVE_MODE = "pilgrim_objective_mode";
    private static final String KEY_EXPEDITION_ENTERED = "pilgrim_expedition_entered";
    private static final String KEY_EXPEDITION_ORIGIN_SET = "pilgrim_expedition_origin_set";
    private static final String KEY_EXPEDITION_ORIGIN_X = "pilgrim_expedition_origin_x";
    private static final String KEY_EXPEDITION_ORIGIN_Z = "pilgrim_expedition_origin_z";
    private static final String KEY_EXPEDITION_LAST_SET = "pilgrim_expedition_last_set";
    private static final String KEY_EXPEDITION_LAST_X = "pilgrim_expedition_last_x";
    private static final String KEY_EXPEDITION_LAST_Z = "pilgrim_expedition_last_z";
    private static final String KEY_EXPEDITION_DISTANCE = "pilgrim_expedition_distance";
    private static final String KEY_EXPEDITION_CHECKPOINTS = "pilgrim_expedition_checkpoints";
    private static final String KEY_EXPEDITION_RETURNED = "pilgrim_expedition_returned";

    private static final String KEY_LANTERN_SKELETONS = "pilgrim_lantern_skeletons";
    private static final String KEY_SMOKE_CREEPERS = "pilgrim_smoke_creepers";
    private static final String KEY_TRACKS_ZOMBIES = "pilgrim_tracks_zombies";
    private static final String KEY_FANGS_SPIDERS = "pilgrim_fangs_spiders";
    private static final String KEY_ASH_BLAZES = "pilgrim_ash_blazes";
    private static final String KEY_ASH_WITHER_SKELETONS = "pilgrim_ash_wither_skeletons";
    private static final String KEY_BLACKSTONE_MAGMA_CUBES = "pilgrim_blackstone_magma_cubes";
    private static final String KEY_BLACKSTONE_GHASTS = "pilgrim_blackstone_ghasts";
    private static final String KEY_STILLNESS_ENDERMEN = "pilgrim_stillness_endermen";
    private static final String KEY_STILLNESS_SHULKERS = "pilgrim_stillness_shulkers";

    private static final int LANTERN_SKELETON_TARGET = 6;
    private static final int SMOKE_CREEPER_TARGET = 3;
    private static final int TRACKS_ZOMBIE_TARGET = 8;
    private static final int FANGS_SPIDER_TARGET = 6;
    private static final int ASH_BLAZE_TARGET = 4;
    private static final int ASH_WITHER_SKELETON_TARGET = 3;
    private static final int BLACKSTONE_MAGMA_CUBE_TARGET = 5;
    private static final int BLACKSTONE_GHAST_TARGET = 2;
    private static final int STILLNESS_ENDERMAN_TARGET = 6;
    private static final int STILLNESS_SHULKER_TARGET = 3;
    private static final Map<PilgrimContractType, PilgrimContractDefinition> DEFINITIONS = createDefinitions();
    private static final ThreadLocal<RepeatableTargetProfile> TARGET_PROFILE_CONTEXT = new ThreadLocal<>();

    private PilgrimContractService() {}

    public record PilgrimContractView(
            String contractId,
            Component title,
            Component status,
            List<Component> descriptionLines,
            List<Component> objectiveLines,
            List<Component> rewardLines,
            Component actionLabel,
            boolean actionEnabled,
            ItemStack previewStack
    ) {}

    public record PilgrimContractStatus(Component title, List<Component> lines) {}

    /** Read-only UI-tour sample from the production definition, without player state or a payout. */
    public static PilgrimContractView previewHedgerowContract() {
        var type = PilgrimContractType.FANGS_BY_THE_HEDGEROW;
        var definition = definition(type);
        var completion = definition.buildCompletion();
        return new PilgrimContractView(type.id(), definition.title(),
                Component.translatable("screen.village-quest.ui_tour.sample.available"),
                List.of(definition.offerParagraph1(), definition.offerParagraph2()),
                List.of(Component.translatable("quest.village-quest.pilgrim.contract." + type.id() + ".progress.1", 0, FANGS_SPIDER_TARGET)),
                List.of(Component.translatable("screen.village-quest.questmaster.reward.currency",
                                CurrencyService.formatBalance(completion.currencyReward())),
                        ReputationService.formatRewardLine(completion.reputationTrack(), completion.reputationAmount()),
                        QuestExperienceService.rewardLine(completion.levels(), 0, QuestExperienceService.RewardType.PILGRIM)),
                Component.translatable("screen.village-quest.ui_tour.sample.accept"), true, definition.previewStack());
    }

    private record PilgrimContractCompletion(
            Component title,
            Component completionLine1,
            Component completionLine2,
            Component completionLine3,
            long currencyReward,
            ReputationService.ReputationTrack reputationTrack,
            int reputationAmount,
            int levels,
            Component specialRewardLine,
            boolean unlocksCompassStructures
    ) {}

    @FunctionalInterface
    private interface KillMatcher {
        boolean matches(ServerLevel world, Entity entity);
    }

    private record KillObjective(String progressKey, int target, KillMatcher matcher) {}

    private interface PilgrimContractDefinition {
        Component title();

        Component offerParagraph1();

        Component offerParagraph2();

        List<Component> progressLines(ServerLevel world, ServerPlayer player);

        boolean isComplete(ServerLevel world, ServerPlayer player);

        PilgrimContractCompletion buildCompletion();

        ItemStack previewStack();

        default boolean consumeCompletionRequirements(ServerLevel world, ServerPlayer player) {
            return true;
        }

        default void onAccepted(ServerLevel world, ServerPlayer player) {}

        default void onEntityUse(ServerLevel world, ServerPlayer player, Entity entity, ItemStack stack) {}

        default void onVillagerTrade(ServerLevel world, ServerPlayer player, ItemStack stack) {}

        default void onAnimalLove(ServerLevel world, ServerPlayer player, Animal animal) {}

        default void onBeeNestInteract(ServerLevel world, ServerPlayer player, BlockState state, ItemStack stack) {}

        default void onFurnaceOutput(ServerLevel world, ServerPlayer player, ItemStack stack) {}

        default void onMonsterKill(ServerLevel world, ServerPlayer player, Entity killedEntity) {}

        default void onServerTick(ServerLevel world, ServerPlayer player) {}
    }

    public static List<PilgrimContractView> buildViews(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return List.of();
        }

        PlayerQuestData data = data(world, player.getUUID());
        PilgrimContractType activeType = activeType(data);
        if (activeType != null) {
            PilgrimContractDefinition definition = definition(activeType);
            if (definition == null) {
                return List.of();
            }
            boolean ready = definition.isComplete(world, player);
            return List.of(new PilgrimContractView(
                    activeType.id(),
                    definition.title(),
                    Component.translatable(
                            ready
                                    ? "screen.village-quest.pilgrim.contract.status.ready"
                                    : "screen.village-quest.pilgrim.contract.status.active"
                    ).withStyle(ready ? ChatFormatting.GOLD : ChatFormatting.GREEN),
                    descriptionLines(world, player, activeType),
                    definition.progressLines(world, player),
                    rewardLines(world, player.getUUID(), previewCompletion(world, player.getUUID(), activeType)),
                    Component.translatable(
                            ready
                                    ? "screen.village-quest.pilgrim.contract.action.claim"
                                    : "screen.village-quest.pilgrim.contract.action.in_progress"
                    ),
                    ready,
                    definition.previewStack()
            ));
        }

        List<PilgrimContractType> offeredTypes = ensureOfferedContracts(world, player);
        if (offeredTypes.isEmpty()) {
            return List.of();
        }

        List<PilgrimContractView> views = new ArrayList<>(offeredTypes.size());
        for (PilgrimContractType offeredType : offeredTypes) {
            PilgrimContractDefinition definition = definition(offeredType);
            if (definition == null) {
                continue;
            }
            views.add(new PilgrimContractView(
                    offeredType.id(),
                    definition.title(),
                    Component.translatable("screen.village-quest.pilgrim.contract.status.available").withStyle(ChatFormatting.YELLOW),
                    descriptionLines(world, player, offeredType),
                    definition.progressLines(world, player),
                    rewardLines(world, player.getUUID(), previewCompletion(world, player.getUUID(), offeredType)),
                    Component.translatable("screen.village-quest.pilgrim.contract.action.accept"),
                    true,
                    definition.previewStack()
            ));
        }
        return List.copyOf(views);
    }

    private static List<Component> descriptionLines(ServerLevel world, ServerPlayer player, PilgrimContractType type) {
        PlayerQuestData data = data(world, player.getUUID());
        boolean active = activeType(data) == type;
        DifficultyObjectiveMode mode = active ? objectiveMode(world, player.getUUID())
                : DifficultyObjectiveMode.forDifficulty(world.getDifficulty());
        if (!isCombatContract(type) || mode != DifficultyObjectiveMode.PEACEFUL) {
            var definition = definition(type);
            return List.of(definition.offerParagraph1(), definition.offerParagraph2());
        }
        var lines = new ArrayList<Component>();
        lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.offer",
                expeditionDimensionName(type), PilgrimExpeditionProgress.REQUIRED_DISTANCE).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.material",
                expeditionResourceAmount(type), Component.translatable(expeditionResource(type).getDescriptionId())).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.return"
                + (isOverworldContract(type) ? "_origin" : "")).withStyle(ChatFormatting.GRAY));
        var state = active ? readExpeditionState(world, player.getUUID()) : PilgrimExpeditionProgress.State.empty();
        if (state.originSet()) lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.origin",
                state.originX(),state.originZ()).withStyle(ChatFormatting.GRAY));
        if (type == PilgrimContractType.STILLNESS_BEYOND_THE_GATE && (!active || requiresNewEndCity(data, type)))
            lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.end_city").withStyle(ChatFormatting.GRAY));
        return List.copyOf(lines);
    }

    private static Component expeditionDimensionName(PilgrimContractType type) {
        return Component.translatable("quest.village-quest.tracker.dimension." + (expeditionDimension(type) == Level.NETHER
                ? "nether" : expeditionDimension(type) == Level.END ? "end" : "overworld"));
    }

    public static List<Component> activeDescriptionLines(ServerLevel world,ServerPlayer player) {
        var type=activeType(data(world,player.getUUID()));
        return type==null?List.of():descriptionLines(world,player,type);
    }

    public static PilgrimContractStatus openStatus(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return null;
        }
        PlayerQuestData data = data(world, playerId);
        PilgrimContractType activeType = activeType(data);
        if (activeType == null) {
            return null;
        }
        PilgrimContractDefinition definition = definition(activeType);
        if (definition == null) {
            return null;
        }
        ServerPlayer player = world.getServer().getPlayerList().getPlayer(playerId);
        if (player == null) {
            return null;
        }
        return new PilgrimContractStatus(definition.title(), definition.progressLines(world, player));
    }

    public static Component shortObjective(ServerLevel world, ServerPlayer player, List<Component> progress) {
        var type=activeType(data(world,player.getUUID()));
        if(type==null || type==PilgrimContractType.ROADMARKS_FOR_THE_COMPASS
                || objectiveMode(world,player.getUUID())!=DifficultyObjectiveMode.PEACEFUL)
            return de.quest.quest.QuestShortObjective.first(progress);
        var state=readExpeditionState(world,player.getUUID());
        return expeditionObjective(type,state,DailyQuestService.countInventoryItem(player,expeditionResource(type)),
                requiresNewEndCity(data(world,player.getUUID()),type) && !data(world,player.getUUID()).hasPilgrimFlag("reward.end_city_visited"));
    }

    static Component expeditionObjective(PilgrimContractType type,PilgrimExpeditionProgress.State state,int carried,boolean needsEndCity) {
        Component dimension=Component.translatable("quest.village-quest.tracker.dimension."+(expeditionDimension(type)==Level.NETHER
                ? "nether" : expeditionDimension(type)==Level.END ? "end" : "overworld"));
        if(!state.entered()) return Component.translatable("quest.village-quest.tracker.expedition_enter",dimension);
        if(state.maxDistance()<PilgrimExpeditionProgress.REQUIRED_DISTANCE)
            return Component.translatable("quest.village-quest.tracker.expedition_travel",state.maxDistance(),PilgrimExpeditionProgress.REQUIRED_DISTANCE);
        int required=expeditionResourceAmount(type);
        if(carried<required) return Component.translatable("quest.village-quest.tracker.friend_material",
                Component.translatable(expeditionResource(type).getDescriptionId()),carried,required);
        if(!state.returned()) return Component.translatable("quest.village-quest.tracker.expedition_return"+(expeditionDimension(type)==Level.OVERWORLD?"_origin":""));
        if(needsEndCity)
            return Component.translatable("quest.village-quest.tracker.end_city");
        return Component.translatable("quest.village-quest.tracker.meet_pilgrim");
    }

    public static Component title(PilgrimContractType type) {
        PilgrimContractDefinition definition = definition(type);
        return definition == null
                ? Component.translatable("screen.village-quest.pilgrim.contract.header")
                : definition.title();
    }

    public static Component previewProgressLine(ServerLevel world, UUID playerId, PilgrimContractType type) {
        if (world == null || playerId == null || type == null) {
            return Component.empty();
        }
        PilgrimContractDefinition definition = definition(type);
        ServerPlayer player = world.getServer().getPlayerList().getPlayer(playerId);
        if (definition == null || player == null) {
            return Component.empty();
        }
        List<Component> lines = definition.progressLines(world, player);
        return lines.isEmpty() ? Component.empty() : lines.getFirst();
    }

    public static boolean handleContractAction(ServerLevel world, ServerPlayer player, String contractId) {
        if (world == null || player == null) {
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        PilgrimContractType activeType = activeType(data);
        if (activeType != null) {
            PilgrimContractDefinition definition = definition(activeType);
            if (definition == null || !definition.isComplete(world, player)) {
                return false;
            }
            if (!definition.consumeCompletionRequirements(world, player)) {
                return false;
            }
            completeContract(world, player, activeType, withTargetProfile(data, activeType, definition::buildCompletion));
            return true;
        }

        PilgrimContractType offeredType = PilgrimContractType.fromId(contractId);
        if (offeredType == null || !ensureOfferedContracts(world, player).contains(offeredType)) {
            return false;
        }
        acceptContract(world, player, offeredType);
        return true;
    }

    public static void adminSetRumorUnlocked(ServerLevel world, ServerPlayer player, boolean enabled) {
        if (world == null || player == null) {
            return;
        }
        PlayerQuestData data = data(world, player.getUUID());
        data.setPilgrimFlag(FLAG_ADMIN_UNLOCK, enabled);
        if (activeType(data) == null) {
            data.setOfferedPilgrimContractId(null);
            data.setOfferedPilgrimTargetProfile(RepeatableTargetProfile.NORMAL);
            data.setOfferedPilgrimContractAltId(null);
            data.setOfferedPilgrimContractAltTargetProfile(RepeatableTargetProfile.NORMAL);
            data.setPilgrimOfferDay(PlayerQuestData.UNSET_DAY);
        }
        setDirty(world);
        refreshUi(world, player);
    }

    public static boolean rerollOffer(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return false;
        }
        PlayerQuestData data = data(world, player.getUUID());
        normalizeOfferState(data);
        if (activeType(data) != null || (data.hasPilgrimFlag(FLAG_SUPPRESS_OFFER) && !hasAdminUnlock(data))) {
            return false;
        }

        List<PilgrimContractType> eligible = eligibleContracts(world, player);
        if (eligible.isEmpty()) {
            return false;
        }

        List<PilgrimContractType> current = offeredTypes(data);
        List<PilgrimContractType> rolled = rollContracts(world, player, eligible, List.of());
        if (rolled.isEmpty()) {
            return false;
        }

        setOfferedContracts(data, rolled);
        data.setOfferedPilgrimTargetProfile(rollTargetProfile(world));
        data.setOfferedPilgrimContractAltTargetProfile(rolled.size() > 1 ? rollTargetProfile(world) : RepeatableTargetProfile.NORMAL);
        data.setPilgrimOfferDay(TimeUtil.currentDay());
        setDirty(world);
        refreshUi(world, player);
        return !current.equals(rolled);
    }

    public static void onServerTick(MinecraftServer server) {
        if (server == null) {
            return;
        }
        ServerLevel world = server.overworld();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PilgrimContractType type = activeType(data(world, player.getUUID()));
            if (type != null && isCombatContract(type)) {
                ensureObjectiveMode(world, player, type, true);
                PilgrimContractDefinition definition = definition(type);
                if (definition != null) {
                    definition.onServerTick((ServerLevel) player.level(), player);
                }
            }
            maybeUpdateReadyState(world, player);
        }
    }

    public static void onEntityUse(ServerLevel world, ServerPlayer player, Entity entity, ItemStack stack) {
        PilgrimContractDefinition definition = activeDefinition(world, player);
        if (definition != null) {
            definition.onEntityUse(world, player, entity, stack);
        }
    }

    public static void onVillagerTrade(ServerLevel world, ServerPlayer player, ItemStack stack) {
        PilgrimContractDefinition definition = activeDefinition(world, player);
        if (definition != null) {
            definition.onVillagerTrade(world, player, stack);
        }
    }

    public static void onAnimalLove(ServerLevel world, ServerPlayer player, Animal animal) {
        PilgrimContractDefinition definition = activeDefinition(world, player);
        if (definition != null) {
            definition.onAnimalLove(world, player, animal);
        }
    }

    public static void onBeeNestInteract(ServerLevel world, ServerPlayer player, BlockState state, ItemStack stack) {
        PilgrimContractDefinition definition = activeDefinition(world, player);
        if (definition != null) {
            definition.onBeeNestInteract(world, player, state, stack);
        }
    }

    public static void onFurnaceOutput(ServerLevel world, ServerPlayer player, ItemStack stack) {
        PilgrimContractDefinition definition = activeDefinition(world, player);
        if (definition != null) {
            definition.onFurnaceOutput(world, player, stack);
        }
    }

    public static void onMonsterKill(ServerLevel world, ServerPlayer player, Entity killedEntity) {
        PilgrimContractDefinition definition = activeDefinition(world, player);
        if (definition != null) {
            definition.onMonsterKill(world, player, killedEntity);
        }
    }

    private static PlayerQuestData data(ServerLevel world, UUID playerId) {
        return QuestState.get(world.getServer()).getPlayerData(playerId);
    }

    private static Map<PilgrimContractType, PilgrimContractDefinition> createDefinitions() {
        Map<PilgrimContractType, PilgrimContractDefinition> definitions = new EnumMap<>(PilgrimContractType.class);
        definitions.put(PilgrimContractType.ROADMARKS_FOR_THE_COMPASS, createCompassContract());
        definitions.put(PilgrimContractType.QUENCH_FOR_THE_HALL, createMonsterContract(
                PilgrimContractType.QUENCH_FOR_THE_HALL,
                ChatFormatting.GREEN,
                new ItemStack(Items.LANTERN),
                CurrencyService.CROWN,
                10,
                6,
                        new KillObjective(
                        KEY_LANTERN_SKELETONS,
                        LANTERN_SKELETON_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.OVERWORLD
                                && isNight(world)
                                && entity instanceof net.minecraft.world.entity.monster.skeleton.Skeleton
                                && !(entity instanceof net.minecraft.world.entity.monster.skeleton.WitherSkeleton)
                )
        ));
        definitions.put(PilgrimContractType.WOOL_BEFORE_RAIN, createMonsterContract(
                PilgrimContractType.WOOL_BEFORE_RAIN,
                ChatFormatting.GREEN,
                new ItemStack(Items.CREEPER_HEAD),
                CurrencyService.SILVERMARK * 8L,
                10,
                6,
                        new KillObjective(
                        KEY_SMOKE_CREEPERS,
                        SMOKE_CREEPER_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.OVERWORLD
                                && isNight(world)
                                && entity instanceof net.minecraft.world.entity.monster.Creeper
                )
        ));
        definitions.put(PilgrimContractType.TRACKS_IN_THE_DARK, createMonsterContract(
                PilgrimContractType.TRACKS_IN_THE_DARK,
                ChatFormatting.GREEN,
                new ItemStack(Items.ZOMBIE_HEAD),
                CurrencyService.SILVERMARK * 8L,
                10,
                6,
                        new KillObjective(
                        KEY_TRACKS_ZOMBIES,
                        TRACKS_ZOMBIE_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.OVERWORLD
                                && isNight(world)
                                && entity instanceof net.minecraft.world.entity.monster.zombie.Zombie
                )
        ));
        definitions.put(PilgrimContractType.FANGS_BY_THE_HEDGEROW, createMonsterContract(
                PilgrimContractType.FANGS_BY_THE_HEDGEROW,
                ChatFormatting.GREEN,
                new ItemStack(Items.SPIDER_EYE),
                CurrencyService.SILVERMARK * 8L,
                10,
                6,
                        new KillObjective(
                        KEY_FANGS_SPIDERS,
                        FANGS_SPIDER_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.OVERWORLD
                                && isNight(world)
                                && entity instanceof net.minecraft.world.entity.monster.spider.Spider
                )
        ));
        definitions.put(PilgrimContractType.ASH_ON_THE_PASS, createMonsterContract(
                PilgrimContractType.ASH_ON_THE_PASS,
                ChatFormatting.RED,
                new ItemStack(Items.BLAZE_ROD),
                CurrencyService.CROWN * 2L,
                14,
                10,
                        new KillObjective(
                        KEY_ASH_BLAZES,
                        ASH_BLAZE_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.NETHER
                                && entity instanceof net.minecraft.world.entity.monster.Blaze
                ),
                new KillObjective(
                        KEY_ASH_WITHER_SKELETONS,
                        ASH_WITHER_SKELETON_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.NETHER
                                && entity instanceof net.minecraft.world.entity.monster.skeleton.WitherSkeleton
                )
        ));
        definitions.put(PilgrimContractType.SMOKE_OVER_BLACKSTONE, createMonsterContract(
                PilgrimContractType.SMOKE_OVER_BLACKSTONE,
                ChatFormatting.RED,
                new ItemStack(Items.GHAST_TEAR),
                CurrencyService.CROWN * 2L,
                14,
                10,
                        new KillObjective(
                        KEY_BLACKSTONE_MAGMA_CUBES,
                        BLACKSTONE_MAGMA_CUBE_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.NETHER
                                && entity instanceof net.minecraft.world.entity.monster.cubemob.MagmaCube
                ),
                new KillObjective(
                        KEY_BLACKSTONE_GHASTS,
                        BLACKSTONE_GHAST_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.NETHER
                                && entity instanceof net.minecraft.world.entity.monster.Ghast
                )
        ));
        definitions.put(PilgrimContractType.STILLNESS_BEYOND_THE_GATE, createMonsterContract(
                PilgrimContractType.STILLNESS_BEYOND_THE_GATE,
                ChatFormatting.LIGHT_PURPLE,
                new ItemStack(Items.SHULKER_SHELL),
                CurrencyService.CROWN * 3L,
                20,
                14,
                        new KillObjective(
                        KEY_STILLNESS_ENDERMEN,
                        STILLNESS_ENDERMAN_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.END
                                && entity instanceof net.minecraft.world.entity.monster.Enderman
                ),
                new KillObjective(
                        KEY_STILLNESS_SHULKERS,
                        STILLNESS_SHULKER_TARGET,
                        (world, entity) -> world != null
                                && world.dimension() == Level.END
                                && entity instanceof net.minecraft.world.entity.monster.Shulker
                )
        ));
        return definitions;
    }

    private static PilgrimContractDefinition createCompassContract() {
        return new PilgrimContractDefinition() {
            @Override
            public Component title() {
                return Component.translatable("quest.village-quest.pilgrim.contract.roadmarks_for_the_compass.title");
            }

            @Override
            public Component offerParagraph1() {
                return Component.translatable("quest.village-quest.pilgrim.contract.roadmarks_for_the_compass.offer.1").withStyle(ChatFormatting.GRAY);
            }

            @Override
            public Component offerParagraph2() {
                return Component.translatable("quest.village-quest.pilgrim.contract.roadmarks_for_the_compass.offer.2").withStyle(ChatFormatting.GRAY);
            }

            @Override
            public List<Component> progressLines(ServerLevel world, ServerPlayer player) {
                return SurveyorCompassQuestService.roadmarkProgressLines(world, player.getUUID());
            }

            @Override
            public boolean isComplete(ServerLevel world, ServerPlayer player) {
                return SurveyorCompassQuestService.hasRoadmarksReady(world, player);
            }

            @Override
            public PilgrimContractCompletion buildCompletion() {
                return new PilgrimContractCompletion(
                        title(),
                        Component.translatable("quest.village-quest.pilgrim.contract.roadmarks_for_the_compass.complete.1").withStyle(ChatFormatting.GRAY),
                        Component.translatable("quest.village-quest.pilgrim.contract.roadmarks_for_the_compass.complete.2").withStyle(ChatFormatting.GRAY),
                        Component.translatable("quest.village-quest.pilgrim.contract.roadmarks_for_the_compass.complete.3").withStyle(ChatFormatting.GRAY),
                        0L,
                        null,
                        0,
                        0,
                        Component.translatable("screen.village-quest.pilgrim.contract.reward.surveyor_compass_structures").withStyle(ChatFormatting.AQUA),
                        true
                );
            }

            @Override
            public ItemStack previewStack() {
                return ModItems.SURVEYORS_COMPASS == null
                        ? new ItemStack(Items.COMPASS)
                        : new ItemStack(ModItems.SURVEYORS_COMPASS);
            }

            @Override
            public boolean consumeCompletionRequirements(ServerLevel world, ServerPlayer player) {
                return GuildArchiveService.hasValidInInventory(world, player, ArchiveItem.SURVEYORS_COMPASS);
            }
        };
    }

    private static PilgrimContractDefinition createMonsterContract(PilgrimContractType type,
                                                                   ChatFormatting titleColor,
                                                                   ItemStack previewStack,
                                                                   long currencyReward,
                                                                   int reputationReward,
                                                                   int levelReward,
                                                                   KillObjective... objectives) {
        return new PilgrimContractDefinition() {
            @Override
            public Component title() {
                return Component.translatable("quest.village-quest.pilgrim.contract." + type.id() + ".title").withStyle(titleColor);
            }

            @Override
            public Component offerParagraph1() {
                return Component.translatable("quest.village-quest.pilgrim.contract." + type.id() + ".offer.1").withStyle(ChatFormatting.GRAY);
            }

            @Override
            public Component offerParagraph2() {
                return Component.translatable("quest.village-quest.pilgrim.contract." + type.id() + ".offer.2").withStyle(ChatFormatting.GRAY);
            }

            @Override
            public List<Component> progressLines(ServerLevel world, ServerPlayer player) {
                if (objectiveMode(world, player.getUUID()) == DifficultyObjectiveMode.PEACEFUL) {
                    PilgrimExpeditionProgress.State state = readExpeditionState(world, player.getUUID());
                    int resources = Math.min(expeditionResourceAmount(type),
                            DailyQuestService.countInventoryItem(player, expeditionResource(type)));
                    var lines = new ArrayList<Component>();
                    lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.entered",
                            expeditionDimensionName(type), state.entered() ? 1 : 0, 1));
                    lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.distance",
                            state.maxDistance(), PilgrimExpeditionProgress.REQUIRED_DISTANCE));
                    lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.checkpoints",state.checkpoints(),3));
                    lines.add(Component.translatable("screen.village-quest.ui_review.objective_row",
                            Component.translatable(expeditionResource(type).getDescriptionId()),resources,expeditionResourceAmount(type)));
                    lines.add(Component.translatable("quest.village-quest.pilgrim.contract.expedition.returned",state.returned()?1:0,1));
                    if (requiresNewEndCity(data(world,player.getUUID()),type)) lines.add(Component.translatable("reward.village-quest.end_city", data(world,player.getUUID()).hasPilgrimFlag("reward.end_city_visited") ? 1 : 0));
                    return List.copyOf(lines);
                }
                return List.of(progressLine(type, world, player.getUUID(), ChatFormatting.GRAY, objectives));
            }

            @Override
            public boolean isComplete(ServerLevel world, ServerPlayer player) {
                if (objectiveMode(world, player.getUUID()) == DifficultyObjectiveMode.PEACEFUL) {
                    return PilgrimExpeditionProgress.complete(
                            readExpeditionState(world, player.getUUID()), expeditionResourceReady(player, type))
                            && (!requiresNewEndCity(data(world, player.getUUID()), type) || data(world, player.getUUID()).hasPilgrimFlag("reward.end_city_visited"));
                }
                UUID playerId = player.getUUID();
                for (KillObjective objective : objectives) {
                    if (pilgrimInt(world, playerId, objective.progressKey()) < objectiveTarget(world, playerId, type, objective)) {
                        return false;
                    }
                }
                return true;
            }

            @Override
            public PilgrimContractCompletion buildCompletion() {
                RepeatableTargetProfile profile = contextTargetProfile();
                return new PilgrimContractCompletion(
                        title(),
                        Component.translatable("quest.village-quest.pilgrim.contract." + type.id() + ".complete.1").withStyle(ChatFormatting.GRAY),
                        Component.translatable("quest.village-quest.pilgrim.contract." + type.id() + ".complete.2").withStyle(ChatFormatting.GRAY),
                        Component.translatable("quest.village-quest.pilgrim.contract." + type.id() + ".complete.3").withStyle(ChatFormatting.GRAY),
                        RepeatableRewardTuning.adjustCurrency(currencyReward, profile),
                        ReputationService.ReputationTrack.MONSTER_HUNTING,
                        RepeatableRewardTuning.adjustReputation(reputationReward, profile),
                        RepeatableRewardTuning.adjustLevels(levelReward, profile),
                        Component.empty(),
                        false
                );
            }

            @Override
            public ItemStack previewStack() {
                return previewStack.copy();
            }

            @Override
            public boolean consumeCompletionRequirements(ServerLevel world, ServerPlayer player) {
                if (objectiveMode(world, player.getUUID()) != DifficultyObjectiveMode.PEACEFUL) {
                    return true;
                }
                return DailyQuestService.consumeInventoryItem(
                        player, expeditionResource(type), expeditionResourceAmount(type));
            }

            @Override
            public void onServerTick(ServerLevel currentWorld, ServerPlayer player) {
                if (objectiveMode(currentWorld, player.getUUID()) != DifficultyObjectiveMode.PEACEFUL) {
                    return;
                }
                tickExpedition(currentWorld, player, type);
            }

            @Override
            public void onMonsterKill(ServerLevel world, ServerPlayer player, Entity killedEntity) {
                if (world == null || player == null || killedEntity == null) {
                    return;
                }
                if (objectiveMode(world, player.getUUID()) != DifficultyObjectiveMode.COMBAT) {
                    return;
                }
                UUID playerId = player.getUUID();
                boolean completedStep = false;
                boolean updated = false;
                for (KillObjective objective : objectives) {
                    if (!objective.matcher().matches(world, killedEntity)) {
                        continue;
                    }
                    int before = pilgrimInt(world, playerId, objective.progressKey());
                    int target = objectiveTarget(world, playerId, type, objective);
                    if (before < target) {
                        setPilgrimInt(world, playerId, objective.progressKey(), Math.min(target, before + 1));
                        completedStep = completedStep || pilgrimInt(world, playerId, objective.progressKey()) >= target;
                        updated = true;
                    }
                }
                if (!updated) {
                    return;
                }
                if (QuestPartyService.isSharedPilgrimMember(world, playerId, type)) {
                    for (UUID memberId : QuestPartyService.activePilgrimMembers(world, playerId, type, true)) {
                        ServerPlayer member = world.getServer().getPlayerList().getPlayer(memberId);
                        if (member != null) {
                            finishProgressUpdate(
                                    world,
                                    member,
                                    progressLine(type, world, memberId, ChatFormatting.GOLD, objectives),
                                    completedStep
                            );
                        }
                    }
                    return;
                }
                finishProgressUpdate(world, player, progressLine(type, world, playerId, ChatFormatting.GOLD, objectives), completedStep);
            }
        };
    }

    private static PilgrimContractDefinition definition(PilgrimContractType type) {
        return type == null ? null : DEFINITIONS.get(type);
    }

    private static PilgrimContractDefinition activeDefinition(ServerLevel world, ServerPlayer player) {
        return world == null || player == null ? null : definition(activeType(data(world, player.getUUID())));
    }

    private static RepeatableTargetProfile rollTargetProfile(ServerLevel world) {
        return world == null ? RepeatableTargetProfile.NORMAL : RepeatableTargetProfile.random(world.getRandom());
    }

    private static boolean isNight(ServerLevel world) {
        if (world == null) {
            return false;
        }
        long dayTime = Math.floorMod(world.getOverworldClockTime(), 24000L);
        return dayTime >= 13000L && dayTime <= 23000L;
    }

    private static RepeatableTargetProfile contractTargetProfile(PlayerQuestData data, PilgrimContractType type) {
        if (data == null || type == null) {
            return RepeatableTargetProfile.NORMAL;
        }
        if (type == activeType(data)) {
            return data.getActivePilgrimTargetProfile();
        }
        List<PilgrimContractType> offered = offeredTypes(data);
        if (!offered.isEmpty() && offered.getFirst() == type) {
            return data.getOfferedPilgrimTargetProfile();
        }
        if (offered.size() > 1 && offered.get(1) == type) {
            return data.getOfferedPilgrimContractAltTargetProfile();
        }
        return RepeatableTargetProfile.NORMAL;
    }

    private static int objectiveTarget(ServerLevel world, UUID playerId, PilgrimContractType type, KillObjective objective) {
        PlayerQuestData data = world == null || playerId == null ? null : data(world, playerId);
        return RepeatableTargetTuning.adjust(
                objective.target(),
                contractTargetProfile(data, type),
                "pilgrim." + type.id() + "." + objective.progressKey()
        );
    }

    private static RepeatableTargetProfile contextTargetProfile() {
        RepeatableTargetProfile profile = TARGET_PROFILE_CONTEXT.get();
        return profile == null ? RepeatableTargetProfile.NORMAL : profile;
    }

    private static <T> T withTargetProfile(PlayerQuestData data, PilgrimContractType type, Supplier<T> supplier) {
        RepeatableTargetProfile previous = TARGET_PROFILE_CONTEXT.get();
        TARGET_PROFILE_CONTEXT.set(contractTargetProfile(data, type));
        try {
            return supplier.get();
        } finally {
            if (previous == null) {
                TARGET_PROFILE_CONTEXT.remove();
            } else {
                TARGET_PROFILE_CONTEXT.set(previous);
            }
        }
    }

    private static PilgrimContractCompletion previewCompletion(ServerLevel world, UUID playerId, PilgrimContractType type) {
        if (world == null || playerId == null || type == null) {
            return null;
        }
        PilgrimContractDefinition definition = definition(type);
        if (definition == null) {
            return null;
        }
        return withTargetProfile(data(world, playerId), type, definition::buildCompletion);
    }

    public static PilgrimContractType activeType(PlayerQuestData data) {
        return data == null ? null : PilgrimContractType.fromId(data.getActivePilgrimContractId());
    }

    private static List<PilgrimContractType> offeredTypes(PlayerQuestData data) {
        if (data == null) {
            return List.of();
        }
        List<PilgrimContractType> offered = new ArrayList<>(2);
        PilgrimContractType primary = PilgrimContractType.fromId(data.getOfferedPilgrimContractId());
        PilgrimContractType secondary = PilgrimContractType.fromId(data.getOfferedPilgrimContractAltId());
        if (primary != null) {
            offered.add(primary);
        }
        if (secondary != null && secondary != primary) {
            offered.add(secondary);
        }
        return List.copyOf(offered);
    }

    private static void setOfferedContracts(PlayerQuestData data, List<PilgrimContractType> offered) {
        if (data == null || offered == null || offered.isEmpty()) {
            if (data != null) {
                data.setOfferedPilgrimContractId(null);
                data.setOfferedPilgrimTargetProfile(RepeatableTargetProfile.NORMAL);
                data.setOfferedPilgrimContractAltId(null);
                data.setOfferedPilgrimContractAltTargetProfile(RepeatableTargetProfile.NORMAL);
            }
            return;
        }

        PilgrimContractType primary = offered.getFirst();
        PilgrimContractType secondary = offered.size() > 1 ? offered.get(1) : null;
        data.setOfferedPilgrimContractId(primary == null ? null : primary.id());
        data.setOfferedPilgrimContractAltId(secondary == null ? null : secondary.id());
    }

    private static List<PilgrimContractType> ensureOfferedContracts(ServerLevel world, ServerPlayer player) {
        PlayerQuestData data = data(world, player.getUUID());
        normalizeOfferState(data);
        if (activeType(data) != null || (data.hasPilgrimFlag(FLAG_SUPPRESS_OFFER) && !hasAdminUnlock(data))) {
            return List.of();
        }

        List<PilgrimContractType> eligible = eligibleContracts(world, player);
        if (eligible.isEmpty()) {
            if (!offeredTypes(data).isEmpty()) {
                setOfferedContracts(data, List.of());
                setDirty(world);
            }
            return List.of();
        }

        List<PilgrimContractType> current = offeredTypes(data).stream()
                .filter(eligible::contains)
                .toList();
        List<PilgrimContractType> rolled = rollContracts(world, player, eligible, current);
        if (rolled.isEmpty()) {
            return List.of();
        }
        if (!current.equals(rolled)) {
            RepeatableTargetProfile primaryProfile = !current.isEmpty() && current.getFirst() == rolled.getFirst()
                    ? data.getOfferedPilgrimTargetProfile()
                    : rollTargetProfile(world);
            RepeatableTargetProfile secondaryProfile = rolled.size() > 1
                    && current.size() > 1
                    && current.get(1) == rolled.get(1)
                    ? data.getOfferedPilgrimContractAltTargetProfile()
                    : rollTargetProfile(world);
            setOfferedContracts(data, rolled);
            data.setOfferedPilgrimTargetProfile(primaryProfile);
            data.setOfferedPilgrimContractAltTargetProfile(secondaryProfile);
            data.setPilgrimOfferDay(TimeUtil.currentDay());
            setDirty(world);
        }
        return rolled;
    }

    public static boolean requiresNewEndCity(PlayerQuestData data, PilgrimContractType type) {
        if (data == null || type != PilgrimContractType.STILLNESS_BEYOND_THE_GATE) return false;
        var identity = data.vanillaRewards().currentIdentity("pilgrim");
        var snapshot = data.vanillaRewards().snapshot("pilgrim", identity);
        return snapshot.getStringOr("key", "").equals("pilgrim:" + type.id()) && snapshot.getIntOr("version", 0) >= 1;
    }

    private static void acceptContract(ServerLevel world, ServerPlayer player, PilgrimContractType type) {
        PlayerQuestData data = data(world, player.getUUID());
        RepeatableTargetProfile profile = contractTargetProfile(data, type);
        String extraKey = QuestPartyService.rewardPilgrimKey(world, player.getUUID(), type);
        if (!de.quest.reward.VanillaRewardService.prepare(world, player, "pilgrim", extraKey,
                data.vanillaRewards().nextIdentity("pilgrim", type.id()), profile,
                () -> handleContractAction(world, player, type.id()))) return;
        data.clearPilgrimProgress();
        data.setPilgrimFlag(FLAG_READY, false);
        data.setPilgrimFlag(FLAG_SUPPRESS_OFFER, false);
        data.setActivePilgrimContractId(type.id());
        de.quest.network.GameplayStatsEvent.send(player, "quest", "started", "pilgrim_" + type.id());
        data.setActivePilgrimTargetProfile(profile);
        data.setOfferedPilgrimContractId(null);
        data.setOfferedPilgrimTargetProfile(RepeatableTargetProfile.NORMAL);
        data.setOfferedPilgrimContractAltId(null);
        data.setOfferedPilgrimContractAltTargetProfile(RepeatableTargetProfile.NORMAL);
        data.setPilgrimOfferDay(TimeUtil.currentDay());
        if (isCombatContract(type)) {
            data.setPilgrimInt(KEY_OBJECTIVE_MODE,
                    DifficultyObjectiveMode.forDifficulty(world.getDifficulty()).serializedId());
        }
        PilgrimContractDefinition definition = definition(type);
        if (definition != null) {
            definition.onAccepted(world, player);
        }
        setDirty(world);
        QuestPartyService.onPilgrimContractAccepted(world, player, type);
        player.sendSystemMessage(Texts.acceptedTitle(
                definition == null ? Component.translatable("screen.village-quest.pilgrim.contract.header") : definition.title(),
                ChatFormatting.GOLD
        ), false);
        QuestTrackerService.enableForAcceptedQuest(world, player);
        maybeUpdateReadyState(world, player);
        refreshUi(world, player);
    }

    public static boolean hasCompletedContract(ServerLevel world, UUID playerId, PilgrimContractType type) {
        if (world == null || playerId == null || type == null) {
            return false;
        }
        return data(world, playerId).hasMilestoneFlag(completedFlag(type));
    }

    public static int completedCombatContractCount(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return 0;
        }
        int count = 0;
        for (PilgrimContractType type : PilgrimContractType.values()) {
            if (isCombatContract(type) && hasCompletedContract(world, playerId, type)) {
                count++;
            }
        }
        return count;
    }

    private static void completeContract(ServerLevel world,
                                         ServerPlayer player,
                                         PilgrimContractType type,
                                         PilgrimContractCompletion completion) {
        if (world == null || player == null || type == null || completion == null) {
            return;
        }
        if (QuestPartyService.isSharedPilgrimMember(world, player.getUUID(), type)) {
            List<UUID> recipients = QuestPartyService.activePilgrimMembers(world, player.getUUID(), type, true);
            for (UUID recipientId : recipients) {
                ServerPlayer recipient = world.getServer().getPlayerList().getPlayer(recipientId);
                if (recipient != null) {
                    completeContractForRecipient(world, recipient, type, completion);
                }
            }
            QuestPartyService.clearPilgrimSessionIfFinished(world, player.getUUID(), type);
            return;
        }
        completeContractForRecipient(world, player, type, completion);
    }

    private static void completeContractForRecipient(ServerLevel world,
                                                     ServerPlayer player,
                                                     PilgrimContractType type,
                                                     PilgrimContractCompletion completion) {
        if (de.quest.shrine.VillageIntroRequestService.blocksActions(world,player.getUUID())) return;
        var rewardState = de.quest.reward.VanillaRewardService.state(world,player.getUUID());
        if (rewardState.snapshot("pilgrim",rewardState.currentIdentity("pilgrim")).getStringOr("key", "").equals("pilgrim:" + type.id()))
            de.quest.reward.VanillaRewardService.completeCurrent(world, player, "pilgrim");
        long actualCurrencyReward = ProsperityService.applyFestivalBonus(world, player.getUUID(),
                completion.currencyReward() + VillageProjectService.bonusCurrency(world, player.getUUID(), completion.reputationTrack()));
        if (actualCurrencyReward > 0L) {
            CurrencyService.addBalance(world, player.getUUID(), actualCurrencyReward);
        }
        int actualReputation = 0;
        if (completion.reputationTrack() != null && completion.reputationAmount() > 0) {
            actualReputation = VillageProjectService.applyReputationReward(world, player.getUUID(), completion.reputationTrack(), completion.reputationAmount());
        }
        int projectExperienceBonus = VillageProjectService.bonusLevels(world, player.getUUID(), completion.reputationTrack());
        QuestExperienceService.grant(
                player,
                completion.levels(),
                projectExperienceBonus,
                QuestExperienceService.RewardType.PILGRIM
        );
        de.quest.network.GameplayStatsEvent.send(player, "quest", "completed", "pilgrim_" + type.id());
        boolean unlockedCompassStructures = completion.unlocksCompassStructures()
                && SurveyorCompassQuestService.unlockStructureModes(world, player);

        PlayerQuestData data = data(world, player.getUUID());
        // Capture each recipient's saved mode before clearPilgrimProgress removes it.
        de.quest.quest.QuestCompletionHistory.record(data,de.quest.quest.QuestCompletionHistory.key("pilgrim",type));
        boolean peaceful = isCombatContract(type) && objectiveMode(world, player.getUUID()) == DifficultyObjectiveMode.PEACEFUL;
        List<Component> completionLines = peaceful ? List.of(
                Component.translatable("quest.village-quest.pilgrim.contract.expedition.complete.1"),
                Component.translatable("quest.village-quest.pilgrim.contract.expedition.complete.2",
                        expeditionResourceAmount(type),Component.translatable(expeditionResource(type).getDescriptionId())),
                Component.translatable("quest.village-quest.pilgrim.contract.expedition.complete.3"))
                : List.of(completion.completionLine1(),completion.completionLine2(),completion.completionLine3());
        if (isCombatContract(type)) {
            data.setMilestoneFlag(completedFlag(type), true);
        }
        data.clearPilgrimProgress();
        data.setPilgrimFlag(FLAG_READY, false);
        data.setPilgrimFlag(FLAG_SUPPRESS_OFFER, true);
        data.setActivePilgrimContractId(null);
        data.setActivePilgrimTargetProfile(RepeatableTargetProfile.NORMAL);
        data.setOfferedPilgrimContractId(null);
        data.setOfferedPilgrimTargetProfile(RepeatableTargetProfile.NORMAL);
        data.setOfferedPilgrimContractAltId(null);
        data.setOfferedPilgrimContractAltTargetProfile(RepeatableTargetProfile.NORMAL);
        data.setPilgrimOfferDay(TimeUtil.currentDay());
        setDirty(world);

        Component divider = Component.literal("------------------------------").withStyle(ChatFormatting.GRAY);
        Component rewardsTitle = Component.translatable("text.village-quest.daily.rewards").withStyle(ChatFormatting.GRAY);
        MutableComponent rewardBody = Component.empty()
                .append(divider.copy()).append(Component.literal("\n"))
                .append(Texts.completedTitle(completion.title(), ChatFormatting.GOLD)).append(Component.literal("\n\n"))
                .append(completionLines.get(0)).append(Component.literal("\n"))
                .append(completionLines.get(1)).append(Component.literal("\n\n"))
                .append(completionLines.get(2)).append(Component.literal("\n\n"))
                .append(rewardsTitle).append(Component.literal(":\n\n"));

        appendCurrencyRewardLine(rewardBody, actualCurrencyReward);
        if (completion.reputationTrack() != null && actualReputation > 0) {
            appendTextRewardLine(rewardBody, ReputationService.formatRewardLine(completion.reputationTrack(), actualReputation));
        }
        appendTextRewardLine(rewardBody, VillageProjectService.formatBonusRewardLine(world, player.getUUID(), completion.reputationTrack()));
        appendTextRewardLine(rewardBody, VillageProjectService.formatRewardEchoLine(world, player.getUUID(), completion.reputationTrack()));
        if (!completion.specialRewardLine().getString().isEmpty() && (!completion.unlocksCompassStructures() || unlockedCompassStructures)) {
            appendTextRewardLine(rewardBody, completion.specialRewardLine());
        }
        if (completion.levels() + projectExperienceBonus > 0) {
            appendTextRewardLine(rewardBody, QuestExperienceService.rewardLine(
                    completion.levels(),
                    projectExperienceBonus,
                    QuestExperienceService.RewardType.PILGRIM
            ));
        }
        rewardBody.append(divider.copy());

        player.sendSystemMessage(rewardBody, false);
        world.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.85f, 1.05f);
        refreshUi(world, player);
    }

    private static void maybeUpdateReadyState(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }
        PlayerQuestData data = data(world, player.getUUID());
        PilgrimContractType activeType = activeType(data);
        if (activeType == null) {
            if (data.hasPilgrimFlag(FLAG_READY)) {
                data.setPilgrimFlag(FLAG_READY, false);
                setDirty(world);
            }
            return;
        }

        PilgrimContractDefinition definition = definition(activeType);
        if (definition == null) {
            return;
        }
        boolean readyNow = definition.isComplete(world, player);
        boolean readyBefore = data.hasPilgrimFlag(FLAG_READY);
        if (readyNow == readyBefore) {
            return;
        }
        data.setPilgrimFlag(FLAG_READY, readyNow);
        setDirty(world);
        if (readyNow) {
            player.sendSystemMessage(Component.translatable("message.village-quest.pilgrim.contract.ready", definition.title()).withStyle(ChatFormatting.GOLD), false);
            world.playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.25f, 1.7f);
        }
        refreshUi(world, player);
    }

    private static void finishProgressUpdate(ServerLevel world, ServerPlayer player, Component actionbar, boolean completedStep) {
        if (world == null || player == null || actionbar == null) {
            maybeUpdateReadyState(world, player);
            return;
        }
        setDirty(world);
        player.sendSystemMessage(actionbar, true);
        if (completedStep) {
            player.sendSystemMessage(Component.translatable("message.village-quest.quest.progress.step_complete", actionbar.copy()).withStyle(ChatFormatting.GOLD), false);
        }
        world.playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, completedStep ? 0.28f : 0.18f, completedStep ? 1.7f : 1.35f);
        maybeUpdateReadyState(world, player);
        refreshUi(world, player);
    }

    private static List<Component> rewardLines(ServerLevel world, UUID playerId, PilgrimContractCompletion completion) {
        List<Component> rewards = new ArrayList<>();
        if (completion == null) {
            return rewards;
        }
        if (completion.currencyReward() > 0L) {
            rewards.add(Component.translatable("screen.village-quest.questmaster.reward.currency", CurrencyService.formatBalance(completion.currencyReward())).withStyle(ChatFormatting.GOLD));
        }
        if (completion.reputationTrack() != null && completion.reputationAmount() > 0) {
            rewards.add(ReputationService.formatRewardLine(completion.reputationTrack(), completion.reputationAmount()));
            Component echo = VillageProjectService.formatQuestEchoLine(world, playerId, completion.reputationTrack());
            if (!echo.getString().isEmpty()) {
                rewards.add(echo);
            }
        }
        if (!completion.specialRewardLine().getString().isEmpty()) {
            rewards.add(completion.specialRewardLine());
        }
        if (completion.levels() > 0) {
            rewards.add(QuestExperienceService.rewardLine(
                    completion.levels(),
                    VillageProjectService.bonusLevels(world, playerId, completion.reputationTrack()),
                    QuestExperienceService.RewardType.PILGRIM
            ));
        }
        return VanillaRewardService.withSaved(world,playerId,"pilgrim",rewards);
    }

    public static boolean canOfferContract(ServerLevel world, ServerPlayer player) {
        var data = data(world, player.getUUID());
        return activeType(data) == null && (!data.hasPilgrimFlag(FLAG_SUPPRESS_OFFER) || hasAdminUnlock(data))
                && !eligibleContracts(world, player).isEmpty();
    }

    private static List<PilgrimContractType> eligibleContracts(ServerLevel world, ServerPlayer player) {
        List<PilgrimContractType> eligible = new ArrayList<>();
        if (world == null || player == null) {
            return eligible;
        }
        UUID playerId = player.getUUID();
        PlayerQuestData data = data(world, playerId);
        boolean adminUnlocked = hasAdminUnlock(data);
        for (PilgrimContractType type : PilgrimContractType.values()) {
            VillageProjectType project = type.requiredProject();
            if ((adminUnlocked || (project != null && VillageProjectService.isUnlocked(world, playerId, project)))
                    && isExtraEligible(world, player, type)) {
                eligible.add(type);
            }
        }
        return eligible;
    }

    private static PilgrimContractType priorityContract(ServerLevel world, ServerPlayer player) {
        if (isExtraEligible(world, player, PilgrimContractType.ROADMARKS_FOR_THE_COMPASS)
                && (hasAdminUnlock(data(world, player.getUUID()))
                || VillageProjectService.isUnlocked(world, player.getUUID(), PilgrimContractType.ROADMARKS_FOR_THE_COMPASS.requiredProject()))) {
            return PilgrimContractType.ROADMARKS_FOR_THE_COMPASS;
        }
        return null;
    }

    private static boolean isExtraEligible(ServerLevel world, ServerPlayer player, PilgrimContractType type) {
        if (world == null || player == null || type == null) {
            return false;
        }
        return switch (type) {
            case ROADMARKS_FOR_THE_COMPASS -> !SurveyorCompassQuestService.hasStructureModesUnlocked(world, player.getUUID())
                    && SurveyorCompassQuestService.hasBiomeModesUnlocked(world, player.getUUID())
                    && SurveyorCompassQuestService.isCompleted(world, player.getUUID());
            case QUENCH_FOR_THE_HALL,
                 WOOL_BEFORE_RAIN,
                 TRACKS_IN_THE_DARK,
                 FANGS_BY_THE_HEDGEROW,
                 ASH_ON_THE_PASS,
                 SMOKE_OVER_BLACKSTONE,
                 STILLNESS_BEYOND_THE_GATE -> true;
        };
    }

    private static boolean hasAdminUnlock(PlayerQuestData data) {
        return data != null && data.hasPilgrimFlag(FLAG_ADMIN_UNLOCK);
    }

    private static List<PilgrimContractType> rollContracts(ServerLevel world,
                                                           ServerPlayer player,
                                                           List<PilgrimContractType> eligible,
                                                           List<PilgrimContractType> current) {
        if (world == null || player == null || eligible == null || eligible.isEmpty()) {
            return List.of();
        }

        PilgrimContractType priority = priorityContract(world, player);
        if (priority != null && eligible.contains(priority)) {
            List<PilgrimContractType> alternatives = eligible.stream()
                    .filter(type -> type != priority)
                    .toList();
            if (alternatives.isEmpty()) {
                return List.of(priority);
            }
            return List.of(priority, alternatives.get(world.getRandom().nextInt(alternatives.size())));
        }

        List<PilgrimContractType> combatPool = eligible.stream()
                .filter(PilgrimContractService::isCombatContract)
                .toList();
        if (combatPool.isEmpty()) {
            return List.of();
        }
        List<PilgrimContractType> overworldPool = combatPool.stream()
                .filter(PilgrimContractService::isOverworldContract)
                .toList();
        PilgrimContractType safeChoice = overworldPool.isEmpty()
                ? combatPool.get(world.getRandom().nextInt(combatPool.size()))
                : overworldPool.get(world.getRandom().nextInt(overworldPool.size()));
        List<PilgrimContractType> secondPool = combatPool.stream()
                .filter(type -> type != safeChoice)
                .toList();
        if (secondPool.isEmpty()) {
            return List.of(safeChoice);
        }
        return List.of(safeChoice, secondPool.get(world.getRandom().nextInt(secondPool.size())));
    }

    private static boolean isOverworldContract(PilgrimContractType type) {
        return type == PilgrimContractType.QUENCH_FOR_THE_HALL
                || type == PilgrimContractType.WOOL_BEFORE_RAIN
                || type == PilgrimContractType.TRACKS_IN_THE_DARK
                || type == PilgrimContractType.FANGS_BY_THE_HEDGEROW;
    }

    private static DifficultyObjectiveMode objectiveMode(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null) {
            return DifficultyObjectiveMode.COMBAT;
        }
        DifficultyObjectiveMode stored = DifficultyObjectiveMode.fromSerializedId(
                data(world, playerId).getPilgrimInt(KEY_OBJECTIVE_MODE));
        return stored == null ? DifficultyObjectiveMode.forDifficulty(world.getDifficulty()) : stored;
    }

    private static DifficultyObjectiveMode ensureObjectiveMode(ServerLevel world,
                                                               ServerPlayer player,
                                                               PilgrimContractType type,
                                                               boolean notifySwitch) {
        PlayerQuestData data = data(world, player.getUUID());
        DifficultyObjectiveState.Transition transition = DifficultyObjectiveState.transition(
                data.getPilgrimInt(KEY_OBJECTIVE_MODE), world.getDifficulty());
        if (transition.switched()) {
            clearActiveObjectiveProgress(world, player.getUUID(), type);
            data.clearPilgrimProgress();
        }
        if (transition.initialized() || transition.switched()) {
            data.setPilgrimInt(KEY_OBJECTIVE_MODE, transition.persistedValue());
            data.setPilgrimFlag(FLAG_READY, false);
            setDirty(world);
        }
        if (transition.switched() && notifySwitch) {
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.difficulty_objective.switched",
                    Component.translatable(transition.mode() == DifficultyObjectiveMode.PEACEFUL
                            ? "message.village-quest.difficulty_objective.mode.peaceful"
                            : "message.village-quest.difficulty_objective.mode.combat")
            ).withStyle(ChatFormatting.GOLD), false);
        }
        return transition.mode();
    }

    public static boolean canAbandon(ServerLevel world, UUID player) {
        var type = activeType(data(world, player));
        return type != null && !QuestPartyService.isSharedPilgrimMember(world, player, type);
    }

    public static boolean abandon(ServerLevel world, UUID player) {
        if (!canAbandon(world, player)) return false;
        var data = data(world, player);
        clearActiveObjectiveProgress(world, player, activeType(data));
        data.clearPilgrimProgress();
        data.setActivePilgrimContractId(null);
        data.setActivePilgrimTargetProfile(RepeatableTargetProfile.NORMAL);
        data.setOfferedPilgrimContractId(null);
        data.setOfferedPilgrimContractAltId(null);
        setDirty(world);
        return true;
    }

    private static void clearActiveObjectiveProgress(ServerLevel world, UUID playerId, PilgrimContractType type) {
        for (String key : combatProgressKeys(type)) {
            setPilgrimInt(world, playerId, key, 0);
        }
        setPilgrimInt(world, playerId, KEY_EXPEDITION_ENTERED, 0);
        setPilgrimInt(world, playerId, KEY_EXPEDITION_DISTANCE, 0);
        setPilgrimInt(world, playerId, KEY_EXPEDITION_CHECKPOINTS, 0);
        setPilgrimInt(world, playerId, KEY_EXPEDITION_RETURNED, 0);
    }

    private static List<String> combatProgressKeys(PilgrimContractType type) {
        return switch (type) {
            case QUENCH_FOR_THE_HALL -> List.of(KEY_LANTERN_SKELETONS);
            case WOOL_BEFORE_RAIN -> List.of(KEY_SMOKE_CREEPERS);
            case TRACKS_IN_THE_DARK -> List.of(KEY_TRACKS_ZOMBIES);
            case FANGS_BY_THE_HEDGEROW -> List.of(KEY_FANGS_SPIDERS);
            case ASH_ON_THE_PASS -> List.of(KEY_ASH_BLAZES, KEY_ASH_WITHER_SKELETONS);
            case SMOKE_OVER_BLACKSTONE -> List.of(KEY_BLACKSTONE_MAGMA_CUBES, KEY_BLACKSTONE_GHASTS);
            case STILLNESS_BEYOND_THE_GATE -> List.of(KEY_STILLNESS_ENDERMEN, KEY_STILLNESS_SHULKERS);
            default -> List.of();
        };
    }

    private static void tickExpedition(ServerLevel currentWorld,
                                       ServerPlayer player,
                                       PilgrimContractType type) {
        UUID playerId = player.getUUID();
        boolean overworldTarget = isOverworldContract(type);
        boolean inTarget = currentWorld.dimension() == expeditionDimension(type);
        PlayerQuestData extraData = data(currentWorld, playerId);
        if (inTarget && requiresNewEndCity(extraData, type) && !extraData.hasPilgrimFlag("reward.end_city_visited")) {
            if (currentWorld.hasChunkAt(player.blockPosition()) && currentWorld.structureManager().getStructureWithPieceAt(player.blockPosition(),
                    holder -> holder.is(net.minecraft.world.level.levelgen.structure.BuiltinStructures.END_CITY)).isValid()) {
                extraData.setPilgrimFlag("reward.end_city_visited", true); setDirty(currentWorld);
            }
        }
        boolean inOverworld = currentWorld.dimension() == Level.OVERWORLD;
        PilgrimExpeditionProgress.State before = readExpeditionState(currentWorld, playerId);
        PilgrimExpeditionProgress.State after = PilgrimExpeditionProgress.tick(
                before,
                inTarget,
                inOverworld,
                player.getBlockX(),
                player.getBlockZ(),
                expeditionResourceReady(player, type),
                overworldTarget
        );
        if (after.equals(before)) {
            return;
        }
        writeExpeditionState(currentWorld, playerId, after);
        setDirty(currentWorld);
    }

    private static PilgrimExpeditionProgress.State readExpeditionState(ServerLevel world, UUID playerId) {
        return new PilgrimExpeditionProgress.State(
                pilgrimInt(world, playerId, KEY_EXPEDITION_ENTERED) != 0,
                pilgrimInt(world, playerId, KEY_EXPEDITION_ORIGIN_SET) != 0,
                pilgrimInt(world, playerId, KEY_EXPEDITION_ORIGIN_X),
                pilgrimInt(world, playerId, KEY_EXPEDITION_ORIGIN_Z),
                pilgrimInt(world, playerId, KEY_EXPEDITION_LAST_SET) != 0,
                pilgrimInt(world, playerId, KEY_EXPEDITION_LAST_X),
                pilgrimInt(world, playerId, KEY_EXPEDITION_LAST_Z),
                pilgrimInt(world, playerId, KEY_EXPEDITION_DISTANCE),
                pilgrimInt(world, playerId, KEY_EXPEDITION_CHECKPOINTS),
                pilgrimInt(world, playerId, KEY_EXPEDITION_RETURNED) != 0
        );
    }

    private static void writeExpeditionState(ServerLevel world,
                                             UUID playerId,
                                             PilgrimExpeditionProgress.State state) {
        setPilgrimInt(world, playerId, KEY_EXPEDITION_ENTERED, state.entered() ? 1 : 0);
        setPilgrimInt(world, playerId, KEY_EXPEDITION_ORIGIN_SET, state.originSet() ? 1 : 0);
        setPilgrimInt(world, playerId, KEY_EXPEDITION_ORIGIN_X, state.originX());
        setPilgrimInt(world, playerId, KEY_EXPEDITION_ORIGIN_Z, state.originZ());
        setPilgrimInt(world, playerId, KEY_EXPEDITION_LAST_SET, state.lastSet() ? 1 : 0);
        setPilgrimInt(world, playerId, KEY_EXPEDITION_LAST_X, state.lastX());
        setPilgrimInt(world, playerId, KEY_EXPEDITION_LAST_Z, state.lastZ());
        setPilgrimInt(world, playerId, KEY_EXPEDITION_DISTANCE, state.maxDistance());
        setPilgrimInt(world, playerId, KEY_EXPEDITION_CHECKPOINTS, state.checkpoints());
        setPilgrimInt(world, playerId, KEY_EXPEDITION_RETURNED, state.returned() ? 1 : 0);
    }

    private static net.minecraft.resources.ResourceKey<Level> expeditionDimension(PilgrimContractType type) {
        return switch (type) {
            case ASH_ON_THE_PASS, SMOKE_OVER_BLACKSTONE -> Level.NETHER;
            case STILLNESS_BEYOND_THE_GATE -> Level.END;
            default -> Level.OVERWORLD;
        };
    }

    private static Item expeditionResource(PilgrimContractType type) {
        return switch (type) {
            case QUENCH_FOR_THE_HALL -> Items.IRON_INGOT;
            case WOOL_BEFORE_RAIN -> Items.WOOL.white();
            case TRACKS_IN_THE_DARK -> Items.REDSTONE;
            case FANGS_BY_THE_HEDGEROW -> Items.STRING;
            case ASH_ON_THE_PASS -> Items.NETHER_WART;
            case SMOKE_OVER_BLACKSTONE -> Items.BLACKSTONE;
            case STILLNESS_BEYOND_THE_GATE -> Items.CHORUS_FRUIT;
            default -> Items.PAPER;
        };
    }

    private static int expeditionResourceAmount(PilgrimContractType type) {
        return switch (type) {
            case SMOKE_OVER_BLACKSTONE -> 32;
            case WOOL_BEFORE_RAIN -> 16;
            default -> 12;
        };
    }

    private static boolean expeditionResourceReady(ServerPlayer player, PilgrimContractType type) {
        return DailyQuestService.countInventoryItem(player, expeditionResource(type))
                >= expeditionResourceAmount(type);
    }

    private static void normalizeOfferState(PlayerQuestData data) {
        long currentDay = TimeUtil.currentDay();
        if (data.getPilgrimOfferDay() == currentDay) {
            return;
        }
        data.setOfferedPilgrimContractId(null);
        data.setOfferedPilgrimTargetProfile(RepeatableTargetProfile.NORMAL);
        data.setOfferedPilgrimContractAltId(null);
        data.setOfferedPilgrimContractAltTargetProfile(RepeatableTargetProfile.NORMAL);
        data.setPilgrimFlag(FLAG_SUPPRESS_OFFER, false);
        data.setPilgrimOfferDay(PlayerQuestData.UNSET_DAY);
    }

    private static int pilgrimInt(ServerLevel world, UUID playerId, String key) {
        if (world == null || playerId == null || key == null || key.isEmpty()) {
            return 0;
        }
        PilgrimContractType activeType = activeType(data(world, playerId));
        if (activeType != null && QuestPartyService.usesSharedPilgrimInt(world, playerId, activeType, key)) {
            return QuestPartyService.getSharedPilgrimInt(world, playerId, activeType, key);
        }
        return data(world, playerId).getPilgrimInt(key);
    }

    private static void setPilgrimInt(ServerLevel world, UUID playerId, String key, int value) {
        if (world == null || playerId == null || key == null || key.isEmpty()) {
            return;
        }
        PlayerQuestData data = data(world, playerId);
        PilgrimContractType activeType = activeType(data);
        if (activeType != null && QuestPartyService.usesSharedPilgrimInt(world, playerId, activeType, key)) {
            QuestPartyService.setSharedPilgrimInt(world, playerId, activeType, key, value);
            return;
        }
        data.setPilgrimInt(key, value);
    }

    private static void setDirty(ServerLevel world) {
        if (world != null && world.getServer() != null) {
            QuestState.get(world.getServer()).setDirty();
        }
    }

    private static void refreshUi(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) {
            return;
        }
        QuestBookHelper.refreshQuestBook(world, player);
        QuestTrackerService.refresh(world, player);
        PilgrimService.refreshIfTrading(world, player);
    }

    private static void appendCurrencyRewardLine(MutableComponent body, long amount) {
        if (body == null || amount <= 0L) {
            return;
        }
        body.append(Component.empty().append(Component.literal("    ")).append(CurrencyService.formatDelta(amount))).append(Component.literal("\n"));
    }

    private static void appendTextRewardLine(MutableComponent body, Component line) {
        if (body == null || line == null || line.getString().isEmpty()) {
            return;
        }
        body.append(Component.empty().append(Component.literal("    ")).append(line)).append(Component.literal("\n"));
    }

    private static boolean hasInventoryItems(ServerPlayer player, Item item, int count) {
        return player != null && item != null && DailyQuestService.countInventoryItem(player, item) >= count;
    }

    private static boolean isCombatContract(PilgrimContractType type) {
        return type != null && type != PilgrimContractType.ROADMARKS_FOR_THE_COMPASS;
    }

    public static boolean recordedCompletion(PlayerQuestData data,PilgrimContractType type) {
        return isCombatContract(type) && data.hasMilestoneFlag(completedFlag(type));
    }

    private static String completedFlag(PilgrimContractType type) {
        return FLAG_COMPLETED_PREFIX + type.id();
    }

    private static Component progressLine(PilgrimContractType type,
                                     ServerLevel world,
                                     UUID playerId,
                                     ChatFormatting color,
                                     KillObjective... objectives) {
        String baseKey = "quest.village-quest.pilgrim.contract." + type.id() + ".progress.1";
        return switch (objectives.length) {
            case 1 -> Component.translatable(
                    baseKey,
                    pilgrimInt(world, playerId, objectives[0].progressKey()),
                    objectiveTarget(world, playerId, type, objectives[0])
            ).withStyle(color);
            case 2 -> Component.translatable(
                    baseKey,
                    pilgrimInt(world, playerId, objectives[0].progressKey()),
                    objectiveTarget(world, playerId, type, objectives[0]),
                    pilgrimInt(world, playerId, objectives[1].progressKey()),
                    objectiveTarget(world, playerId, type, objectives[1])
            ).withStyle(color);
            default -> Component.empty();
        };
    }
}
