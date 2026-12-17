package de.quest.client.screen;

import static org.mockito.Mockito.*;
import de.quest.client.compat.GuiGraphics;
import de.quest.network.BuildingPayloads;
import de.quest.network.Payloads;
import de.quest.network.CaravanTradePayload;
import de.quest.network.HallPayload;
import de.quest.network.InnQuestChoicesPayload;
import de.quest.network.OdranDialogPayload;
import de.quest.network.PhaseBNotebookPayload;
import de.quest.network.RuneSightPayload;
import de.quest.network.StoryRewardOverviewPayload;
import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import de.quest.hall.HallPlan;
import de.quest.client.hud.QuestTrackerHud;
import de.quest.client.ui.ConstructionPreview;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import java.util.List;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import de.quest.client.screen.JournalV3RenderPreviewTest.Canvas;
import java.awt.image.BufferedImage;
import net.minecraft.util.FormattedCharSequence;

/** Captures the QA handoff screens using the production draw calls and local fixtures. */
final class VqQaGalleryRenderTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrap() { JournalV3RenderPreviewTest.bootstrap(); }

    @Test void exportCompletionAndExpeditionScreensFromProductiveDrawCommands() throws Exception {
        var output=Path.of("build/reports/qa-36-preview");
        Files.createDirectories(output);
        var progressLog=output.resolve("draws.log");
        Files.writeString(output.resolve("qa8-preview-budget.csv"),"frame,uploads_active,rgba_bytes\n");
        Files.writeString(progressLog,"Planning hall fixtures\n");
        var previous=Language.getInstance();
        var oldRune=de.quest.registry.ModItems.RUNE_CIRCLET;
        var oldComponents=Items.GOLDEN_HELMET.components();
        de.quest.registry.ModItems.RUNE_CIRCLET=Items.GOLDEN_HELMET;
        var rune=Identifier.parse("village-quest:rune_circlet");
        Items.GOLDEN_HELMET.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE,1).set(DataComponents.ITEM_MODEL,rune)
                .set(DataComponents.ITEM_NAME,Component.translatable("item.village-quest.rune_circlet")).build());
        var offlineHallPlans=offlineHallPlans();
        scaffoldEvidence(output,offlineHallPlans);
        Files.writeString(progressLog,"Loaded hall fixtures\n",StandardOpenOption.APPEND);
        var uploads = new int[1];
        try (var game=mockStatic(Minecraft.class);
             var tour=mockStatic(UiTestTour.class);
             var tutorial=mockStatic(de.quest.client.ui.InventoryJournalTutorialState.class);
             var maps=mockStatic(de.quest.client.ui.SurfaceMapRenderer.class);
             var hallPlans=mockStatic(HallPlan.class);
             var textures=mockConstruction(DynamicTexture.class,(texture, args) -> {
                 var pixels = new NativeImage((int)args.arguments().get(1),(int)args.arguments().get(2),false);
                 String name = ((java.util.function.Supplier<?>)args.arguments().getFirst()).get().toString();
                 when(texture.getPixels()).thenReturn(pixels);
                 doAnswer(call -> {
                     uploads[0]++;
                     var image = new BufferedImage(pixels.getWidth(),pixels.getHeight(),BufferedImage.TYPE_INT_ARGB);
                     image.setRGB(0,0,image.getWidth(),image.getHeight(),pixels.getPixels(),0,image.getWidth());
                     Canvas.textures.put(name,image);
                     return null;
                 }).when(texture).upload();
                 doAnswer(call -> { pixels.close(); Canvas.textures.remove(name); return null; }).when(texture).close();
             })) {
            for(var plan:offlineHallPlans) {
                hallPlans.when(()->HallPlan.get(plan.kind())).thenReturn(plan);
                hallPlans.when(()->HallPlan.forVersion(plan.kind(),plan.version())).thenReturn(plan);
            }
            var minecraft=mock(Minecraft.class);
            game.when(Minecraft::getInstance).thenReturn(minecraft);
            when(minecraft.textInputManager()).thenReturn(mock(com.mojang.blaze3d.platform.TextInputManager.class));
            when(minecraft.getLastInputType()).thenReturn(net.minecraft.client.InputType.MOUSE);
            when(minecraft.getSoundManager()).thenReturn(mock(net.minecraft.client.sounds.SoundManager.class));
            var manager = mock(TextureManager.class);
            var registered = new HashMap<Identifier, DynamicTexture>();
            doAnswer(call -> {
                var previousTexture = registered.put(call.getArgument(0),call.getArgument(1));
                if (previousTexture != null) previousTexture.close();
                return null;
            }).when(manager).register(any(Identifier.class),any(DynamicTexture.class));
            doAnswer(call -> {
                registered.remove(call.getArgument(0)).close();
                return null;
            }).when(manager).release(any(Identifier.class));
            when(minecraft.getTextureManager()).thenReturn(manager);
            var oldCrown=de.quest.registry.ModItems.CROWN;
            var oldSilver=de.quest.registry.ModItems.SILVERMARK;
            de.quest.registry.ModItems.CROWN=Items.GOLD_NUGGET;
            de.quest.registry.ModItems.SILVERMARK=Items.IRON_NUGGET;
            tour.when(UiTestTour::active).thenReturn(true);
            var font=mock(Font.class);
            when(font.width(anyString())).thenAnswer(a->((String)a.getArgument(0)).length()*6);
            when(font.width(any(FormattedText.class))).thenAnswer(a->((FormattedText)a.getArgument(0)).getString().length()*6);
            when(font.plainSubstrByWidth(anyString(),anyInt())).thenAnswer(a->{
                String value=a.getArgument(0);int room=a.getArgument(1);
                return value.substring(0,Math.min(value.length(),Math.max(0,room/6)));
            });
            when(font.plainSubstrByWidth(anyString(),anyInt(),anyBoolean())).thenAnswer(a->{
                String value=a.getArgument(0);int room=a.getArgument(1);
                boolean reverse=a.getArgument(2);
                int count=Math.min(value.length(),Math.max(0,room/6));
                return reverse?value.substring(value.length()-count):value.substring(0,count);
            });
            when(font.split(any(FormattedText.class),anyInt())).thenAnswer(a->{
                var value=((FormattedText)a.getArgument(0)).getString();
                var lines=de.quest.client.ui.VillageUiTheme.wrapScaledLines(font,value,a.getArgument(1),1f);
                return lines.stream().map(line->FormattedCharSequence.forward(line,Style.EMPTY)).toList();
            });
            field(Font.class,"lineHeight").setInt(font,9);
            field(Minecraft.class,"font").set(minecraft,font);
            float journalScale=qaJournal().panelSizeFactor();
            var background = mock(net.minecraft.client.gui.GuiGraphicsExtractor.class);
            new ConstructionScreen(Component.empty()) {}.extractBlurredBackground(background);
            verifyNoInteractions(background);
            var init=Screen.class.getDeclaredMethod("init");init.setAccessible(true);
            try { for (String locale:List.of("de_de","en_us","es_es","fr_fr")) {
                Language.inject(JournalV3RenderPreviewTest.language(locale));
                for (int profile : List.of(2, 3, 0)) {
                    boolean narrow = profile == 3;
                    HallQa4DrawFixture.capture(output, locale, profile, minecraft, font);
                    for (var row:qaScreens().entrySet()) {
                        boolean workshopFrame = row.getKey().startsWith("qa028-workshop") || row.getKey().equals("02-hall-projects");
                        var screen=row.getValue();
                        boolean journalFrame=screen instanceof JournalScreen || screen instanceof ProsperityScreen
                                || screen instanceof ChatNotificationsScreen || screen instanceof QuestSetupScreen;
                        if (profile == 0 && !(screen instanceof InvestigationScreen) && !(screen instanceof ConstructionScreen) && !journalFrame && !row.getKey().startsWith("qa8-ink-") && !row.getKey().startsWith("issue13-") && !row.getKey().startsWith("qa10-") && !row.getKey().startsWith("qa11-") && !row.getKey().startsWith("qa14-") && !row.getKey().startsWith("qa028-ledger-")) continue;
                        if (narrow && !(screen instanceof InvestigationScreen) && !locale.equals("de_de") && !row.getKey().matches("(01|02|07|08|10|12|qa028|qa8|qa9|qa10|qa11|qa14|issue13)-.*")) continue;
                        String name=locale+"-"+row.getKey()+(profile==0?"-auto":narrow?"-narrow":"");
                        Files.writeString(progressLog,name+"\n",StandardOpenOption.APPEND);
                        var canvas=new Canvas(profile==0?320:narrow?390:683,profile==0?240:narrow?245:364);
                        screen.width=canvas.image.getWidth();screen.height=canvas.image.getHeight();
                        field(Screen.class,"font").set(screen,font);
                        field(Screen.class,"minecraft").set(screen,minecraft);
                        init.invoke(screen);
                        if (row.getKey().equals("qa8-ink-rules")) {
                            var notice=(NoticeJourneyScreen)screen;
                            int left=(notice.width-560)/2,top=(notice.height-315)/2;
                            double scale=1/notice.responsiveDrag(1,560,315);
                            var pointer=new net.minecraft.client.input.MouseButtonEvent(
                                    notice.width/2.0+(left+140-notice.width/2.0)*scale,
                                    notice.height/2.0+(top+165-notice.height/2.0)*scale,
                                    new net.minecraft.client.input.MouseButtonInfo(
                                            com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT,0));
                            org.junit.jupiter.api.Assertions.assertTrue(notice.handleMouseClicked(pointer,false));
                        }
                        prepareElevations(screen);
                        var graphics=canvas.graphics();
                        var tooltip=new de.quest.client.ui.VillageTooltip();
                        if (row.getKey().equals("02-management-far") || row.getKey().equals("12-collection-tooltip")) {
                            doAnswer(call -> {
                                tooltip.setNear(call.getArgument(0),call.getArgument(1));
                                return null;
                            }).when(graphics).setTooltipNear(anyList(),any(net.minecraft.client.gui.navigation.ScreenRectangle.class));
                        }
                        if (row.getKey().equals("02-management-far")) {
                            int mouseX=field(HallManagementScreen.class,"detailX").getInt(screen)+14;
                            int mouseY=field(HallManagementScreen.class,"y").getInt(screen)+110;
                            screen.render(graphics,mouseX,mouseY,0);
                            tooltip.draw(graphics,font,mouseX,mouseY);
                            var expected=de.quest.hall.HallService.text("restoration.near").getString();
                            org.junit.jupiter.api.Assertions.assertTrue(String.join(" ",canvas.renderedText).contains(expected),
                                    name+" shows the actual distance restriction");
                        } else if (row.getKey().equals("12-collection-tooltip")) {
                            int mouseX=field(HallCollectionScreen.class,"left").getInt(screen)+22;
                            int mouseY=field(HallCollectionScreen.class,"top").getInt(screen)+41
                                    + field(HallCollectionScreen.class,"railRow").getInt(screen)*3+8;
                            screen.render(graphics,mouseX,mouseY,0);
                            assertCollectionTextBounds((HallCollectionScreen)screen,canvas,name);
                            int staticTextCount=canvas.textBounds.size();
                            tooltip.draw(graphics,font,mouseX,mouseY);
                            org.junit.jupiter.api.Assertions.assertTrue(canvas.textBounds.size()>staticTextCount,name+" draws a hover tooltip");
                            for (var bound:canvas.textBounds.subList(staticTextCount,canvas.textBounds.size())) {
                                org.junit.jupiter.api.Assertions.assertTrue(bound.x()>=4 && bound.y()>=4
                                        && bound.right()<=canvas.image.getWidth()-4 && bound.bottom()<=canvas.image.getHeight()-4,
                                        name+" keeps hover text within the viewport");
                            }
                        } else screen.render(graphics,0,0,0);
                        if(row.getKey().startsWith("qa14-follow-")) assertFollowUp(row.getKey(),screen,canvas,name,font);
                        if (row.getKey().equals("qa14-crown-projects")) assertCouncilProjectControls((BuildingScreen) screen);
                        if (row.getKey().equals("qa9-atlas-trust")) assertExpertiseRows((JournalScreen) screen, canvas, name);
                        if (row.getKey().equals("01-builder-crate-obstructed")) {
                            org.junit.jupiter.api.Assertions.assertTrue(String.join(" ",canvas.renderedText).contains("27, -60, -68"),
                                    name+" shows the full obstruction coordinates");
                        }
                        if (row.getKey().equals("02-restoration-materials")) {
                            String body=String.join(" ",canvas.renderedText);
                            String shortage=de.quest.hall.HallService.text("restoration.missing_short",2).getString();
                            org.junit.jupiter.api.Assertions.assertTrue(body.contains(shortage),name+" shows the actual shortfall");
                            org.junit.jupiter.api.Assertions.assertTrue(body.contains("3 / 5"),name+" groups five stair blocks");
                        }
                        if (row.getKey().startsWith("issue13-ledger-") && !row.getKey().endsWith("-map")) {
                            for (String key : List.of("survey_home_xyz", "survey_destination_xyz")) {
                                boolean home = key.equals("survey_home_xyz");
                                String expected = Component.translatable("screen.village-quest.trade_route." + key,
                                        home ? -302 : -220, home ? 67 : 68, home ? -480 : -167).getString();
                                org.junit.jupiter.api.Assertions.assertTrue(canvas.renderedText.contains(expected),
                                        name + " clips the physical survey endpoint " + expected);
                            }
                        }
                        if (row.getKey().equals("issue13-ledger-blocked")) {
                            String body = String.join(" ", canvas.renderedText);
                            org.junit.jupiter.api.Assertions.assertTrue(body.contains("-305, 66, -480"),
                                    name + " hides the position of missing terrain");
                        }
                        if (screen instanceof ConstructionScreen) assertConstructionFrame(canvas,name);
                        if (journalFrame) {
                            org.junit.jupiter.api.Assertions.assertEquals(journalScale,screen.panelSizeFactor(),name+" journal scale");
                        }
                        if (locale.equals("en_us") && profile==2 &&
                                (row.getKey().equals("02-hall-projects") || row.getKey().equals("01-builder-crate"))) {
                            int previousUploads=uploads[0];
                            screen.render(canvas.graphics(),0,0,0);
                            org.junit.jupiter.api.Assertions.assertEquals(previousUploads,uploads[0],name+" static frame uploads");
                            int pixelCount=registered.values().stream().map(DynamicTexture::getPixels)
                                    .mapToInt(pixels -> pixels.getWidth()*pixels.getHeight()).sum();
                            if (screen instanceof HallProjectsScreen && registered.size()>1) {
                                org.junit.jupiter.api.Assertions.assertTrue(pixelCount<760*246+5*156*72,name+" preview allocation");
                            }
                            Files.writeString(output.resolve("qa8-preview-budget.csv"),
                                    name+","+registered.size()+","+4*pixelCount+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
                        }
                        org.junit.jupiter.api.Assertions.assertFalse(canvas.renderedText.isEmpty(),name);
                        if (workshopFrame) {
                            for (var tab : HallProjectsScreen.Tab.values()) {
                                String label = tab.label().getString();
                                org.junit.jupiter.api.Assertions.assertTrue(canvas.renderedText.contains(label),
                                        name + " clips the workshop tab " + label);
                            }
                        }
                        for(String drawn:canvas.renderedText) org.junit.jupiter.api.Assertions.assertFalse(
                                drawn.matches("(?s).*(?:screen|reward|message|text|quest)\\.village-quest\\..*"),
                                name+" contains an unresolved translation: "+drawn);
                        if (screen instanceof HallCollectionScreen collection && !row.getKey().equals("12-collection-tooltip"))
                            assertCollectionTextBounds(collection,canvas,name);
                        if (screen instanceof HallProjectsScreen projects) assertWorkshopTileLabels(projects,canvas,name);
                        if (profile==2 && row.getKey().equals("12-collection-earned")) {
                            var earned=Component.translatable("quest.village-quest.hall.collection.earned").getString();
                            var locked=Component.translatable("quest.village-quest.hall.collection.locked").getString();
                            // In a narrow locale, the selected exhibit body can wrap its own Earned label onto a separate line.
                            org.junit.jupiter.api.Assertions.assertTrue(canvas.renderedText.stream().filter(earned::equals).count()>=4,
                                    name+" halls with earned items");
                            org.junit.jupiter.api.Assertions.assertEquals(3L,canvas.renderedText.stream().filter(locked::equals).count(),name+" locked halls");
                        }
                        if (screen instanceof ConstructionProjectScreen)
                            org.junit.jupiter.api.Assertions.assertTrue(canvas.renderedText.stream().noneMatch(
                                    drawn->drawn.matches(".*(?:block|item)\\.minecraft\\..*")),name+" unresolved material");
                        assertClearEdges(canvas.image,name);
                        if (screen instanceof ConstructionScreen || journalFrame || row.getKey().equals("qa028-ledger-bonds") || row.getKey().startsWith("issue13-") || row.getKey().startsWith("qa14-follow-"))
                            ImageIO.write(canvas.image,"png",output.resolve(name+"-viewport.png").toFile());
                        ImageIO.write(trimBackdrop(canvas.image),"png",output.resolve(name+".png").toFile());
                        if(row.getKey().equals("qa14-follow-council-realm")) assertBuildingsNavigation((BuildingScreen)screen);
                        if(row.getKey().equals("qa14-follow-market-places")) assertMarketNavigation((BuildingScreen)screen);
                        if (screen instanceof InvestigationScreen investigation) assertInvestigationBounds(investigation,canvas,name,font);
                        if(row.getKey().equals("qa14-follow-ferry-runes")) assertFieldNotes((FerryAdventureScreen)screen);
                        if(row.getKey().equals("12-map-riddle")) assertMapDraft((FerryAdventureScreen)screen);
                        if (profile!=0 && row.getKey().equals("02-hall-projects") && screen instanceof HallProjectsScreen hallScreen)
                            checkHallRequirements(hallScreen,output,name);
                        if (locale.equals("en_us") && profile==0 && row.getKey().equals("qa028-workshop-empty"))
                            assertBlueprintShortcutAndTabPreviews((HallProjectsScreen)screen,minecraft,uploads);
                        if (screen instanceof ConstructionProjectScreen || screen instanceof HallProjectsScreen
                                || screen instanceof HallManagementScreen) screen.removed();
                        org.junit.jupiter.api.Assertions.assertTrue(registered.isEmpty(),name+" left preview textures registered");
                    }
                }
                var trail=qaQuests().get(1).entry();
                QuestTrackerHud.update(QuestTrackerHud.TrackerState.disabled());
                trackerScreenshot(output.resolve(locale+"-11-tracker.png"),trail,Component.empty());
                trackerScreenshot(output.resolve(locale+"-11-tracker-completed-step.png"),
                        new TrackerEntry(trail.id(),trail.category(),trail.title(),de.quest.ferry.PhaseBAdventure.tr("tracker.answer")),
                        trail.shortObjective());
            }} finally {
                de.quest.registry.ModItems.CROWN=oldCrown;
                de.quest.registry.ModItems.SILVERMARK=oldSilver;
            }
        } finally {
            de.quest.registry.ModItems.RUNE_CIRCLET=oldRune;
            Items.GOLDEN_HELMET.builtInRegistryHolder().bindComponents(oldComponents);
            QuestTrackerHud.update(QuestTrackerHud.TrackerState.disabled());
            Language.inject(previous);
        }
    }

    private static void scaffoldEvidence(Path output,List<HallPlan> plans) throws java.io.IOException {
        var lines=new ArrayList<String>();
        lines.add("kind,phase,column,x,z,width,depth,part_x,part_y,part_z,dx,dy,dz,material,tilt");
        for (var plan : plans) {
            if (plan.kind()!=HallPlan.Kind.GREAT_HALL && plan.kind()!=HallPlan.Kind.RELICS) continue;
            var size=plan.size();
            for (int phase=0;phase<=2;phase++) {
                var layout=de.quest.hall.HallScaffoldModel.layout(plan.kind(),size.getX(),size.getY(),size.getZ(),phase,1);
                var base=de.quest.hall.HallScaffoldModel.layout(size.getX(),size.getY(),size.getZ(),phase,1);
                if (plan.kind()==HallPlan.Kind.RELICS) org.junit.jupiter.api.Assertions.assertEquals(base,layout);
                else org.junit.jupiter.api.Assertions.assertEquals(base.size()+2,layout.size());
                for (var position : layout) for (var part : de.quest.hall.HallScaffoldModel.parts(position.kind(),position.height(),position.span())) {
                    lines.add(String.join(",",plan.kind().id(),Integer.toString(phase),position.kind().name(),
                            Integer.toString(position.x()),Integer.toString(position.z()),Integer.toString(size.getX()),
                            Integer.toString(size.getZ()),Double.toString(part.x()),Double.toString(part.y()),
                            Double.toString(part.z()),Double.toString(part.dx()),Double.toString(part.dy()),Double.toString(part.dz()),
                            part.material().name(),Double.toString(part.tilt())));
                }
            }
        }
        Files.write(output.resolve("qa7-scaffolds.csv"),lines);
    }

    private static void prepareElevations(Screen screen) throws Exception {
        List<ConstructionPreview> previews;
        if (screen instanceof HallProjectsScreen) {
            screenRender(screen, new Canvas(screen.width, screen.height));
            var queued = (Map<?, ?>)field(HallProjectsScreen.class,"previews").get(screen);
            previews = queued.values().stream().map(ConstructionPreview.class::cast).toList();
        } else if (screen instanceof ConstructionProjectScreen || screen instanceof HallManagementScreen) {
            screenRender(screen, new Canvas(screen.width, screen.height));
            var preview = (ConstructionPreview)field(screen.getClass(),"preview").get(screen);
            previews = preview == null ? List.of() : List.of(preview);
        } else return;
        for (var preview : previews) {
            var pending = (java.util.concurrent.Future<?>)field(ConstructionPreview.class,"pending").get(preview);
            if (pending != null) pending.get(15,java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    private static void screenRender(Screen screen, Canvas canvas) throws Exception {
        ((CompatScreen)screen).render(canvas.graphics(),0,0,0);
    }

    static void assertConstructionFrame(Canvas canvas,String name) {
        int width=canvas.image.getWidth(), height=canvas.image.getHeight();
        int w=ConstructionScreen.panelWidth(width), h=ConstructionScreen.panelHeight(height);
        org.junit.jupiter.api.Assertions.assertEquals(new java.awt.Rectangle((width-w)/2,(height-h)/2,w,h),
                canvas.constructionFrame,name+" common centered construction frame");
    }

    private static void assertCollectionTextBounds(HallCollectionScreen screen,Canvas canvas,String name) throws Exception {
        var type=HallCollectionScreen.class;
        var view=(HallPayload.Collection)field(type,"view").get(screen);
        var close=screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                .map(net.minecraft.client.gui.components.Button.class::cast)
                .filter(button -> button.getMessage().getString().equals("×")).findFirst().orElseThrow();
        String total=view.displayed()+" / "+view.target()+"   "+view.percent()+"%";
        var progress=canvas.textBounds.stream().filter(text -> text.value().equals(total)).findFirst().orElseThrow();
        org.junit.jupiter.api.Assertions.assertTrue(progress.right()<=close.getX()-5,name+" progress clear of close");

        int left=field(type,"left").getInt(screen)+7;
        int right=left+field(type,"railWidth").getInt(screen);
        int rowHeight=field(type,"railRow").getInt(screen);
        int top=field(type,"top").getInt(screen)+(screen.returnScreen() instanceof HallProjectsScreen ? HallProjectsScreen.BODY_TOP : 41);
        for (int i=0;i<view.wings().size();i++) {
            int y=top+i*rowHeight;
            var texts=canvas.textBounds.stream().filter(text -> text.x()>=left && text.x()<right
                    && text.y()>=y && text.y()<y+rowHeight).toList();
            org.junit.jupiter.api.Assertions.assertTrue(texts.size()>=2,name+" wing label and tally "+i);
            for (var text : texts) {
                org.junit.jupiter.api.Assertions.assertTrue(text.right()<=right-5 && text.y()>=y+3
                        && text.bottom()<=y+rowHeight-3,name+" inside wing row "+text.value());
            }
        }
    }

    private static void assertWorkshopTileLabels(HallProjectsScreen screen,Canvas canvas,String name) throws Exception {
        var type=HallProjectsScreen.class;
        int left=field(type,"detailsX").getInt(screen),top=field(type,"contentY").getInt(screen);
        int width=field(type,"tileW").getInt(screen),height=field(type,"tileH").getInt(screen);
        int columns=field(type,"columns").getInt(screen);
        var cards=(List<?>)field(type,"cards").get(screen);
        for (int i=0;i<cards.size();i++) {
            int x=left+i%columns*(width+4),y=top+i/columns*(height+4);
            var label=canvas.textBounds.stream().filter(text -> text.x()==x+7 && text.y()>=y && text.y()<y+height)
                    .findFirst().orElseThrow();
            org.junit.jupiter.api.Assertions.assertTrue(label.right()<=x+width-6 && label.bottom()<=y+height-4,
                    name+" inside workshop tile "+label.value());
        }
    }

    private static void assertBlueprintShortcutAndTabPreviews(HallProjectsScreen screen,Minecraft minecraft,
                                                               int[] uploads) throws Exception {
        var gui=mock(net.minecraft.client.gui.Gui.class);
        when(gui.screen()).thenReturn(screen);
        var field=field(Minecraft.class,"gui");
        field.set(minecraft,gui);
        try {
            var previews = (Map<?, ?>)field(HallProjectsScreen.class,"previews").get(screen);
            int plans = HallPlan.Kind.values().length;
            org.junit.jupiter.api.Assertions.assertEquals(plans,previews.size(),"Overview queues all blueprints before opening the tab");
            var title=HallProjectsScreen.label("workshop.browse_blueprints");
            var button=screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                    .map(net.minecraft.client.gui.components.Button.class::cast)
                    .filter(child -> child.getMessage().equals(title)).findFirst().orElseThrow();
            var click=new net.minecraft.client.input.MouseButtonEvent(button.getX()+3,button.getY()+3,
                    new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT,0));
            org.junit.jupiter.api.Assertions.assertTrue(screen.handleMouseClicked(click,false));
            var selected=HallProjectsScreen.class.getDeclaredMethod("selected");
            selected.setAccessible(true);
            var card=(HallPayload.ProjectCard)selected.invoke(screen);
            org.junit.jupiter.api.Assertions.assertNotNull(card,"Blueprint shortcut opens its target tab");
            org.junit.jupiter.api.Assertions.assertEquals(HallPayload.ProjectState.AVAILABLE,card.state());

            var delayed = previews.get(HallPlan.Kind.RELICS);
            var pending = field(ConstructionPreview.class,"pending");
            var prepared = pending.get(delayed);
            org.junit.jupiter.api.Assertions.assertNotNull(prepared,"The hidden blueprint already has a raster request");
            pending.set(delayed,new java.util.concurrent.FutureTask<>(() -> null));
            try {
                assertWorkshopElevations(screen,0,"Cold switch with one raster outstanding");
            } finally {
                pending.set(delayed,prepared);
            }
            assertWorkshopElevations(screen,plans+1,"All thumbnails and the large preview appear together");

            prepareElevations(screen);
            assertWorkshopElevations(screen,plans+1,"Selected plan settles at detail resolution");
            int previousUploads=uploads[0];
            screen.selectTab(HallProjectsScreen.Tab.OVERVIEW);
            assertWorkshopElevations(screen,0,"Empty overview");
            screen.selectTab(HallProjectsScreen.Tab.BLUEPRINTS);
            assertWorkshopElevations(screen,plans+1,"All previews draw on the first frame back");
            org.junit.jupiter.api.Assertions.assertEquals(previousUploads,uploads[0],"Warm tab switch reuses textures");
        } finally {
            field.set(minecraft,null);
        }
    }

    private static void assertWorkshopElevations(HallProjectsScreen screen,int expected,String message) throws Exception {
        var canvas = new Canvas(screen.width,screen.height);
        screenRender(screen,canvas);
        org.junit.jupiter.api.Assertions.assertEquals(expected,canvas.constructionElevations,message);
    }

    private static void checkHallRequirements(HallProjectsScreen screen,Path output,String name) throws Exception {
        var view=(HallPayload.Projects)field(HallProjectsScreen.class,"view").get(screen);
        for (int index=0;index<view.cards().size();index++) {
            screen.select(index);
            var canvas=new Canvas(screen.width,screen.height);
            prepareElevations(screen);
            screen.render(canvas.graphics(),0,0,0);
            assertClearEdges(canvas.image,name);
            var card=view.cards().get(index);
            if (index>0) ImageIO.write(trimBackdrop(canvas.image),"png",
                    output.resolve(name+"-"+card.kind().id()+".png").toFile());
            if (card.state()==HallPayload.ProjectState.LOCKED) {
                var reached = new HashSet<>(canvas.renderedText);
                var condition = screen.cardLines(card.condition());
                int x=field(HallProjectsScreen.class,"detailsX").getInt(screen)+6;
                int y=field(HallProjectsScreen.class,"infoY").getInt(screen)+7;
                for (int step=0; step<condition.size() && !reached.containsAll(condition); step++) {
                    org.junit.jupiter.api.Assertions.assertTrue(screen.mouseScrolled(x,y,0,-1),name);
                    canvas.renderedText.clear();
                    screen.render(canvas.graphics(),0,0,0);
                    reached.addAll(canvas.renderedText);
                }
                org.junit.jupiter.api.Assertions.assertTrue(reached.containsAll(condition),name+" missing Hall condition "+card.kind());
            }
        }
    }

    private static java.lang.reflect.Field field(Class<?> owner,String name) throws Exception {
        var field=owner.getDeclaredField(name);field.setAccessible(true);return field;
    }

    private static void trackerScreenshot(Path output,TrackerEntry entry,Component finished) throws Exception {
        var hud=new Canvas();
        QuestTrackerHud.update(new QuestTrackerHud.TrackerState(true,List.of(entry)));
        QuestTrackerHud.renderPlacementPreview(hud.graphics(),
                de.quest.client.config.VillageQuestClientConfig.HudPosition.TOP_LEFT,null);
        org.junit.jupiter.api.Assertions.assertTrue(hud.renderedText.size()>=3);
        if (!finished.getString().isBlank())
            org.junit.jupiter.api.Assertions.assertTrue(String.join(" ",hud.renderedText).contains("✓ "+finished.getString()),
                    "The tracker should render every word of the completed step");
        assertClearEdges(hud.image,output.getFileName().toString());
        ImageIO.write(trimBackdrop(hud.image),"png",output.toFile());
    }

    private static void assertClearEdges(BufferedImage image,String name) {
        int backdrop=image.getRGB(0,0), right=image.getWidth()-1, bottom=image.getHeight()-1;
        for (int x=0;x<=right;x++)
            if (image.getRGB(x,0)!=backdrop || image.getRGB(x,bottom)!=backdrop)
                org.junit.jupiter.api.Assertions.fail(name+" touches the horizontal viewport edge at x="+x);
        for (int y=0;y<=bottom;y++)
            if (image.getRGB(0,y)!=backdrop || image.getRGB(right,y)!=backdrop)
                org.junit.jupiter.api.Assertions.fail(name+" touches the vertical viewport edge at y="+y);
    }

    private static BufferedImage trimBackdrop(BufferedImage image) {
        int backdrop=image.getRGB(0,0), width=image.getWidth(), height=image.getHeight();
        int left=width, top=height, right=0, bottom=0;
        for (int y=0;y<height;y++) {
            for (int x=0;x<width;x++) {
                if (image.getRGB(x,y)==backdrop) continue;
                left=Math.min(left,x); top=Math.min(top,y);
                right=Math.max(right,x); bottom=Math.max(bottom,y);
            }
        }
        if (left>right || top>bottom) return image;
        left=Math.max(0,left-8); top=Math.max(0,top-8);
        right=Math.min(width-1,right+8); bottom=Math.min(height-1,bottom+8);
        return image.getSubimage(left,top,right-left+1,bottom-top+1);
    }

    private static List<HallPlan> offlineHallPlans() throws Exception {
        // Vanilla's frozen test registry lacks the two VQ fixtures. Use their actual outline and map color.
        var fixtureType=de.quest.hall.HallFixtureBlock.class;
        var fixtures=new HashMap<String,net.minecraft.world.level.block.state.BlockState>();
        var outline=fixtureType.getDeclaredMethod("getShape",net.minecraft.world.level.block.state.BlockState.class,
                net.minecraft.world.level.BlockGetter.class,net.minecraft.core.BlockPos.class,
                net.minecraft.world.phys.shapes.CollisionContext.class);
        outline.setAccessible(true);
        for(var kind:List.of(de.quest.hall.HallFixtureBlock.Fixture.PLINTH,de.quest.hall.HallFixtureBlock.Fixture.STONE)) {
            var fixture=mock(fixtureType,CALLS_REAL_METHODS);
            field(fixtureType,"fixture").set(fixture,kind);
            var shape=(net.minecraft.world.phys.shapes.VoxelShape)outline.invoke(fixture,null,null,null,null);
            var state=mock(net.minecraft.world.level.block.state.BlockState.class);
            when(state.getShape(any(),any())).thenReturn(shape);
            when(state.getMapColor(any(),any())).thenReturn(net.minecraft.world.level.material.MapColor.STONE);
            fixtures.put(kind==de.quest.hall.HallFixtureBlock.Fixture.PLINTH?"exhibit_plinth":"memory_stone",state);
        }
        var plans=new ArrayList<HallPlan>();
        for(var kind:HallPlan.Kind.values()) {
            var plan=HallPlan.get(kind);
            var work=plan.work().stream().map(block->{
                if (!block.block().getNamespace().equals("village-quest")) return block;
                var state=java.util.Objects.requireNonNull(fixtures.get(block.block().getPath()),block.block().toString());
                var nativeWork=spy(block);
                doReturn(state).when(nativeWork).state(net.minecraft.world.level.block.Rotation.NONE);
                return nativeWork;
            }).toList();
            plans.add(new HallPlan(plan.kind(),plan.version(),plan.size(),plan.entrance(),work,plan.exhibits(),plan.costs(),plan.memoryStone()));
        }
        return List.copyOf(plans);
    }

    private static HallCollectionScreen collectionFixture(int progress) throws Exception {
        return collectionFixture(progress, null);
    }

    private static HallCollectionScreen collectionFixture(int progress, Screen parent) throws Exception {
        var wings=new ArrayList<HallPayload.CollectionWing>();
        for (var kind : HallPlan.Kind.values()) {
            var count=switch (kind) {
                case GREAT_HALL -> 1;
                case RELICS -> 9;
                case MASTERS -> 7;
                case KINGS -> 8;
                case STORIES -> 5;
                case GUILD -> 13;
            };
            boolean open=progress==30 || progress>0 && kind.ordinal()<3;
            var slots=new ArrayList<HallPayload.ExhibitSlot>();
            var sampleItems=List.of(Items.AMETHYST_SHARD, Items.BELL, Items.EMERALD, Items.IRON_INGOT, Items.GOLD_INGOT,
                    Items.GOLDEN_PICKAXE, Items.WRITABLE_BOOK, Items.IRON_INGOT, Items.GOLD_NUGGET);
            int displayed=0;
            for (int i=0;i<count;i++) {
                if (!open && kind==HallPlan.Kind.RELICS && i==0) {
                    slots.add(new HallPayload.ExhibitSlot(HallPayload.ExhibitStatus.LOCKED,
                            new net.minecraft.world.item.ItemStack(Items.AMETHYST_SHARD),Component.empty(),Component.empty()));
                } else if (!open || progress!=30 && i>=4) slots.add(HallPayload.ExhibitSlot.unknown());
                else {
                    var item=new net.minecraft.world.item.ItemStack(sampleItems.get(i%sampleItems.size()));
                    var status=progress==30 || i>1 ? HallPayload.ExhibitStatus.DISPLAYED : HallPayload.ExhibitStatus.EARNED;
                    if (status==HallPayload.ExhibitStatus.DISPLAYED) displayed++;
                    slots.add(new HallPayload.ExhibitSlot(status,item,
                            Component.translatable("quest.village-quest.hall.provenance.archive",item.getHoverName()),
                            status==HallPayload.ExhibitStatus.DISPLAYED ? Component.empty()
                                    : Component.translatable("quest.village-quest.hall.hint.archive",item.getHoverName())));
                }
            }
            wings.add(new HallPayload.CollectionWing(kind,open,displayed,
                    Component.translatable("quest.village-quest.hall.unlock."+kind.id()),slots));
        }
        var screen=new HallCollectionScreen(parent,new HallPayload.Collection(progress,30,progress*4/30,wings));
        field(HallCollectionScreen.class,"wing").setInt(screen,1);
        if (progress>0) field(HallCollectionScreen.class,"selected").setInt(screen,0);
        return screen;
    }

    private static Map<String,CompatScreen> qaScreens() throws Exception {
        var screens=new LinkedHashMap<String,CompatScreen>();
        var token=new UUID(36,1);
        var hall=HallPlan.get(HallPlan.Kind.GREAT_HALL);
        var phases=new ArrayList<HallPayload.Phase>();
        for(int i=0;i<hall.costs().size();i++) {
            int phase=i;
            int total=(int)hall.work().stream().filter(work->work.phase()==phase).count();
            var materials=new ArrayList<HallPayload.Material>();
            for(var cost:hall.costs().get(i).entrySet().stream().sorted(Map.Entry.comparingByKey()).toList())
                materials.add(new HallPayload.Material(cost.getKey(),materials.size(),cost.getValue()/3,cost.getValue(),materials.size()==0));
            phases.add(new HallPayload.Phase(i==0?total/3:0,total,materials));
        }
        var construction=new HallPayload.Construction(token,hall.kind(),hall.version(),
                Component.translatable("quest.village-quest.hall.projects.building"),phases,false,true,false,true);
        screens.put("01-builder-crate",new ConstructionProjectScreen(construction));
        var funded=new ArrayList<HallPayload.Phase>();
        var completed=new ArrayList<HallPayload.Phase>();
        for (int i=0;i<phases.size();i++) {
            var phase=phases.get(i);
            var paid=phase.materials().stream().map(m -> new HallPayload.Material(m.item(),m.index(),
                    m.required(),m.required(),false)).toList();
            int progress=i==0?phase.total():i==1?phase.total()/2:0;
            funded.add(new HallPayload.Phase(progress,phase.total(),i<2?paid:phase.materials()));
            completed.add(new HallPayload.Phase(phase.total(),phase.total(),paid));
        }
        screens.put("01-builder-crate-active",new ConstructionProjectScreen(new HallPayload.Construction(token,hall.kind(),
                hall.version(),de.quest.hall.HallService.text("build.building"),funded,false,true,false,true,false)));
        var roofProgress=new ArrayList<HallPayload.Phase>();
        for (int i=0;i<completed.size();i++) {
            var phase=completed.get(i);
            roofProgress.add(i<2?phase:new HallPayload.Phase(i==2?phase.total()/3:0,
                    phase.total(),i==2?phases.get(i).materials():phase.materials()));
        }
        screens.put("01-builder-crate-roof",new ConstructionProjectScreen(new HallPayload.Construction(token,hall.kind(),
                hall.version(),de.quest.hall.HallService.text("build.waiting"),roofProgress,false,true,false,true,false)));
        screens.put("01-builder-crate-paused",new ConstructionProjectScreen(new HallPayload.Construction(token,hall.kind(),
                hall.version(),de.quest.hall.HallService.text("build.paused"),funded,true,true,false,true,false)));
        screens.put("01-builder-crate-obstructed",new ConstructionProjectScreen(new HallPayload.Construction(token,hall.kind(),
                hall.version(),de.quest.hall.HallService.text("obstruction","27, -60, -68"),funded,false,true,false,true,false)));
        screens.put("01-builder-crate-complete",new ConstructionProjectScreen(new HallPayload.Construction(token,hall.kind(),
                hall.version(),de.quest.hall.HallService.text("build.complete"),completed,false,false,false,true,true)));
        var cards=new ArrayList<HallPayload.ProjectCard>();
        for (var kind:HallPlan.Kind.values()) {
            var plan=HallPlan.get(kind);
            var action=new HallPayload.Row(Component.empty(),Component.translatable("quest.village-quest.hall.action.select"),"select "+kind.id());
            cards.add(new HallPayload.ProjectCard(kind,plan.version(),kind==hall.kind()?HallPayload.ProjectState.AVAILABLE:
                    HallPayload.ProjectState.LOCKED,0,
                    Component.literal("○ ").append(Component.translatable("quest.village-quest.hall.requirements.short.dedicated"))
                            .append("\n○ ").append(Component.translatable("quest.village-quest.hall.requirements.short."
                                    +(kind==hall.kind()?"plan":kind.id()))),kind==hall.kind()?List.of(action):List.of()));
        }
        var blueprints = new HallProjectsScreen(null,new HallPayload.Projects(cards,List.of(
                new HallPayload.Row(Component.translatable("quest.village-quest.hall.collection_title"),Component.empty(),"collection"),
                new HallPayload.Row(Component.translatable("quest.village-quest.hall.projects.visitors_closed"),Component.empty(),"public"))));
        blueprints.selectTourTab(HallProjectsScreen.Tab.BLUEPRINTS);
        screens.put("02-hall-projects",blueprints);
        screens.put("qa028-workshop-empty",new HallProjectsScreen(null,new HallPayload.Projects(cards.reversed(),List.of())));
        var lockedCards=cards.stream().filter(card->card.state()==HallPayload.ProjectState.LOCKED).toList();
        screens.put("qa028-workshop-empty-locked",new HallProjectsScreen(null,new HallPayload.Projects(lockedCards,List.of())));
        var location = new BlockPos(27,-60,-68);
        var actions=List.of(new HallPayload.Row(Component.empty(),Component.empty(),"site "+token),
                new HallPayload.Row(Component.empty(),Component.empty(),"restoration "+token),
                new HallPayload.Row(Component.empty(),Component.empty(),"move great_hall"));
        for (var condition : HallPayload.BuildingCondition.values()) {
            var card=new HallPayload.ProjectCard(hall.kind(),hall.version(),HallPayload.ProjectState.COMPLETE,hall.work().size(),
                    Component.empty(),actions,java.util.Optional.of(location),condition);
            screens.put("02-management-"+condition.name().toLowerCase(java.util.Locale.ROOT),new HallManagementScreen(null,card));
        }
        var farActions=new ArrayList<>(actions);
        farActions.set(1,new HallPayload.Row(de.quest.hall.HallService.text("restoration.near"),Component.empty(),"restoration "+token));
        var distant=new HallPayload.ProjectCard(hall.kind(),hall.version(),HallPayload.ProjectState.COMPLETE,hall.work().size(),
                Component.empty(),farActions,java.util.Optional.of(location),HallPayload.BuildingCondition.DAMAGED);
        screens.put("02-management-far",new HallManagementScreen(null,distant));
        var stairs=net.minecraft.resources.Identifier.withDefaultNamespace("polished_andesite_stairs");
        var planks=net.minecraft.resources.Identifier.withDefaultNamespace("dark_oak_planks");
        var damage=new ArrayList<HallPayload.RepairLine>();
        for (int i=0;i<20;i++) {
            var material=i<5?stairs:planks;
            damage.add(new HallPayload.RepairLine(i,location.offset(i,0,0),Component.translatable("block.minecraft."+material.getPath()),
                    java.util.Optional.of(material),1,true));
        }
        screens.put("02-restoration-materials",new HallRestorationScreen(null,
                new HallPayload.Restoration(token,hall.kind(),true,damage,List.of(),Map.of(stairs,3,planks,64),Map.of(),false)));
        var building=new HallPayload.ProjectCard(hall.kind(),hall.version(),HallPayload.ProjectState.BUILDING,
                hall.work().size()/3,Component.translatable("quest.village-quest.hall.build.active"),
                actions.subList(0,1),java.util.Optional.of(location),HallPayload.BuildingCondition.UNCHECKED,
                java.util.Optional.of(new HallPayload.Funding(1, 84, 172)));
        screens.put("02-management-building",new HallManagementScreen(null,building));
        var projects = new HallPayload.Projects(List.of(building,cards.get(1)),List.of());
        var workshop = new HallProjectsScreen(null,projects);
        screens.put("qa028-workshop-overview",workshop);
        var buildings = new HallProjectsScreen(null,projects);
        buildings.selectTourTab(HallProjectsScreen.Tab.BUILDINGS);
        screens.put("qa028-workshop-buildings",buildings);
        screens.put("qa028-workshop-collection",collectionFixture(13,workshop));
        screens.put("02-site-confirmed",new HallSiteScreen(null,new HallPayload.Site(
                de.quest.hall.HallService.name(hall.kind()),de.quest.hall.HallService.text("site_confirmed",location.toShortString()),List.of())));
        screens.put("02-site-obstructed",new HallSiteScreen(null,new HallPayload.Site(
                de.quest.hall.HallService.name(hall.kind()),de.quest.hall.HallService.text("site_error",
                de.quest.hall.HallService.text("site_error.occupied"),location.toShortString()),List.of())));
        screens.put("02-relocate",new HallSiteScreen(null,new HallPayload.Site(
                de.quest.hall.HallService.name(hall.kind()),de.quest.hall.HallService.text("management.move.confirm"),
                List.of(new HallPayload.Row(de.quest.hall.HallService.text("management.move.prompt"),
                        de.quest.hall.HallService.text("management.move"),"move great_hall")))));
        screens.put("02-chat-notifications",new ChatNotificationsScreen(null));
        screens.put("02-journal-settings",new QuestSetupScreen(new de.quest.network.QuestSetupPayloads.View(
                token,false,true,de.quest.config.WorldQuestSettings.recommended(),true,true,0)));
        screens.put("12-collection-empty",collectionFixture(0));
        screens.put("12-collection-earned",collectionFixture(13));
        screens.put("12-collection-tooltip",collectionFixture(13));
        screens.put("12-collection-complete",collectionFixture(30));
        screens.put("03-standard-offer",(CompatScreen)UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("questmaster","available")));
        screens.put("03-locked-story",lockedStoryFixture());
        var odranOffer=de.quest.ferry.FerryDiscovery.text("wizard.title").copy().append(" · ")
                .append(de.quest.ferry.FerryDiscovery.text("action.resume_wizard"))
                .withStyle(style->style.withHoverEvent(new HoverEvent.ShowText(
                        Component.translatable("item.village-quest.magic_shard").append(" · 1/1"))));
        screens.put("03-inn",new InnQuestChoicesScreen(new InnQuestChoicesPayload(List.of(
                new InnQuestChoicesPayload.Choice(odranOffer,"/vq ferry")))));
        screens.put("04-odran",new OdranDialogScreen(new OdranDialogPayload(token,OdranDialogPayload.QUESTION)));
        var npc=Component.literal("Greta");
        var skin=Identifier.parse("village-quest:textures/entity/"+de.quest.kingdom.NpcSkinCatalog.FILES.getFirst()+".png");
        screens.put("qa10-konrad",new InnQuestChoicesScreen(new InnQuestChoicesPayload(Component.literal("Konrad"),
                Component.translatable("quest.village-quest.inn_drawing.ready"),skin,List.of(
                new InnQuestChoicesPayload.Choice(Component.translatable("quest.village-quest.inn_drawing.title").append(" · ")
                        .append(Component.translatable("quest.village-quest.inn_drawing.action.return")),
                        "/vq drawing speaker drawing return",false,InnQuestChoicesPayload.Kind.TURN_IN,
                        List.of(displayItem("framed_ruin_drawing",Items.PAPER,1)))),true)));
        for (String page : List.of("diplomacy","crisis"))
            screens.put("qa10-"+page,(CompatScreen)UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building",page)));
        screens.put("04-market-dialog",new InnQuestChoicesScreen(new InnQuestChoicesPayload(npc,
                Component.translatable("screen.village-quest.quest_dialog.market_choice"),skin,List.of(
                        new InnQuestChoicesPayload.Choice(Component.translatable("screen.village-quest.quest_dialog.trade"),"/vq _npc_trade",false,InnQuestChoicesPayload.Kind.TRADE),
                        new InnQuestChoicesPayload.Choice(Component.translatable("message.village-quest.market_day.ask"),"/vq market_day",false,InnQuestChoicesPayload.Kind.INFO)))));
        var ferryTitle = de.quest.ferry.FerryDiscovery.text("title");
        screens.put("04-freya-dialog",new InnQuestChoicesScreen(new InnQuestChoicesPayload(Component.literal("Freya"),
                Component.empty(),skin,List.of(
                new InnQuestChoicesPayload.Choice(ferryTitle.copy().append(" · ").append(de.quest.ferry.FerryDiscovery.text("action.vault_map")),
                        "/vq local_story npc ferry.realm.wizard.vault_map",true,InnQuestChoicesPayload.Kind.ACTIVE),
                new InnQuestChoicesPayload.Choice(ferryTitle.copy().append(" · ").append(de.quest.ferry.FerryDiscovery.text("action.rune_recovery")),
                        "/vq local_story npc ferry.realm.wizard.rune_recovery",true,InnQuestChoicesPayload.Kind.ACTIVE)))));
        var bera = Identifier.parse("village-quest:textures/entity/living_kingdoms/specialist_bera_0.png");
        screens.put("04-bera-dialog",new InnQuestChoicesScreen(new InnQuestChoicesPayload(Component.literal("Bera"),
                Component.empty(),bera,List.of(
                new InnQuestChoicesPayload.Choice(Component.translatable("quest.village-quest.hall.bless"),
                        "/vq local_story npc hall_bless",false,InnQuestChoicesPayload.Kind.TURN_IN),
                new InnQuestChoicesPayload.Choice(Component.translatable("message.village-quest.living_world_ii.try_through"),
                        "/vq local_story npc lw2_through",false,InnQuestChoicesPayload.Kind.ACTIVE)))));
        screens.put("05-odran-reward",new OdranDialogScreen(new OdranDialogPayload(token,OdranDialogPayload.REWARD)));
        var reward = new StoryRewardOverviewPayload(
                de.quest.reward.StoryRewardService.text("quest_complete",Component.translatable("quest.village-quest.special.merchant.title")),
                List.of(Component.translatable("quest.village-quest.special.merchant.completed.1")),false,
                List.of(de.quest.reward.StoryRewardService.rewardRow(displayItem("merchant_seal",Items.GOLD_INGOT,1),
                        Component.translatable("quest.village-quest.special.merchant.completed.2"),true)),
                Component.translatable("entity.village-quest.quest_master"),Identifier.parse("village-quest:textures/entity/quest_master.png"));
        screens.put("05-reward",new StoryRewardOverviewScreen(null,reward));
        var shop=new CaravanTradePayload(token,Component.literal("Mara"),24,3,List.of(
                new CaravanTradePayload.Offer(new ItemStack(Items.BREAD,6),4),
                new CaravanTradePayload.Offer(new ItemStack(Items.OAK_FENCE,16),5),
                new CaravanTradePayload.Offer(new ItemStack(Items.WHEAT,12),3)),Component.empty(),
                Identifier.parse("village-quest:textures/entity/caravan_burgundy_trader.png"));
        screens.put("06-caravan-trade",new CaravanTradeScreen(shop));
        screens.put("07-mmo-journal",qaJournal());
        var trust=UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("journal","world_trust"));
        screens.put("08-trust",trust);
        var trustRules=UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("journal","world_trust"));
        field(JournalScreen.class,"scrollOffset").setInt(trustRules,72);
        screens.put("08-trust-rules",trustRules);
        var expedition=qaJournal();
        field(JournalScreen.class,"expandedCardId").set(expedition,"special:expedition_kingdom");
        screens.put("10-expedition",expedition);
        screens.put("10-notebook",new PhaseBNotebookScreen(null,new PhaseBNotebookPayload(0,
                de.quest.ferry.PhaseBAdventure.tr("journey.kingdom"),
                List.of(de.quest.ferry.PhaseBAdventure.tr("chapter.intro"),
                        de.quest.ferry.PhaseBAdventure.tr("start.kingdom")),List.of(),0,true,0,
                PhaseBNotebookPayload.Artwork.KINGDOM_INTRO,token)));
        screens.put("10-old-ferry",new FerryAdventureScreen(null,new RuneSightPayload.Journal(
                de.quest.ferry.FerryRuneAdventure.PAGE_LANGUAGE,3,0,token)));
        screens.put("12-flood-riddle",new FerryAdventureScreen(null,new RuneSightPayload.Journal(
                de.quest.ferry.FerryRuneAdventure.PAGE_CROSSING,3,0,token)));
        screens.put("12-wall-riddle",new FerryAdventureScreen(null,new RuneSightPayload.Journal(
                de.quest.ferry.FerryRuneAdventure.PAGE_LANGUAGE,56,0,token)));
        screens.put("12-map-riddle",new FerryAdventureScreen(null,new RuneSightPayload.Journal(
                de.quest.ferry.FerryRuneAdventure.PAGE_MAP,7168,0,token)));
        for (String key : List.of("12-flood-riddle","12-wall-riddle","12-map-riddle"))
            field(FerryAdventureScreen.class,"puzzleOpen").setBoolean(screens.get(key),true);
        var puzzle = new PhaseBNotebookPayload(0,
                de.quest.ferry.PhaseBAdventure.tr("journey.kingdom"),
                List.of(de.quest.ferry.PhaseBAdventure.tr("chapter.forge"),
                        de.quest.ferry.PhaseBAdventure.tr("prompt.forge"),
                        de.quest.ferry.PhaseBAdventure.tr("clue.forge.0")),
                List.of(de.quest.ferry.PhaseBAdventure.tr("piece.bronze"),de.quest.ferry.PhaseBAdventure.tr("piece.stone"),
                        de.quest.ferry.PhaseBAdventure.tr("piece.iron")),3,false,0,PhaseBNotebookPayload.Artwork.FORGE,token);
        screens.put("12-forge-riddle",new PhaseBNotebookScreen(null,puzzle));
        for (String page : List.of("overview","quests","journey","world_villages","world_kingdom","chronicle","atlas_path","guide")) {
            var journal=qaJournal();
            journal.selectTourSection(page);
            if (page.equals("chronicle")) journal.updateChronicle(new de.quest.network.JournalChroniclePayload(1,2,13,
                    List.of(Component.translatable("message.village-quest.guild_town.chronicle.line",13,18,24,
                            Component.translatable("message.village-quest.guild_town.chronicle.village_restored")))));
            screens.put("qa028-journal-"+page,journal);
        }
        for (String page : List.of("trust","path","charters")) {
            var journal=(JournalScreen)UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("journal","atlas"));
            journal.selectTourSection("atlas_"+page);
            screens.put("qa9-atlas-"+page,journal);
        }
        for (var tab : TradeRouteMapScreen.ViewMode.values())
            screens.put("qa028-ledger-"+tab.name().toLowerCase(Locale.ROOT),ledgerFixture(tab));
        screens.put("qa028-ledger-route-mark",ledgerFixture(TradeRouteMapScreen.ViewMode.ROUTES,false,Component.empty(),null,Payloads.SurveyNext.MARK));
        screens.put("qa028-ledger-route-install",ledgerFixture(TradeRouteMapScreen.ViewMode.ROUTES,false,Component.empty(),null,Payloads.SurveyNext.INSTALL));
        screens.put("qa11-contract-offers",ledgerFixture(TradeRouteMapScreen.ViewMode.CONTRACTS,null,Component.empty(),false));
        screens.put("qa11-contract-load",ledgerFixture(TradeRouteMapScreen.ViewMode.CONTRACTS,null,Component.empty(),true));
        var mediation=(BuildingScreen)UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","qa14_wagon"));
        screens.put("qa14-last-full-wagon",mediation);
        screens.put("qa14-council-seat",UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","registered")));
        screens.put("qa11-charter",UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","qa11_charter")));
        var management = UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","registered"));
        ((BuildingScreen)management).selectTourPage("buildings");
        screens.put("qa14-village-management",management);
        followUpScreens(screens,token);
        var village = ledgerFixture(TradeRouteMapScreen.ViewMode.MAP);
        field(TradeRouteMapScreen.class,"villageOpen").setBoolean(village,true);
        field(TradeRouteMapScreen.class,"villageX").setInt(village,220);
        field(TradeRouteMapScreen.class,"villageZ").setInt(village,80);
        field(TradeRouteMapScreen.class,"villageTitle").set(village, Component.literal("Willow"));
        screens.put("qa14-village-details",village);
        screens.put("qa14-identical-name-dialog", new InnQuestChoicesScreen(new InnQuestChoicesPayload(
                Component.literal("Elsbeth"),Component.translatable("message.village-quest.promise.next.hear",
                Component.translatable("screen.village-quest.quest_dialog.named_leader","Elsbeth"),"Flint"),
                skin,List.of(),true,false,InnQuestChoicesPayload.Destination.NONE,
                Component.translatable("screen.village-quest.quest_dialog.role.innkeeper").append(" · Willow"))));
        var partialReward = new StoryRewardOverviewPayload(
                de.quest.reward.StoryRewardService.text("quest_complete", Component.translatable("screen.village-quest.compacts.council_project.supply.title")),
                List.of(),false,List.of(
                        de.quest.reward.StoryRewardService.rewardRow(new ItemStack(Items.BREAD,12),Component.empty(),true),
                        de.quest.reward.StoryRewardService.rewardRow(new ItemStack(Items.BREAD,4),Component.empty(),false)),
                Component.literal("Elsbeth"),skin);
        screens.put("qa14-partial-payout",new StoryRewardOverviewScreen(null,partialReward));
        for (String page:List.of("overview","projects","chronicle","road","road_diplomacy"))
            screens.put("qa14-crown-"+page,UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","qa13_"+page)));
        var rewardJournal=qaJournal(List.of(qa13EarnedRewards()));
        field(JournalScreen.class,"questFilter").setInt(rewardJournal,2);
        screens.put("qa13-earned-rewards",rewardJournal);
        screens.put("issue13-ledger-survey", ledgerFixture(TradeRouteMapScreen.ViewMode.ROUTES, false));
        screens.put("issue13-ledger-checking", ledgerFixture(TradeRouteMapScreen.ViewMode.ROUTES, true));
        screens.put("issue13-ledger-blocked", ledgerFixture(TradeRouteMapScreen.ViewMode.ROUTES, false,
                Component.translatable("message.village-quest.trade_route.survey.incomplete", 2, -305, 66, -480)));
        screens.put("issue13-ledger-map", ledgerFixture(TradeRouteMapScreen.ViewMode.MAP, false));
        screens.put("qa028-notice-story",UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("noticejourney","active")));
        screens.put("qa8-ink-available",inkNotice(de.quest.network.VillageNetworkPayloads.NoticeJourneyPayload.AVAILABLE,0,0));
        screens.put("qa8-ink-active",inkNotice(de.quest.network.VillageNetworkPayloads.NoticeJourneyPayload.ACTIVE,1,7));
        screens.put("qa8-ink-rules",inkNotice(de.quest.network.VillageNetworkPayloads.NoticeJourneyPayload.ACTIVE,1,7));
        screens.put("qa028-notice-requests",UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("noticeboard","trusted")));
        screens.put("qa028-notice-bond",UiTestTourScreens.trustPreview(null,false));
        screens.put("qa028-world-prosperity",UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("prosperity","upgrades")));
        return screens;
    }

    private static NoticeJourneyScreen inkNotice(int stage,int trades,int supplies) {
        var village=Component.literal("Roseford");
        var story=de.quest.guildtown.GuildTownStory.INK_BETWEEN_VILLAGES;
        var detail=stage==1 ? Component.translatable("screen.village-quest.notice_journey.available")
                : Component.translatable("message.village-quest.guild_town.story.ink_between_villages.progress",
                        Component.literal("standard"),trades,3,supplies,12);
        return new NoticeJourneyScreen(new de.quest.network.VillageNetworkPayloads.NoticeJourneyPayload(
                0,64,0,stage,village,story.title(),detail,trades,3,supplies,12,false,
                new ItemStack(Items.WRITABLE_BOOK),2,null,false));
    }

    private static TradeRouteMapScreen ledgerFixture(TradeRouteMapScreen.ViewMode tab) {
        return ledgerFixture(tab, null);
    }

    private static TradeRouteMapScreen ledgerFixture(TradeRouteMapScreen.ViewMode tab, Boolean checking) {
        return ledgerFixture(tab, checking, Component.empty());
    }

    private static TradeRouteMapScreen ledgerFixture(TradeRouteMapScreen.ViewMode tab, Boolean checking, Component feedback) {
        return ledgerFixture(tab,checking,feedback,null);
    }

    private static TradeRouteMapScreen ledgerFixture(TradeRouteMapScreen.ViewMode tab, Boolean checking, Component feedback, Boolean load) {
        return ledgerFixture(tab,checking,feedback,load,Boolean.TRUE.equals(checking)?Payloads.SurveyNext.CHECKING:Payloads.SurveyNext.TRAVEL);
    }

    private static TradeRouteMapScreen ledgerFixture(TradeRouteMapScreen.ViewMode tab, Boolean checking, Component feedback, Boolean load,Payloads.SurveyNext next) {
        var home = Component.literal("Oakfield");
        var village = Component.literal("Rivermead");
        var route = new Payloads.TradeRouteLineData(0,0,Component.literal("Oakfield – Rivermead"),
                2,Component.translatable("text.village-quest.trade_route.status.secured"),feedback,
                84,3_276,false,false,false,checking != null,
                Component.translatable("text.village-quest.trade_route.event.broken_wheel"),Component.empty(),31,
                Component.empty(),Component.empty(),Component.empty(),"Rowan","Nela","Greta","Tarin",
                List.of(checking == null ? new Payloads.TradeRoutePointData(100,62,false)
                        : new Payloads.TradeRoutePointData(-311,-474,false)),602,655,655,5,1,false,
                checking == null ? null : new Payloads.TradeRouteSurveyEndpoints(
                        new Payloads.TradeRouteEndpointData(-302, 67, -480),
                        new Payloads.TradeRouteEndpointData(-220, 68, -167), checking, next));
        var bond = new Payloads.TradeRouteBondData(0,220,80,village,
                Component.translatable("screen.village-quest.trade_route.bonds_title"),Component.empty(),3,
                Component.empty(),Component.empty(),40,2,1,true,Component.empty(),List.of(village));
        var objective = Component.translatable(load==Boolean.TRUE?"message.village-quest.promise.next.load"
                :"message.village-quest.promise.next.contract",
                load==Boolean.TRUE ? 12 : 1,load==Boolean.TRUE ? Items.WHEAT.getDefaultInstance().getHoverName() : village,"grain");
        var freight = load==null ? Payloads.FreightView.EMPTY : new Payloads.FreightView(objective,0,load?0:-1,load,true,
                load?List.of():List.of(new Payloads.FreightOffer(0,Component.literal("Pantry restock"),
                        new ItemStack(Items.WHEAT,12),true,List.of(Component.literal("24 Silvermarks · Rivermead")))),
                load?Component.translatable("screen.village-quest.trade_route.freight_amount",12,12):Component.empty(),false);
        var payload = new Payloads.TradeRouteMapPayload(0,Component.empty(),
                Component.translatable("screen.village-quest.trade_route.summary_guild",1,5,home,12),
                List.of(new Payloads.TradeRouteNodeData(0,home,checking == null ? 0 : -314,checking == null ? 0 : -491,true,true,0),
                        new Payloads.TradeRouteNodeData(1,village,checking == null ? 220 : -206,checking == null ? 80 : -152,false,false,0)),
                List.of(route), List.of(new Payloads.TradeRouteCaravanData(0,3_276,false,true,false,false,0)),
                List.of(bond),List.of(),List.of(),true,-1,freight);
        var screen = new TradeRouteMapScreen(payload);
        screen.selectTourView(tab);
        return screen;
    }

    private static QuestMasterScreen lockedStoryFixture() {
        String base="quest.village-quest.story.artifact_journey.";
        var title=Component.translatable(base+"title");
        var tab=Component.translatable("screen.village-quest.questmaster.category.story");
        var requirements=List.<Component>of(
                de.quest.quest.JourneyView.text("next.concord"),
                Component.literal("✓ ").append(de.quest.quest.JourneyView.text("require.story_access")),
                Component.literal("✓ ").append(de.quest.quest.JourneyView.text("require.story",
                        Component.translatable("quest.village-quest.story.living_kingdoms.title"))),
                Component.literal("○ ").append(de.quest.quest.JourneyView.text("require.concord")),
                Component.literal("○ ").append(Component.translatable(base+"requirement.artifacts",2,10)),
                Component.translatable(base+"target_required"));
        var entry=new QuestMasterScreen.EntryView("story:artifact_journey","story",title,tab,
                Component.translatable("screen.village-quest.questmaster.status.locked"),true,Component.empty(),
                List.of(), requirements, List.of(),0,Component.empty(),false,0,Component.empty(),false,true);
        var screen=new QuestMasterScreen(new QuestMasterScreen.QuestMasterData(-1,Component.empty(),
                List.of(new QuestMasterScreen.CategoryView("story",tab,1)),List.of(entry),
                new QuestMasterScreen.PartyView(false,false,Component.empty(),List.of(),List.of()),0));
        screen.selectTourCategory("story");
        return screen;
    }

    private static JournalScreen qaJournal() { return qaJournal(qaQuests()); }

    private static JournalScreen qaJournal(List<JournalActiveQuest> quests) {
        var empty=Component.empty();
        var journal=new JournalScreen(new JournalScreenData(120,52,32,4,24,12,2,10,8,3,true,true,false,false,true,false,
                false,empty,empty,false,empty,empty,false,empty,empty,false,empty,empty,false,empty,empty,
                true,true,true,false,false,true,false,false,List.of(),empty,null,List.of(),List.of(),quests,
                List.of(new Payloads.JournalRealm(new UUID(36,9),Component.literal("Oakfield"),
                        List.of(Component.translatable("screen.village-quest.compacts.council_title")),
                        List.of(Component.translatable("screen.village-quest.compacts.chronicle_founded")))),
                Payloads.JournalDistinction.HIDDEN));
        journal.selectTourSection("quests");
        return journal;
    }

    private static void followUpScreens(Map<String,CompatScreen> screens,UUID token) throws Exception {
        String prefix="qa14-follow-";
        var noRealm=(BuildingScreen)UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","registered"));
        screens.put(prefix+"council-no-realm",noRealm);
        var data=(BuildingPayloads.View)field(BuildingScreen.class,"data").get(noRealm);
        var realm=new BuildingPayloads.CompactPanel(List.of(councilRealm()),List.of(),true,0,1,List.of(),"",-1,"Eldermere",1);
        screens.put(prefix+"council-realm",new BuildingScreen(councilView(data,true,data.binding(),realm)));
        var buildings=new BuildingScreen(councilView(data,true,data.binding(),realm));
        buildings.selectTourPage("buildings");
        screens.put(prefix+"council-buildings",buildings);
        var reader=new BuildingScreen(councilView(data,false,data.binding(),realm));
        reader.selectTourPage("buildings");
        screens.put(prefix+"council-read-only",reader);
        screens.put(prefix+"council-release",UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","release")));
        screens.put(prefix+"council-register",UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","founding")));

        var market=(BuildingScreen)UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("building","places"));
        var marketData=(BuildingPayloads.View)field(BuildingScreen.class,"data").get(market);
        var marketLayout=marketData.marketLayout();
        var primary=marketLayout.assigned().getFirst();
        var alternate=new BuildingPayloads.Stand(0,primary.position().west(),primary.counter(),primary.container(),true);
        var free=new BuildingPayloads.Stand(0,primary.position().east(3),primary.counter().east(3),primary.container().east(3),true);
        var blocked=new BuildingPayloads.Stand(0,primary.position().east(6),primary.counter().east(6),primary.container().east(6),false);
        var grouped=new BuildingPayloads.MarketLayout(marketLayout.revision(),marketLayout.assigned(),
                List.of(primary,alternate,free,blocked),marketLayout.travel(),3);
        var view=new BuildingPayloads.View(marketData.session(),marketData.revision(),marketData.open(),marketData.position(),
                marketData.role(),marketData.range(),marketData.status(),marketData.selectedVillage(),marketData.villageRevision(),
                marketData.official(),marketData.anchorRevision(),marketData.manageable(),marketData.canFound(),marketData.adults(),
                marketData.beds(),marketData.job(),marketData.name(),marketData.rows(),marketData.villages(),
                "screen.village-quest.building.places_saved",grouped,marketData.recognition(),marketData.diplomacy(),
                marketData.foundingObserved(),marketData.binding(),marketData.innOpening(),marketData.compact());
        var places=new BuildingScreen(view);
        places.selectTourPage("places");
        screens.put(prefix+"market-places",places);
        var travel=new BuildingScreen(view);
        travel.selectTourPage("travel");
        screens.put(prefix+"market-travel",travel);

        int[] findings={1,3,56,1023,7168,16383};
        for(int page=1;page<=findings.length;page++) {
            var ferry=new FerryAdventureScreen(null,new RuneSightPayload.Journal(page,findings[page-1],0,token));
            screens.put(prefix+(page==2?"ferry-runes":"ferry-page-"+page),ferry);
        }
        for(int page:List.of(1,2,4)) {
            int clues=switch(page) { case 1 -> 3; case 2 -> 56; default -> 7168; };
            var puzzle=new FerryAdventureScreen(null,new RuneSightPayload.Journal(page,clues,page==4?6:2,token));
            field(FerryAdventureScreen.class,"puzzleOpen").setBoolean(puzzle,true);
            screens.put(prefix+"ferry-puzzle-"+page,puzzle);
        }
        var notes=new FerryAdventureScreen(null,new RuneSightPayload.Journal(6,32767,0,token));
        field(FerryAdventureScreen.class,"notesOpen").setBoolean(notes,true);
        screens.put(prefix+"ferry-notes",notes);
        for(String reading:List.of("toll","move","charter","register","inventory","map"))
            screens.put(prefix+"ferry-reading-"+reading,new FerryReadingScreen(reading));

        for(var art:PhaseBNotebookPayload.Artwork.values()) {
            String id=art.id();
            int journey=switch(art) { case WATCHTOWER -> 1; case CARGO -> 2; case MASTERWORK -> 3; default -> 0; };
            String route=List.of("kingdom","watch","cargo","master").get(journey);
            var text=new ArrayList<Component>();
            List<Component> pieces=List.of();
            boolean chart=true;
            int feedback=0;
            switch(art) {
                case KINGDOM_INTRO -> { text.add(phaseB("chapter.intro")); text.add(phaseB("start.kingdom")); }
                case KINGDOM_LEGACY, REBUILD -> {
                    text.add(phaseB("chapter.legacy"));
                    text.add(phaseB("chronicle.kingdom"));
                    if(art==PhaseBNotebookPayload.Artwork.REBUILD) text.add(phaseB("rebuilt"));
                    chart=false;
                }
                default -> {
                    text.add(phaseB("chapter."+id));
                    text.add(phaseB("prompt."+id));
                    text.add(phaseB("clue."+id+".0"));
                    var names=switch(art) {
                        case FORGE -> List.of("bronze","stone","iron");
                        case CASTLE -> List.of("west","village","north","keep");
                        case CRYPT -> List.of("evacuation","oath","warning","stores");
                        case WATCHTOWER -> List.of("door","landing","sky");
                        case CARGO -> List.of("ferry","shed","road");
                        default -> List.of("brace","pin","measure");
                    };
                    pieces=names.stream().map(piece->phaseB("piece."+piece)).toList();
                    if(art==PhaseBNotebookPayload.Artwork.CASTLE) {
                        text.addAll(Collections.nCopies(6,phaseB("clue.castle.0")));
                        feedback=2;
                    }
                    if(art==PhaseBNotebookPayload.Artwork.CRYPT) feedback=1;
                }
            }
            screens.put(prefix+"notebook-"+id,new PhaseBNotebookScreen(null,
                    new PhaseBNotebookPayload(journey,phaseB("journey."+route),text,pieces,pieces.size(),chart,feedback,art,token)));
        }
    }

    private static BuildingPayloads.View councilView(BuildingPayloads.View data,boolean manageable,
                                                    BuildingPayloads.Binding binding,BuildingPayloads.CompactPanel realm) {
        return new BuildingPayloads.View(data.session(),data.revision(),data.open(),data.position(),data.role(),data.range(),
                data.status(),data.selectedVillage(),data.villageRevision(),data.official(),data.anchorRevision(),manageable,
                data.canFound(),data.adults(),data.beds(),data.job(),data.name(),data.rows(),data.villages(),data.feedback(),
                data.marketLayout(),data.recognition(),data.diplomacy(),data.foundingObserved(),binding,data.innOpening(),realm);
    }

    private static Component councilRealm() {
        return Component.translatable("screen.village-quest.compacts.realm","Eldermere",
                Component.translatable("screen.village-quest.compacts.emblem.river"),3);
    }

    private static Component phaseB(String key) { return Component.translatable("quest.village-quest.phase_b."+key); }

    private static void assertFollowUp(String id,Screen screen,Canvas canvas,String name,Font font) throws Exception {
        String text=String.join(" ",canvas.renderedText);
        org.junit.jupiter.api.Assertions.assertFalse(text.matches("(?s).*(?:%[0-9]+\\$[sd]|%[sd]|\\{[0-9]+}).*"),name+" has a format marker");
        if(id.equals("qa14-follow-council-realm")) {
            org.junit.jupiter.api.Assertions.assertTrue(text.contains(councilRealm().getString()),name+" resolves realm, emblem and villages");
            var controls=(List<?>)field(BuildingScreen.class,"controls").get(screen);
            org.junit.jupiter.api.Assertions.assertEquals(5,controls.size(),name+" four equal hub cards and close");
            var cards=controls.subList(1,5);
            for(var card:cards) {
                org.junit.jupiter.api.Assertions.assertEquals(164,field(card.getClass(),"width").getInt(card));
                org.junit.jupiter.api.Assertions.assertEquals(64,field(card.getClass(),"height").getInt(card));
            }
        } else if(id.equals("qa14-follow-council-no-realm")) {
            org.junit.jupiter.api.Assertions.assertTrue(text.contains(Component.translatable("screen.village-quest.building.council_no_realm").getString()),name);
        }
        if(screen instanceof InvestigationScreen investigation) {
            org.junit.jupiter.api.Assertions.assertTrue(investigation.panelWidth<=308 && investigation.panelWidth<screen.width*.9,name+" uses compact width");
            org.junit.jupiter.api.Assertions.assertTrue(investigation.top>=4
                    && investigation.top+investigation.panelHeight<=screen.height-4,name+" leaves margins above and below");
            var buttons=screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                    .map(net.minecraft.client.gui.components.Button.class::cast).toList();
            for(var button:buttons) org.junit.jupiter.api.Assertions.assertTrue(button.getX()>=investigation.left+InvestigationScreen.ACTION_INSET
                    && button.getX()+button.getWidth()<=investigation.left+investigation.panelWidth-InvestigationScreen.ACTION_INSET
                    && button.getY()+button.getHeight()<=investigation.top+investigation.panelHeight-17,name+" keeps actions clear of the lower frame");
            if(id.equals("qa14-follow-notebook-castle") || id.startsWith("qa14-follow-ferry-puzzle-")) {
                var warning=id.equals("qa14-follow-notebook-castle")?phaseB("wrong")
                        :Component.translatable("quest.village-quest.ferry.adventure."
                                +(id.endsWith("-puzzle-4")?"map_wrong":"feedback.2"));
                var lines=de.quest.client.ui.VillageUiTheme.wrapScaledLines(font,warning.getString(),investigation.actionWidth()-18,.93f);
                org.junit.jupiter.api.Assertions.assertTrue(canvas.unclippedText.containsAll(lines),name+" fully shows the wrapped feedback");
                if(id.equals("qa14-follow-notebook-castle"))
                    org.junit.jupiter.api.Assertions.assertTrue(investigation.scroll>0,name+" brings feedback into a long panel");
            }
        }
    }

    private static void assertBuildingsNavigation(BuildingScreen screen) throws Exception {
        int width=field(BuildingScreen.class,"W").getInt(null),height=field(BuildingScreen.class,"H").getInt(null);
        int left=(screen.width-width)/2+16,top=(screen.height-height)/2+10;
        assertBuildingClick(screen,left+46,top+130,width,height);
        org.junit.jupiter.api.Assertions.assertTrue(field(BuildingScreen.class,"councilBuildings").getBoolean(screen));
        screen.render(new Canvas(screen.width,screen.height).graphics(),0,0,0);
        assertBuildingClick(screen,left+224,top+245,width,height);
        org.junit.jupiter.api.Assertions.assertTrue(field(BuildingScreen.class,"releasing").getBoolean(screen),"Release enters confirmation");
        screen.onClose();
        org.junit.jupiter.api.Assertions.assertFalse(field(BuildingScreen.class,"releasing").getBoolean(screen),"Back cancels confirmation");
        org.junit.jupiter.api.Assertions.assertTrue(field(BuildingScreen.class,"councilBuildings").getBoolean(screen));
        screen.onClose();
        org.junit.jupiter.api.Assertions.assertFalse(field(BuildingScreen.class,"councilBuildings").getBoolean(screen),"Back returns to the hub");
    }

    private static void assertBuildingClick(BuildingScreen screen,int x,int y,int width,int height) {
        double scale=1/screen.responsiveDrag(1,width,height);
        click(screen,screen.width/2.0+(x-screen.width/2.0)*scale,screen.height/2.0+(y-screen.height/2.0)*scale);
    }

    private static void assertMarketNavigation(BuildingScreen screen) throws Exception {
        int width=field(BuildingScreen.class,"W").getInt(null),height=field(BuildingScreen.class,"H").getInt(null);
        int left=(screen.width-width)/2+16,top=(screen.height-height)/2+10;
        var page=field(BuildingScreen.class,"marketPage");
        var layout=((BuildingPayloads.View)field(BuildingScreen.class,"data").get(screen)).marketLayout();
        var canvas=new Canvas(screen.width,screen.height);
        screen.render(canvas.graphics(),0,0,0);
        org.junit.jupiter.api.Assertions.assertTrue(canvas.renderedText.contains(Component.translatable(
                "screen.village-quest.building.place_summary",3,1,3).getString()),"alternatives count as one counter");
        assertBuildingClick(screen,left+109,top+99,width,height);
        assertBuildingClick(screen,left+258,top+323,width,height);
        org.junit.jupiter.api.Assertions.assertEquals("TRAVEL",page.get(screen).toString());
        screen.render(new Canvas(screen.width,screen.height).graphics(),0,0,0);
        screen.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE,0,0));
        org.junit.jupiter.api.Assertions.assertEquals("PLACES",page.get(screen).toString());
        org.junit.jupiter.api.Assertions.assertEquals(1,field(BuildingScreen.class,"placeSlot").getInt(screen));
        org.junit.jupiter.api.Assertions.assertEquals(layout,((BuildingPayloads.View)field(BuildingScreen.class,"data").get(screen)).marketLayout());
        screen.render(new Canvas(screen.width,screen.height).graphics(),0,0,0);
        assertBuildingClick(screen,left+258,top+323,width,height);
        screen.render(new Canvas(screen.width,screen.height).graphics(),0,0,0);
        var back=de.quest.client.ui.KingdomUiAssets.closeBounds(left-16,top-10,width,height);
        assertBuildingClick(screen,back.x()+4,back.y()+4,width,height);
        org.junit.jupiter.api.Assertions.assertEquals("PLACES",page.get(screen).toString());
    }

    private static void assertInvestigationBounds(InvestigationScreen screen,Canvas canvas,String state,Font font) {
        for (var child:screen.children()) if (child instanceof de.quest.client.ui.VillageButton button) {
            String label=button.getMessage().getString();
            org.junit.jupiter.api.Assertions.assertTrue(font.width(label)<=Math.round((button.getWidth()-12)/.92f)
                    && canvas.renderedText.contains(label),state+" clips "+label+" ("+button.getWidth()+")");
            org.junit.jupiter.api.Assertions.assertTrue(button.getX()>=screen.left+InvestigationScreen.ACTION_INSET
                    && button.getX()+button.getWidth()<=screen.left+screen.panelWidth-InvestigationScreen.ACTION_INSET,state);
            org.junit.jupiter.api.Assertions.assertTrue(button.getY()>=screen.top+41
                    && button.getY()+button.getHeight()<=screen.top+screen.panelHeight-32,state);
        }
    }

    private static void assertMapDraft(FerryAdventureScreen screen) throws Exception {
        var turns=(int[])field(FerryAdventureScreen.class,"turns").get(screen);
        var pieces=(int[])field(FerryAdventureScreen.class,"pieces").get(screen);
        turns[0]=1;
        click(screen,screen.left+InvestigationScreen.ACTION_INSET+3,screen.footerY(0)+3);
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{1,0,2},pieces);
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{0,1,0},turns);
        assertFieldNotes(screen);
        click(screen,screen.left+InvestigationScreen.ACTION_INSET+3,screen.footerY(0)+3);
        org.junit.jupiter.api.Assertions.assertFalse(field(FerryAdventureScreen.class,"notesOpen").getBoolean(screen));
        org.junit.jupiter.api.Assertions.assertTrue(field(FerryAdventureScreen.class,"puzzleOpen").getBoolean(screen));
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{1,0,2},pieces);
        org.junit.jupiter.api.Assertions.assertArrayEquals(new int[]{0,1,0},turns);
        pieces[0]=0;
        pieces[1]=1;
        turns[1]=0;
    }

    private static void assertFieldNotes(FerryAdventureScreen screen) throws Exception {
        var notes=screen.children().stream().filter(net.minecraft.client.gui.components.Button.class::isInstance)
                .map(net.minecraft.client.gui.components.Button.class::cast)
                .filter(button->button.getMessage().equals(Component.translatable("quest.village-quest.ferry.adventure.notes")))
                .findFirst().orElseThrow();
        click(screen,notes.getX()+3,notes.getY()+3);
        org.junit.jupiter.api.Assertions.assertTrue(field(FerryAdventureScreen.class,"notesOpen").getBoolean(screen));
    }

    private static void click(CompatScreen screen,double x,double y) {
        var input=new net.minecraft.client.input.MouseButtonEvent(x,y,new net.minecraft.client.input.MouseButtonInfo(
                com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT,0));
        org.junit.jupiter.api.Assertions.assertTrue(screen.handleMouseClicked(input,false));
    }

    private static void assertCouncilProjectControls(BuildingScreen screen) throws Exception {
        int left = (screen.width-field(BuildingScreen.class,"W").getInt(null))/2+16;
        var controls = (List<?>) field(BuildingScreen.class,"controls").get(screen);
        int projects = 0;
        for (var control : controls) {
            var width = field(control.getClass(),"width").getInt(control);
            if (width != 319) continue;
            var x = field(control.getClass(),"x").getInt(control);
            org.junit.jupiter.api.Assertions.assertTrue(x >= left+35 && x+width <= left+374);
            projects++;
        }
        org.junit.jupiter.api.Assertions.assertTrue(projects > 0, "Crown projects display at least one proposal");
    }

    private static void assertExpertiseRows(JournalScreen screen, Canvas canvas, String name) throws Exception {
        int left=(screen.width-JournalScreen.WINDOW_WIDTH)/2;
        int top=(screen.height-JournalScreen.WINDOW_HEIGHT)/2;
        double scale=1/screen.responsiveDrag(1,JournalScreen.WINDOW_WIDTH,JournalScreen.WINDOW_HEIGHT);
        int listX=field(JournalScreen.class,"TRUST_LIST_X").getInt(null);
        int listWidth=field(JournalScreen.class,"TRUST_LIST_WIDTH").getInt(null);
        int listY=field(JournalScreen.class,"TRUST_LIST_Y").getInt(null);
        int rowStep=field(JournalScreen.class,"TRUST_ROW_STEP").getInt(null);
        int rowHeight=field(JournalScreen.class,"TRUST_ROW_HEIGHT").getInt(null);
        var atlasNodes=JournalScreen.class.getDeclaredMethod("atlasNodes");
        atlasNodes.setAccessible(true);
        var nodes=(List<?>)atlasNodes.invoke(screen);
        org.junit.jupiter.api.Assertions.assertEquals(5,nodes.size());
        double minX=screen.width/2.0+(left+listX-screen.width/2.0)*scale;
        for (int i=0;i<nodes.size();i++) {
            double minY=screen.height/2.0+(top+listY+i*rowStep-screen.height/2.0)*scale;
            var row=canvas.textBounds.stream().filter(t -> t.y()>=minY-.1 && t.y()<minY+rowHeight*scale-.1).toList();
            var requirement=nodes.get(i).getClass().getDeclaredMethod("requirement");
            requirement.setAccessible(true);
            var expected=((Component)requirement.invoke(nodes.get(i))).getString();
            org.junit.jupiter.api.Assertions.assertTrue(String.join(" ",row.stream().map(Canvas.TextBounds::value).toList()).contains(expected),
                    name+" preserves the complete reward in row "+i);
            for (var text : row)
                org.junit.jupiter.api.Assertions.assertTrue(text.x()>=minX-.1 && text.right()<=minX+listWidth*scale+.1
                        && text.bottom()<=minY+rowHeight*scale+.1,name+" keeps "+text.value()+" inside the card");
        }
    }

    private static ItemStack displayItem(String path,net.minecraft.world.item.Item base,int amount) {
        var stack=new ItemStack(base,amount);
        stack.set(DataComponents.ITEM_MODEL,Identifier.fromNamespaceAndPath("village-quest",path));
        String domain=path.equals("framed_ruin_drawing")?"block":"item";
        stack.set(DataComponents.ITEM_NAME,de.quest.registry.ItemNameStyle.name(domain+".village-quest."+path,path));
        return stack;
    }

    private static JournalActiveQuest qa13EarnedRewards() {
        var crown=new net.minecraft.world.item.ItemStack(Items.GOLDEN_HELMET);
        crown.set(net.minecraft.core.component.DataComponents.ITEM_MODEL,Identifier.parse("village-quest:compact_crown"));
        crown.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.translatable("item.village-quest.compact_crown"));
        var charter=new net.minecraft.world.item.ItemStack(Items.PAPER);
        charter.set(net.minecraft.core.component.DataComponents.ITEM_MODEL,Identifier.parse("village-quest:founding_charter"));
        charter.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,Component.translatable("block.village-quest.founding_charter"));
        var objective=de.quest.reward.StoryRewardService.text("count",2);
        return new JournalActiveQuest(new TrackerEntry("special:story_rewards","special",
                de.quest.reward.StoryRewardService.text("title"),objective),
                List.of(objective,de.quest.reward.StoryRewardService.itemPreview(crown),
                        de.quest.reward.StoryRewardService.itemPreview(charter)),Payloads.JournalActionPayload.ACTION_STORY_REWARDS);
    }

    private static List<JournalActiveQuest> qaQuests() {
        return List.of(
                qaQuest("daily:wheat_harvest","daily",Component.translatable("quest.village-quest.daily.wheat.title"),
                        Component.translatable("quest.village-quest.daily.wheat.progress",12,32,4,4),0),
                new JournalActiveQuest(new TrackerEntry("special:expedition_kingdom","special",
                        de.quest.ferry.PhaseBAdventure.tr("journey.kingdom"),de.quest.ferry.PhaseBAdventure.tr("tracker.read",1,3)),
                        List.of(de.quest.ferry.PhaseBAdventure.tr("chapter.forge"),de.quest.ferry.PhaseBAdventure.tr("prompt.forge"),
                                de.quest.ferry.PhaseBAdventure.tr("clue.forge.0")),Payloads.JournalActionPayload.ACTION_EXPEDITION_FIRST),
                qaQuest("special:merchant_seal","special",Component.translatable("quest.village-quest.special.merchant.title"),
                        Component.translatable("quest.village-quest.special.merchant.progress.trades",2,5),-1),
                qaQuest("special:inn_drawing","special",Component.translatable("quest.village-quest.inn_drawing.title"),
                        Component.translatable("quest.village-quest.reward.preview",de.quest.reward.StoryReward.FRAMED_RUIN_DRAWING.label()),-1));
    }

    private static JournalActiveQuest qaQuest(String id,String category,Component title,Component objective,int action) {
        return new JournalActiveQuest(new TrackerEntry(id,category,title,objective),List.of(objective),action);
    }
}
