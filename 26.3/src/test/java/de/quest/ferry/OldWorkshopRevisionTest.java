package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class OldWorkshopRevisionTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @EnumSource(Rotation.class)
    void savedWorkshopAndNewSurveyUseSeparateTemplates(Rotation turn) {
        var origin = new BlockPos(11, 71, -400);
        var old = new FerryExpeditions.Layout(origin, origin, turn);
        var stop = FerryExpeditions.Stop.MASTERWORK;
        var name = FerryPlacement.authoredTemplate(stop, FerryExpeditions.Layout.read(old.write()));
        assertEquals("forgotten_kingdom/old_workshop_unreleased_58", name);
        assertNotNull(getClass().getResource("/data/village-quest/structure/" + name + ".nbt"));
        var previous = old.write();
        previous.putInt("structureRevision", 1);
        var reread = FerryExpeditions.Layout.read(previous);
        assertEquals("forgotten_kingdom/old_workshop_unreleased_59", FerryPlacement.authoredTemplate(stop, reread));
        assertNotNull(getClass().getResource("/data/village-quest/structure/forgotten_kingdom/old_workshop_unreleased_59.nbt"));
        previous.putInt("structureRevision", 2);
        assertEquals("forgotten_kingdom/old_workshop",
                FerryPlacement.authoredTemplate(stop, FerryExpeditions.Layout.read(previous)));
    }
}
