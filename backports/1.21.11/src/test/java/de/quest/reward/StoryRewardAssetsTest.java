package de.quest.reward;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.block.model.SimpleUnbakedGeometry;
import net.minecraft.core.Direction;
import org.joml.Vector3fc;
import org.junit.jupiter.api.Test;

final class StoryRewardAssetsTest {
    @Test void everyUniqueRewardHasAnIconModelAndFourLocalizedNamesAndLore() throws Exception {
        var assets = "/assets/village-quest/";
        for (var reward : StoryReward.values()) {
            if (reward.kind() == StoryReward.Kind.MONEY || reward.kind() == StoryReward.Kind.FOOD) continue;
            var id = reward.id();
            try (var stream = required(assets + "textures/item/" + id + ".png")) {
                var icon = ImageIO.read(stream);
                assertEquals(32, icon.getWidth(), id);
                assertEquals(32, icon.getHeight(), id);
                assertTrue(icon.getColorModel().hasAlpha(), id);
            }
            try (var item = required(assets + "items/" + id + ".json");
                 var model = required(assets + "models/item/" + id + ".json")) {
                assertTrue(JsonParser.parseReader(new InputStreamReader(item, StandardCharsets.UTF_8)).getAsJsonObject().has("model"));
                var geometry = JsonParser.parseReader(new InputStreamReader(model, StandardCharsets.UTF_8)).getAsJsonObject();
                assertTrue(geometry.has("textures") || geometry.has("parent"), id);
            }
            if (reward.placeable()) {
                try (var state = required(assets + "blockstates/" + id + ".json");
                     var loot = required("/data/village-quest/loot_table/blocks/" + id + ".json")) {
                    assertTrue(JsonParser.parseReader(new InputStreamReader(state, StandardCharsets.UTF_8)).getAsJsonObject().has("variants"));
                    var table = new String(loot.readAllBytes(), StandardCharsets.UTF_8);
                    assertTrue(table.contains("village-quest:" + id), id);
                    assertTrue(table.contains("minecraft:custom_data"), id);
                }
            }
        }
        for (var locale : List.of("de_de", "en_us", "es_es", "fr_fr")) {
            try (var stream = required(assets + "lang/" + locale + ".json")) {
                var keys = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                for (var reward : StoryReward.values()) {
                    String domain = reward.placeable() ? "block.village-quest." : "item.village-quest.";
                    var id = reward.id();
                    if (reward.kind() == StoryReward.Kind.MONEY || reward.kind() == StoryReward.Kind.FOOD) {
                        assertTrue(keys.has("quest.village-quest.reward." + id), locale + " " + id);
                        continue;
                    }
                    assertTrue(keys.has(domain + id), locale + " " + id);
                    assertTrue(keys.has("item.village-quest." + id + ".lore"), locale + " " + id);
                }
            }
        }
        try (var crown = required(assets + "models/item/compact_crown_worn.json")) {
            assertTrue(JsonParser.parseReader(new InputStreamReader(crown, StandardCharsets.UTF_8)).getAsJsonObject().has("elements"));
        }
    }

    @Test void crownFaceUvsStayWithinTheSpriteWhenMinecraftBakesTheModel() throws Exception {
        String path = "/assets/village-quest/models/item/compact_crown_worn.json";
        try (var source = required(path); var reader = new InputStreamReader(source, StandardCharsets.UTF_8)) {
            var geometry = assertInstanceOf(SimpleUnbakedGeometry.class, BlockModel.fromStream(reader).geometry());
            var defaultUv = FaceBakery.class.getDeclaredMethod("defaultFaceUV", Vector3fc.class, Vector3fc.class, Direction.class);
            assertTrue(defaultUv.trySetAccessible());
            for (var element : geometry.elements()) {
                for (var entry : element.faces().entrySet()) {
                    var uv = entry.getValue().uvs();
                    if (uv == null) {
                        uv = (BlockElementFace.UVs) defaultUv.invoke(null, element.from(), element.to(), entry.getKey());
                    }
                    assertTrue(uv.minU() >= 0 && uv.minV() >= 0 && uv.maxU() <= 16 && uv.maxV() <= 16,
                            element.from() + " " + entry.getKey() + " " + uv);
                }
            }
        }
    }
    @Test void bothCrownModelsUseOnlyTexturesInTheItemAtlas() throws Exception {
        String assets = "/assets/village-quest/";
        var models = List.of("compact_crown", "compact_crown_worn");
        for (String model : models) {
            var textures = json(assets + "models/item/" + model + ".json").getAsJsonObject("textures");
            assertFalse(textures.entrySet().isEmpty(), model);
            for (var entry : textures.entrySet()) {
                String sprite = entry.getValue().getAsString();
                if (sprite.startsWith("#")) {
                    assertTrue(textures.has(sprite.substring(1)), model + " references " + sprite);
                    continue;
                }
                String prefix = "village-quest:item/";
                assertTrue(sprite.startsWith(prefix), model + " mixes the item atlas with " + sprite);
                try (var texture = required(assets + "textures/item/" + sprite.substring(prefix.length()) + ".png")) {
                    assertNotNull(ImageIO.read(texture), sprite);
                }
            }
        }
    }

    @Test void theDrawingSamplesParchmentAcrossTheSeamsInBothViews() throws Exception {
        String assets = "/assets/village-quest/";
        var inventory = json(assets + "models/item/framed_ruin_drawing.json");
        assertEquals("village-quest:block/framed_ruin_drawing", inventory.get("parent").getAsString());
        var frame = json(assets + "models/block/framed_ruin_drawing.json");
        var uv = frame.getAsJsonArray("elements").asList().stream()
                .map(element -> element.getAsJsonObject().getAsJsonObject("faces"))
                .map(faces -> faces.getAsJsonObject("south"))
                .filter(face -> face != null && face.get("texture").getAsString().equals("#front"))
                .map(face -> face.getAsJsonArray("uv").toString()).toList();
        assertTrue(uv.contains("[3.5,4.0,4.0,11.5]"));
        assertTrue(uv.contains("[12.0,4.5,12.5,11.0]"));
        assertTrue(uv.contains("[3.5,4.0,12.5,11.5]"));
        assertFalse(uv.contains("[0,0,16,16]"));
    }

    @Test void standingProjectRewardsUseOneTextureAtlas() throws Exception {
        String root = "/assets/village-quest/";
        for (String id : List.of("royal_supply_chest", "peace_banner")) {
            var textures = json(root + "models/block/" + id + ".json").getAsJsonObject("textures");
            assertEquals("village-quest:block/compact_crown_foil", textures.get("brass").getAsString());
            for (var entry : textures.entrySet()) {
                assertFalse(entry.getValue().getAsString().startsWith("village-quest:item/"), id + " " + entry.getKey());
            }
        }
        try (var foil = required(root + "textures/block/compact_crown_foil.png")) {
            assertNotNull(ImageIO.read(foil));
        }
    }

    @Test void crownGemFacesForwardAndWaystoneUsesTheSharedCarvedGeometry() throws Exception {
        String assets="/assets/village-quest/";
        var crown=json(assets+"models/item/compact_crown_worn.json");
        var gem=crown.getAsJsonArray("elements").asList().stream().map(element->element.getAsJsonObject())
                .map(element->element.getAsJsonObject("faces"))
                .filter(faces->faces.has("south") && faces.getAsJsonObject("south").get("texture").getAsString().equals("#gem"))
                .findFirst().orElseThrow();
        assertFalse(gem.has("north"));
        var model=json(assets+"models/block/concord_waystone.json");
        assertTrue(model.getAsJsonArray("elements").size()>8);
        var states=json(assets+"blockstates/concord_waystone.json").getAsJsonObject("variants");
        assertEquals(28,states.size());
        for (int crest=1;crest<=6;crest++) {
            var variant=json(assets+"models/block/concord_waystone_"+crest+".json");
            assertEquals("village-quest:block/concord_waystone",variant.get("parent").getAsString());
            try (var texture=required(assets+"textures/block/waystone_crest_"+crest+".png")) {
                assertEquals(16,ImageIO.read(texture).getWidth());
            }
        }
    }

    private static com.google.gson.JsonObject json(String path) throws Exception {
        try (var source=required(path)) {
            return JsonParser.parseReader(new InputStreamReader(source,StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static java.io.InputStream required(String path) {
        return java.util.Objects.requireNonNull(StoryRewardAssetsTest.class.getResourceAsStream(path), path);
    }
}
