package de.quest.client.screen;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.Test;

class AtlasViewportTest {
    @Test void fractionalPanelTransformPreviouslyAllowedClipToBleedPastTheLeftEdge() {
        var viewport = AtlasViewport.at(30, 65, 470, 168, -81.4, -19.2);
        var pose = new Matrix3x2f().translate(0.7f, 0.4f).scale(0.8f);
        var old = new ScreenRectangle(30, 65, 470, 168).transformAxisAligned(pose);
        var safe = viewport.markerScissor(pose);
        assertEquals(24, old.left());
        assertEquals(25, safe.left());
        assertEquals(400, safe.right());
        assertTrue(safe.top() >= 52.4f);
        assertTrue(safe.bottom() <= 186.8f);
    }

    @Test void panningUpdatesTextureAndMarkerTogetherAndClipsFogAtAllEdges() {
        for (var offsets : new double[][]{{0,0},{-1.6,-2.6},{-309.2,-221.8},{-42.7,-109.4},{-11.2,-2.3}}) {
            var view=AtlasViewport.at(25,64,470,168,offsets[0],offsets[1]);
            assertEquals(.5f,view.u(view.markerX(.5f)));
            assertEquals(.5f,view.v(view.markerY(.5f)));
            assertTrue(view.u(view.x())>=0 && view.u(view.right())<=1);
            assertTrue(view.v(view.y())>=0 && view.v(view.bottom())<=1);
            assertEquals(new ScreenRectangle(25,64,4,2),view.clip(21,62,29,66));
            assertEquals(new ScreenRectangle(490,230,5,2),view.clip(490,230,500,240));
            assertEquals(0,view.clip(1,80,10,90).width());
        }
    }
}
