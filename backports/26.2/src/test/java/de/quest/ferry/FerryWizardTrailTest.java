package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

import de.quest.entity.AmbientAdventurerEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class FerryWizardTrailTest {
    @BeforeAll static void registries() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void aNearbyWallShortensBothBeatsOfThePersonalPulse() {
        var world = mock(ServerLevel.class);
        var player = mock(ServerPlayer.class);
        var wizard = mock(AmbientAdventurerEntity.class);
        when(player.getEyeY()).thenReturn(1.62);
        when(wizard.getX()).thenReturn(8.0);
        when(world.clip(any())).thenReturn(new BlockHitResult(new Vec3(1.15, 1.62 - 0.45, 0),
                Direction.WEST, BlockPos.ZERO, false));

        assertTrue(FerryWizard.sendTrail(world, player, wizard, false));
        assertTrue(FerryWizard.sendTrail(world, player, wizard, true));

        for (int count : new int[]{2, 1}) {
            verify(world, times(3)).sendParticles(eq(player), isA(DustParticleOptions.class), eq(true), eq(false),
                    doubleThat(x -> x > 0 && x < 1.15), eq(1.62 - 0.45), eq(0.0), eq(count),
                    eq(0.0), eq(0.06), eq(0.0), eq(0.0));
        }
    }
}
