package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class CargoLandingRevisionTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @EnumSource(Rotation.class)
    void validWaterfrontSurveyAndOldReservationResolveTheirOwnTemplates(Rotation turn) {
        var inverse = Rotation.values()[(4-turn.ordinal())%4];
        var fresh = FerryTerrain.cargo(BlockPos.ZERO, pos -> pos.rotate(inverse).getZ() < 6
                ? new FerryTrialStructure.Surface(63, true, true)
                : new FerryTrialStructure.Surface(64, false, false), -64, 320);
        assertNotNull(fresh);
        assertEquals(turn, fresh.rotation());
        var old = new FerryExpeditions.Layout(fresh.origin(), fresh.companion(), fresh.rotation());
        var stop = FerryExpeditions.Stop.CARGO;
        assertEquals("forgotten_kingdom/lost_cargo_unreleased_57",
                FerryPlacement.authoredTemplate(stop, FerryExpeditions.Layout.read(old.write())));
        var prior = old.write();
        prior.putInt("structureRevision", 1);
        assertEquals("forgotten_kingdom/lost_cargo_unreleased_58",
                FerryPlacement.authoredTemplate(stop, FerryExpeditions.Layout.read(prior)));
        assertNotNull(getClass().getResource("/data/village-quest/structure/forgotten_kingdom/lost_cargo_unreleased_58.nbt"));
        prior.putInt("structureRevision",FerryExpeditions.Layout.POLISHED_STRUCTURE_REVISION);
        assertEquals("forgotten_kingdom/lost_cargo",FerryPlacement.authoredTemplate(stop,FerryExpeditions.Layout.read(prior)));
        assertEquals(FerryExpeditions.Layout.EARTHWORK_STRUCTURE_REVISION,fresh.structureRevision());
        assertEquals("forgotten_kingdom/lost_cargo_supply",FerryPlacement.authoredTemplate(stop,FerryExpeditions.Layout.read(fresh.write())));
    }
    @Test
    void aCentralWaterPocketCannotStandInForAnOpenPierBerth() {
        var site = FerryTerrain.cargo(BlockPos.ZERO, pos ->
                pos.getZ() < 6 && Math.abs(pos.getX()) < 2
                        ? new FerryTrialStructure.Surface(63, true, true)
                        : new FerryTrialStructure.Surface(64, false, false), -64, 320);
        assertNull(site);
    }

    @Test
    void surveySkipsABerthWithNoLevelDryLandExit() {
        var site = FerryTerrain.cargo(BlockPos.ZERO, pos -> {
            int z = pos.getZ();
            if (z < 6) return new FerryTrialStructure.Surface(63, true, true);
            return new FerryTrialStructure.Surface(z >= 22 ? 65 : 64, false, false);
        }, -64, 320);
        assertNotNull(site);
        assertEquals(Rotation.NONE, site.rotation());
        assertEquals(-6, site.origin().getZ());
    }
}
