package de.quest.client.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

final class QuestArtworkTest {
    @Test void frozenRewardKeysUseTheSameFamilyAsTheAcceptedQuest() {
        assertEquals(QuestArtwork.Motif.FORGE, QuestArtwork.forQuest("daily:SMITH_SMELTING", null).orElseThrow());
        assertEquals(QuestArtwork.Motif.BAKEHOUSE, QuestArtwork.forQuest("weekly:BAKEHOUSE_STOCK", null).orElseThrow());
        assertTrue(QuestArtwork.forQuest("daily:EXTERNAL", null).isEmpty());
    }
    @Test void dailyAndWeeklyShareCraftFamiliesWithoutLocalizedWordMatching() {
        assertEquals(QuestArtwork.Motif.BAKEHOUSE, motif("daily.wheat"));
        assertEquals(QuestArtwork.Motif.BAKEHOUSE, motif("weekly.bakehouse"));
        assertEquals(QuestArtwork.Motif.FORGE, motif("daily.smelt"));
        assertEquals(QuestArtwork.Motif.FORGE, motif("weekly.smith"));
        for (String localized : List.of("Backstubenhilfe", "Bakehouse Help", "Ayuda en la panadería")) {
            assertTrue(QuestArtwork.forComponent(Component.literal(localized)).isEmpty());
        }
    }

    @Test void titleSurvivesTranslatableWrappersAndStyledSiblings() {
        var title = Component.translatable("quest.village-quest.daily.wood.title");
        assertEquals(QuestArtwork.Motif.WORKSHOP, QuestArtwork.forComponent(
                Component.translatable("screen.village-quest.journal.next", title)).orElseThrow());
        assertEquals(QuestArtwork.Motif.WORKSHOP, QuestArtwork.forComponent(
                Component.literal("Quest: ").append(title)).orElseThrow());
    }

    @Test void realContractIdentityWinsOverMisleadingNamesOrDisplayFallbacks() {
        assertEquals(QuestArtwork.Motif.WATCH, QuestArtwork.forQuest("wool_before_rain",
                Component.translatable("quest.village-quest.daily.wool.title")).orElseThrow());
        assertEquals(QuestArtwork.Motif.WATCH, motif("pilgrim.contract.quench_for_the_hall"));
        assertEquals(QuestArtwork.Motif.WORKSHOP, QuestArtwork.forQuest("daily_first_WOODCUTTING",
                Component.empty()).orElseThrow());
        assertEquals(QuestArtwork.Motif.NETHER, motif("pilgrim.contract.ash_on_the_pass"));
        assertEquals(QuestArtwork.Motif.END, motif("pilgrim.contract.stillness_beyond_the_gate"));
    }

    @Test void storyChapterDoesNotShowAnOperatingForgeOrSpoilUnknownContent() {
        var quiet = motif("story.silent_forge.chapter_2");
        assertEquals(QuestArtwork.Motif.SILENT_FORGE, quiet);
        assertTrue(quiet.hasIllustration());
        assertEquals(QuestArtwork.Motif.FAILING_HARVEST, motif("story.failing_harvest"));
        assertTrue(QuestArtwork.forComponent(Component.translatable(
                "quest.village-quest.story.external_story.chapter_1.title")).isEmpty());
        assertTrue(QuestArtwork.forQuest(null, null).isEmpty());
    }

    @Test void everyMotifHasRealSmallAndSeparateLargePngs() throws IOException {
        for (var motif : QuestArtwork.Motif.values()) {
            assertTrue(motif.hasIllustration(), motif + " has unfinished artwork");
            var small = load(motif.smallTexture().getPath());
            var large = load(motif.largeTexture().getPath());
            assertEquals(64, small.getWidth()); assertEquals(24, small.getHeight());
            assertEquals(192, large.getWidth()); assertEquals(72, large.getHeight());
            boolean distinct = false;
            for (int y = 0; y < 72; y++) for (int x = 0; x < 192; x++) {
                distinct |= large.getRGB(x, y) != small.getRGB(x / 3, y / 3);
            }
            assertTrue(distinct, motif + " needs a separately authored preview, not a 3x copy");
        }
    }

    @Test void crownChapterOfferAndJournalLabelResolveTheSameArtwork() {
        var arc = Component.translatable("quest.village-quest.story.crowns_and_compacts.title");
        var motifs = List.of(QuestArtwork.Motif.COMPACTS_MEETING, QuestArtwork.Motif.COMPACTS_CHARTER,
                QuestArtwork.Motif.COMPACTS_WAYPOST, QuestArtwork.Motif.COMPACTS_CORONATION);
        for (int chapter = 1; chapter <= motifs.size(); chapter++) {
            var subtitle = Component.translatable("screen.village-quest.questmaster.subtitle.story_chapter", chapter);
            var chapterTitle = Component.translatable("quest.village-quest.story.crowns_and_compacts.chapter_" + chapter + ".title");
            var journal = Component.translatable("text.village-quest.story.chapter_label", chapter, chapterTitle);
            assertEquals(motifs.get(chapter - 1), QuestArtwork.forOffer("story_crowns_and_compacts", arc, subtitle).orElseThrow());
            assertEquals(motifs.get(chapter - 1), QuestArtwork.forComponent(journal).orElseThrow());
        }
        assertEquals(QuestArtwork.Motif.RAPHAEL_NOTEBOOK, motif("raphael"));
    }

    @Test void expeditionAndPublishedStoryTitlesSelectTheirOwnArt() {
        assertEquals(QuestArtwork.Motif.FERRY_ROAD, QuestArtwork.forQuest("special:ferry_adventure", null).orElseThrow());
        assertEquals(QuestArtwork.Motif.RUNE_WIZARD, QuestArtwork.forQuest("special:ferry_wizard", null).orElseThrow());
        assertEquals(QuestArtwork.Motif.NELA, artworkTitle("message.village-quest.living_world_ii.nela.title"));
        assertEquals(QuestArtwork.Motif.BERA, artworkTitle("message.village-quest.living_world_ii.bera.title"));
        assertEquals(QuestArtwork.Motif.TARIN, artworkTitle("message.village-quest.living_world_ii.tarin.title"));
        assertEquals(QuestArtwork.Motif.MARKET_STORY, artworkTitle("message.village-quest.market_story.title"));
        assertEquals(QuestArtwork.Motif.NOTICE_POST_STORY, artworkTitle("message.village-quest.notice_post_story.title"));
        assertEquals(QuestArtwork.Motif.REGIONAL_ROAD, artworkTitle("message.village-quest.regional_road.title"));
        assertEquals(QuestArtwork.Motif.REGIONAL_SUPPLY, artworkTitle("message.village-quest.regional_supply.title"));
        assertEquals(QuestArtwork.Motif.REGIONAL_MASONS, artworkTitle("message.village-quest.regional_masons.title"));
        assertEquals(QuestArtwork.Motif.PROMISE, artworkTitle("message.village-quest.promise.title"));
        assertEquals(QuestArtwork.Motif.ROAD_OF_CONCORD, artworkTitle("screen.village-quest.compacts.project.road_pair"));
        assertEquals(QuestArtwork.Motif.COMPACT_KNOWLEDGE, artworkTitle("screen.village-quest.compacts.project.knowledge_pair"));
        assertEquals(QuestArtwork.Motif.COMPACT_STORES, artworkTitle("screen.village-quest.compacts.project.supply_pair"));
        assertEquals(QuestArtwork.Motif.COMPACT_PEACE, artworkTitle("screen.village-quest.compacts.project.peace_pair"));
    }

    private static QuestArtwork.Motif artworkTitle(String key) {
        return QuestArtwork.forComponent(Component.translatable(key)).orElseThrow();
    }

    @Test void smithyThumbnailExcludesTheBakedPaleStripe() throws IOException {
        var texture = QuestArtwork.Motif.FORGE.smallTexture();
        var area = QuestArtwork.contentArea(texture);
        var image = load(texture.getPath());
        for (int y = area.y(); y < area.y() + area.height(); y++) {
            long pale = 0;
            for (int x = area.x(); x < area.x() + area.width(); x++) {
                int color = image.getRGB(x, y);
                if (((color >>> 16) & 255) > 205 && ((color >>> 8) & 255) > 205 && (color & 255) > 205) pale++;
            }
            assertTrue(pale < area.width(), "full-width pale matte must not enter the thumbnail");
        }
    }

    @Test void coalQuestMineArtworkHasNoPaleMatteAlongAnyContentEdge() throws IOException {
        assertEquals(QuestArtwork.Motif.MINE, motif("daily.coal"));
        for (var texture : List.of(QuestArtwork.Motif.MINE.smallTexture(), QuestArtwork.Motif.MINE.largeTexture())) {
            var area = QuestArtwork.contentArea(texture);
            var image = load(texture.getPath());
            assertTrue(area.x() >= 0 && area.y() >= 0);
            assertTrue(area.x() + area.width() <= image.getWidth());
            assertTrue(area.y() + area.height() <= image.getHeight());
            for (int edge = 0; edge < 4; edge++) {
                int length = edge < 2 ? area.width() : area.height();
                int matte = 0;
                for (int i = 0; i < length; i++) {
                    int x = area.x() + (edge < 2 ? i : edge == 2 ? 0 : area.width() - 1);
                    int y = area.y() + (edge >= 2 ? i : edge == 0 ? 0 : area.height() - 1);
                    int rgb = image.getRGB(x, y);
                    int r = (rgb >>> 16) & 255, g = (rgb >>> 8) & 255, b = rgb & 255;
                    // The authored pale backing is approximately (250, 240, 220).
                    if (r >= 240 && g >= 230 && b >= 205) matte++;
                }
                assertTrue(matte <= length * .05, texture + " edge " + edge + " still contains pale matting");
            }
        }
    }

    private static QuestArtwork.Motif motif(String suffix) {
        return QuestArtwork.forComponent(Component.translatable(
                "quest.village-quest." + suffix + ".title")).orElseThrow();
    }

    private static java.awt.image.BufferedImage load(String path) throws IOException {
        try (var in = QuestArtworkTest.class.getResourceAsStream("/assets/village-quest/" + path)) {
            assertNotNull(in, path);
            var image = ImageIO.read(in);
            assertNotNull(image, path);
            return image;
        }
    }
}
