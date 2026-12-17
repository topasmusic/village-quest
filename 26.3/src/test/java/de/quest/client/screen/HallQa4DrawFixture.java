package de.quest.client.screen;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.GuiGraphics;
import de.quest.client.render.HallRenderer;
import de.quest.client.screen.JournalV3RenderPreviewTest.Canvas;
import net.minecraft.client.gui.components.Button;
import de.quest.hall.HallPlan;
import de.quest.hall.HallPlannerDrawFixture;
import de.quest.hall.HallService;
import de.quest.network.HallPayload;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.Vec3;

/** QA4 frames use the live draw methods, window dimensions and server proposal geometry. */
final class HallQa4DrawFixture {
    private HallQa4DrawFixture() {}

    static void capture(Path output, String locale, int profile, Minecraft client, Font font) throws Exception {
        String suffix = profile==0 ? "-auto" : profile==3 ? "-narrow" : "";
        var plan = HallPlannerDrawFixture.planner();
        var planner = new HallExpansionScreen(null, plan);
        var plannerFrame = frame(profile);
        setup(planner, plannerFrame, client, font);
        planner.init();
        var confirm = HallService.text("planner.confirm");
        assertFalse(button(planner, confirm).active);
        @SuppressWarnings("unchecked")
        var markers = (Map<String, int[]>) field(HallExpansionScreen.class, "markers").get(planner);
        for (var state : List.of("free", "built", "reserved", "blocked", "unloaded")) {
            String id = switch (state) {
                case "free" -> "east";
                case "built" -> "west";
                case "reserved" -> "rear";
                case "blocked" -> "east_choir";
                default -> "west_choir";
            };
            var point = markers.get(id);
            assertTrue(planner.handleMouseClicked(new MouseButtonEvent(point[0], point[1],
                    new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)), false), id);
            assertEquals(state.equals("free"), button(planner, confirm).active, state);
            plannerFrame = frame(profile);
            planner.render(plannerFrame.graphics(), 0, 0, 0);
            VqQaGalleryRenderTest.assertConstructionFrame(plannerFrame,locale+" planner "+state+suffix);
            var reason = plan.sockets().stream().filter(socket -> socket.id().equals(id)).findFirst().orElseThrow().reason();
            assertCompleteText(plannerFrame, reason);
            for (var connection : List.of("east", "west", "rear"))
                assertTrue(plannerFrame.renderedText.stream().anyMatch(text ->
                        text.endsWith(HallService.text("planner.connection."+connection).getString())), connection);
            write(output, plannerFrame, locale + "-qa4-planner-" + state + suffix);
        }

        var id = new UUID(0, 48);
        var brick = Identifier.withDefaultNamespace("stone_bricks");
        var plank = Identifier.withDefaultNamespace("dark_oak_planks");
        var entries = List.of(
                line(1, "block.village-quest.memory_stone", null, false),
                line(2, "block.village-quest.exhibit_plinth", null, false),
                line(3, "block.minecraft.stone_bricks", brick, true),
                line(4, "block.minecraft.dark_oak_planks", plank, true),
                line(5, "block.minecraft.lectern", null, false));
        var stock = Map.of(brick, 4, plank, 8);
        var paid = Map.of(brick, 1, plank, 1);
        var repair = new HallRestorationScreen(null, new HallPayload.Restoration(
                id, HallPlan.Kind.GREAT_HALL, true, entries, List.of(), stock, Map.of(), false));
        var repairFrame = frame(profile);
        setup(repair, repairFrame, client, font);
        @SuppressWarnings("unchecked")
        var selected = (Set<Integer>) field(HallRestorationScreen.class, "selected").get(repair);
        selected.addAll(List.of(3, 4));
        repair.init();
        assertTrue(button(repair, HallService.text("restoration.repair_selected")).active);
        assertTrue(button(repair, HallService.text("restoration.repair_all",2)).active);
        repair.render(repairFrame.graphics(), 0, 0, 0);
        VqQaGalleryRenderTest.assertConstructionFrame(repairFrame,locale+" restoration"+suffix);
        assertCompleteText(repairFrame, HallService.text("restoration.conflicts",3));
        write(output, repairFrame, locale + "-qa4-repair-selection" + suffix);
        repair.update(new HallPayload.Restoration(
                id, HallPlan.Kind.GREAT_HALL, true, entries, List.of(3, 4), Map.of(), paid, false));
        assertTrue(button(repair, HallService.text("restoration.begin")).active);
        repairFrame = frame(profile);
        repair.render(repairFrame.graphics(), 0, 0, 0);
        write(output, repairFrame, locale + "-qa4-repair-paid" + suffix);
        if (profile != 0) captureHud(output, locale, profile==3, suffix, client);
    }

    private static void captureHud(Path output, String locale, boolean narrow, String suffix, Minecraft client)
            throws Exception {
        var gui = mock(Gui.class);
        var world = mock(ClientLevel.class);
        var player = mock(LocalPlayer.class);
        var options = mock(Options.class, RETURNS_DEEP_STUBS);
        when(options.chatWidth().get()).thenReturn(.35);
        when(options.chatHeightUnfocused().get()).thenReturn(.35);
        when(player.position()).thenReturn(new Vec3(.5, .5, .5));
        field(Gui.class, "hud").set(gui, mock(Hud.class));
        field(Minecraft.class, "gui").set(client, gui);
        field(Minecraft.class, "level").set(client, world);
        field(Minecraft.class, "player").set(client, player);
        field(Minecraft.class, "options").set(client, options);
        field(Options.class, "keyUse").set(options, key("RMB"));
        field(HallRenderer.class, "rotateKey").set(null, key("R"));
        field(HallRenderer.class, "confirmKey").set(null, key("Enter"));
        field(HallRenderer.class, "visibilityKey").set(null, key(narrow ? "Mouse Button 5" : "H"));
        field(HallRenderer.class, "exitKey").set(null, key("Esc"));
        field(HallRenderer.class, "cancelKey").set(null, key("Del"));
        var draw = HallRenderer.class.getDeclaredMethod("hint", GuiGraphics.class);
        draw.setAccessible(true);
        try {
            for (var mode : List.of(HallPayload.PreviewMode.VISIBLE, HallPayload.PreviewMode.HIDDEN)) {
                HallRenderer.preview(client, new HallPayload.Preview(mode, HallPlan.Kind.GREAT_HALL, BlockPos.ZERO,
                        Rotation.NONE, 0, HallService.text("planner.free"), Optional.empty()));
                var hud = frame(narrow ? 3 : 2);
                var graphics = hud.graphics();
                graphics.fill(0, 0, hud.image.getWidth(), hud.image.getHeight(), 0xff445e56);
                draw.invoke(null, graphics);
                assertTrue(hud.renderedText.contains(HallService.text("placement.controls").getString()),
                        locale + suffix + ": controls were hidden");
                assertTrue(hud.renderedText.contains("Esc"));
                assertEquals(mode == HallPayload.PreviewMode.VISIBLE, hud.renderedText.contains("Enter"));
                write(output, hud, locale + "-qa4-hud-" + mode.name().toLowerCase(java.util.Locale.ROOT) + suffix);
            }
        } finally {
            field(HallRenderer.class, "draft").set(null, null);
            for (var name : List.of("gui", "level", "player", "options")) field(Minecraft.class, name).set(client, null);
        }
    }

    private static HallPayload.RepairLine line(int index, String name, Identifier material, boolean available) {
        return new HallPayload.RepairLine(index, new BlockPos(100 + index, 70, 100),
                Component.translatable(name), Optional.ofNullable(material), available);
    }

    private static KeyMapping key(String binding) {
        var key = mock(KeyMapping.class);
        when(key.getTranslatedKeyMessage()).thenReturn(Component.literal(binding));
        return key;
    }

    private static Button button(Screen screen, Component name) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.getMessage().getString().equals(name.getString())).findFirst().orElseThrow();
    }

    private static Canvas frame(int profile) {
        return switch (profile) {
            case 0 -> new Canvas(320,240);
            case 3 -> new Canvas(390,245);
            default -> new Canvas(683,364);
        };
    }

    private static void setup(Screen screen, Canvas canvas, Minecraft client, Font font) throws Exception {
        screen.width = canvas.image.getWidth();
        screen.height = canvas.image.getHeight();
        field(Screen.class, "minecraft").set(screen, client);
        field(Screen.class, "font").set(screen, font);
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void write(Path output, Canvas canvas, String name) throws Exception {
        assertFalse(canvas.renderedText.isEmpty(), name);
        for (var text : canvas.renderedText)
            assertFalse(text.contains(".village-quest."), name + " contains an unresolved translation: " + text);
        ImageIO.write(canvas.image, "png", output.resolve(name + ".png").toFile());
    }

    private static void assertCompleteText(Canvas canvas, Component expected) {
        assertTrue(String.join(" ", canvas.renderedText).contains(expected.getString()), expected.getString());
    }
}
