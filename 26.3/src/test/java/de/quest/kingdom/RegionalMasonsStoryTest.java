package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.quest.guildtown.GuildTownProgress;
import de.quest.village.GuildCornerLandmarkState;
import de.quest.village.VillageLifeState;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class RegionalMasonsStoryTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @EnumSource(value = GuildCornerLandmarkState.CornerStyle.class, names = {"GENERIC", "DESERT"})
    void actualPillarInspectionCreatesOnePersonalChronicleEntry(GuildCornerLandmarkState.CornerStyle style) {
        var state = KingdomMarketPlacesTest.state(0);
        var post = new BlockPos(80, 64, 80);
        var target = state.registerGenerated(VillageLifeState.VillageKey.overworld(80, 80), post, "Wayside").orElseThrow().id();
        try (var f = new WorldRemembersAdapterTest.Fixture(state);
             var saved = mockStatic(GuildCornerLandmarkState.class, CALLS_REAL_METHODS)) {
            var landmarks = GuildCornerLandmarkState.TYPE.constructor().get();
            var key = GuildCornerLandmarkState.VillageKey.overworld(80, 80);
            landmarks.reserve(key, post, GuildCornerLandmarkState.CornerFacing.EAST, style,
                    new GuildCornerLandmarkState.Footprint(76, 63, 76, 83, 66, 84));
            assertTrue(landmarks.markGenerated(key));
            saved.when(() -> GuildCornerLandmarkState.get(f.server)).thenReturn(landmarks);
            var site = landmarks.snapshot(key).orElseThrow();
            var data = f.quests.getPlayerData(f.actor.getUUID());
            var story = new RegionalMasonsStory.Case(KingdomMarketPlacesTest.TOWN, target, site.revision(), RegionalMasonsStory.Stage.OPEN);
            RegionalMasonsStory.save(data, story);
            var pillar = post.south(2);
            var untouched = post.north(2);
            var material = style == GuildCornerLandmarkState.CornerStyle.DESERT ? Blocks.CHISELED_SANDSTONE : Blocks.STONE_BRICKS;
            var board = mock(BlockState.class);
            when(board.getBlock()).thenReturn(mock(de.quest.content.block.GuildNoticePostBlock.class));
            when(f.world.getBlockState(post)).thenReturn(board);
            when(f.world.getBlockState(pillar)).thenReturn(material.defaultBlockState());
            when(f.world.getBlockState(untouched)).thenReturn(Blocks.AIR.defaultBlockState());
            when(f.actor.getMainHandItem()).thenReturn(ItemStack.EMPTY);
            when(f.actor.isShiftKeyDown()).thenReturn(true);
            when(f.actor.getEyePosition()).thenReturn(Vec3.atCenterOf(pillar.east(2)));
            when(f.actor.getLookAngle()).thenReturn(new Vec3(-1, 0, 0));
            var hit = new BlockHitResult(Vec3.atCenterOf(pillar), Direction.EAST, pillar, false);
            when(f.world.clip(any())).thenReturn(BlockHitResult.miss(Vec3.atCenterOf(pillar), Direction.EAST, pillar));
            RegionalMasonsStory.inspect(f.world, f.actor, hit);
            assertEquals(story, RegionalMasonsStory.read(data));
            assertTrue(GuildTownProgress.personalChronicle(data).isEmpty());
            when(f.world.clip(any())).thenReturn(hit);
            RegionalMasonsStory.inspect(f.world, f.actor, hit);
            RegionalMasonsStory.inspect(f.world, f.actor, hit);
            assertEquals(1, GuildTownProgress.personalChronicle(data).size());
            assertEquals(style == GuildCornerLandmarkState.CornerStyle.DESERT
                    ? RegionalMasonsStory.SAND_CHRONICLE : RegionalMasonsStory.STONE_CHRONICLE,
                    GuildTownProgress.personalChronicle(data).getFirst().eventId());
        }
    }
}
