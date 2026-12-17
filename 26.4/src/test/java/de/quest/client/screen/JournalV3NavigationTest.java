package de.quest.client.screen;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import de.quest.network.Payloads;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

final class JournalV3NavigationTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
    }
    private static Object field(JournalScreen s,String name)throws Exception {
        var f=JournalScreen.class.getDeclaredField(name);f.setAccessible(true);return f.get(s);
    }
    private static JournalScreen screen(int w,int h)throws Exception {
        var c=Component.literal("Saved live quest");
        var d=new JournalScreenData(10,5,2,5,13,0,0,0,0,0,false,false,false,false,false,false,
            true,c,c,false,c,c,false,c,c,false,c,c,false,c,c,false,false,false,false,false,false,false,false,
            List.of(),Component.literal("Village"),new Payloads.NetworkSummaryData(0,0,0,c,c,c),List.of(),List.of());
        var s=new JournalScreen(d);s.width=w;s.height=h;
        var font=mock(Font.class);when(font.width(anyString())).thenAnswer(a->((String)a.getArgument(0)).length()*6);
        var f=Screen.class.getDeclaredField("font");f.setAccessible(true);f.set(s,font);return s;
    }
    private static void click(JournalScreen s,int x,int y)throws Exception {
        int w=(int)field(s,"WINDOW_WIDTH"),h=(int)field(s,"WINDOW_HEIGHT");
        double scale=1/((CompatScreen)s).responsiveDrag(1,w,h);
        assertTrue(s.mouseClicked(new MouseButtonEvent(s.width/2.0+(x-w/2.0)*scale,
            s.height/2.0+(y-h/2.0)*scale,new MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT,0)),false),"click "+x+","+y+" at "+s.width+"x"+s.height);
    }
    @Test void fiveMainTabsAndTwoIconLinksKeepTheExistingPagesReachable()throws Exception {
        try(var client=mockStatic(Minecraft.class);var tour=mockStatic(UiTestTour.class)) {
            var mc=mock(Minecraft.class);when(mc.getSoundManager()).thenReturn(mock(net.minecraft.client.sounds.SoundManager.class));
            client.when(Minecraft::getInstance).thenReturn(mc);
            for(var size:new int[][]{{800,500},{480,270},{320,200}}) {
                var s=screen(size[0],size[1]);
                int tabWidth=(int)field(s,"TAB_WIDTH");
                int spacing=(int)field(s,"TAB_GAP");
                int first=(int)field(s,"TAB_X");
                assertEquals(5,((Object[])field(s,"NAV_SECTIONS")).length);
                assertTrue(tabWidth>=60 && first+5*(tabWidth+spacing)+2*25+spacing<=(int)field(s,"WINDOW_WIDTH")-20);
                click(s,316,31);assertEquals("WORLD",field(s,"section").toString());
                click(s,165,50);assertEquals("TRUST",field(s,"worldPage").toString());
                click(s,60,31);assertEquals("OVERVIEW",field(s,"section").toString());
                click(s,150,161);assertEquals("ATLAS",field(s,"section").toString(),"Discoveries opens the live atlas");
                click(s,60,31);click(s,310,161);assertEquals("WORLD",field(s,"section").toString());
                assertEquals("TRUST",field(s,"worldPage").toString());
                click(s,60,31);click(s,410,248);assertEquals("CHRONICLE",field(s,"section").toString());
                click(s,458,31);assertEquals("CHRONICLE",field(s,"section").toString());
                click(s,485,31);assertEquals("GUIDE",field(s,"section").toString());
                click(s,316,31);assertEquals("TRUST",field(s,"worldPage").toString(),"returning to World preserves its subtab");
            }
            tour.verify(()->UiTestTour.send(any()),never());
        }
    }

    @Test void journeyOpensFromTopNavigationAndAllFivePathsFitAtThreeViewportSizes() throws Exception {
        try (var client = mockStatic(Minecraft.class); var tour = mockStatic(UiTestTour.class)) {
            var mc = mock(Minecraft.class);
            when(mc.getSoundManager()).thenReturn(mock(net.minecraft.client.sounds.SoundManager.class));
            client.when(Minecraft::getInstance).thenReturn(mc);
            for (var size : new int[][]{{800, 500}, {480, 270}, {320, 200}}) {
                var journal = screen(size[0], size[1]);
                journal.updateJourney(new de.quest.network.JourneyPayload(List.of()));
                click(journal, 232, 31);
                assertEquals("JOURNEY", field(journal, "section").toString());
                for (var path : de.quest.network.JourneyPayload.Path.values()) {
                    click(journal, 65 + path.ordinal() * 94, 55);
                    assertEquals(path, field(journal, "journeyPath"));
                }
                click(journal, 60, 31);
                assertEquals("OVERVIEW", field(journal, "section").toString());
            }
            tour.verify(() -> UiTestTour.send(any()), never());
        }
    }
    @Test void journeyProgressKeepsUnknownAndReadyInTheDenominatorOnly() {
        var path = de.quest.network.JourneyPayload.Path.EXPLORER;
        var completed = de.quest.network.JourneyPayload.Status.COMPLETED;
        var ready = de.quest.network.JourneyPayload.Status.READY;
        var unknown = de.quest.network.JourneyPayload.Status.UNKNOWN;
        var rows = List.of(journeyRow(path, completed, "owned"), journeyRow(path, unknown, "unknown"),
                journeyRow(path, ready, "unclaimed"), journeyRow(path, completed, "weekly").recurring());
        var progress = JournalScreen.journeyProgress(rows);
        assertEquals(1, progress.done());
        assertEquals(3, progress.total());
    }

    @Test void requirementClickAndArchiveReturnUseTheExistingJourneyAtEverySize() throws Exception {
        try (var client = mockStatic(Minecraft.class); var tour = mockStatic(UiTestTour.class)) {
            var mc = mock(Minecraft.class);
            when(mc.getSoundManager()).thenReturn(mock(net.minecraft.client.sounds.SoundManager.class));
            client.when(Minecraft::getInstance).thenReturn(mc);
            for (var size : new int[][]{{800, 500}, {480, 270}, {320, 200}}) {
                var journal = screen(size[0], size[1]);
                var path = de.quest.network.JourneyPayload.Path.LEGEND;
                var row = journeyRow(path, de.quest.network.JourneyPayload.Status.COMPLETED, "confirmed")
                        .archived("confirmed").withRequirements(Component.literal("Requirements and evidence"));
                journal.updateJourney(new de.quest.network.JourneyPayload(List.of(row)));
                journal.updateArchive(new de.quest.network.JournalArchivePayload(
                        List.of(new de.quest.network.JournalArchivePayload.Entry("confirmed", Component.literal("Archive proof")))));
                click(journal, 232, 31);
                click(journal, 65 + path.ordinal() * 94, 55);
                click(journal, 120, 156);
                click(journal, 470, 190);
                assertNotNull(((java.util.Map<?, ?>)field(journal, "journeyExpanded")).get(path));
                click(journal, 395, 190);
                assertEquals("QUESTS", field(journal, "section").toString());
                assertEquals(3, field(journal, "questFilter"));
                click(journal, 95, 247);
                assertEquals("JOURNEY", field(journal, "section").toString());
                assertEquals(path, field(journal, "journeyPath"));
                assertNotNull(((java.util.Map<?, ?>)field(journal, "journeyExpanded")).get(path));
            }
            tour.verify(() -> UiTestTour.send(any()), never());
        }
    }

    private static de.quest.network.JourneyPayload.Node journeyRow(de.quest.network.JourneyPayload.Path path,
            de.quest.network.JourneyPayload.Status status, String id) {
        return new de.quest.network.JourneyPayload.Node(path, status, Component.literal(id), Component.empty()).identified(id);
    }
}
