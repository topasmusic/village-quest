package de.quest.client.screen;

import static org.mockito.Mockito.*;
import com.google.gson.*;
import de.quest.client.compat.GuiGraphics;
import de.quest.network.Payloads;
import java.util.List;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.*;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;
import org.junit.jupiter.api.Test;

/** Offline composition proof from real draw calls. AWT text is NOT the Minecraft font or Ingame approval. */
final class JournalV3RenderPreviewTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        for(var item:net.minecraft.core.registries.BuiltInRegistries.ITEM)
            item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
                .set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE,64)
                .set(net.minecraft.core.component.DataComponents.ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY)
                .set(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS,net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY)
                .set(net.minecraft.core.component.DataComponents.ITEM_NAME,Component.translatable(item.getDescriptionId())).build());
    }
    static final class Canvas {
        final BufferedImage image;
        final Matrix3x2fStack pose=new Matrix3x2fStack(24);
        final java.util.List<String> renderedText=new ArrayList<>();
        final java.util.List<TextBounds> textBounds=new ArrayList<>();
        final java.util.List<String> unclippedText=new ArrayList<>();
        int constructionElevations;
        Rectangle constructionFrame;
        final Deque<Shape> clips=new LinkedList<>();Shape clip;
        static final Map<String,BufferedImage> textures=new HashMap<>();
        record TextBounds(String value,float x,float y,float right,float bottom) {}
        Canvas() { this(700,440); }
        Canvas(int width,int height) { image=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB); }
        Graphics2D pen() {
            var p=image.createGraphics();p.setClip(clip);
            p.transform(new AffineTransform(pose.m00(),pose.m01(),pose.m10(),pose.m11(),pose.m20(),pose.m21()));
            p.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            return p;
        }
        GuiGraphics graphics() throws Exception {
            var g=mock(GuiGraphics.class,withSettings().stubOnly());when(g.pose()).thenReturn(pose);
            when(g.guiWidth()).thenReturn(image.getWidth());when(g.guiHeight()).thenReturn(image.getHeight());
            doAnswer(a->{var p=pen();p.setColor(new Color((int)a.getArgument(4),true));int x=a.getArgument(0),y=a.getArgument(1);
                if ((int)a.getArgument(4)==0x9905090c)
                    constructionFrame=new Rectangle(Math.round(x+pose.m20())-3,Math.round(y+pose.m21())-4,
                            (int)a.getArgument(2)-x,(int)a.getArgument(3)-y);
                p.fillRect(x,y,(int)a.getArgument(2)-x,(int)a.getArgument(3)-y);p.dispose();return null;
            }).when(g).fill(anyInt(),anyInt(),anyInt(),anyInt(),anyInt());
            doAnswer(a->{String name=a.getArgument(1).toString();var tex=textures.get(name);
                if(tex==null) {try(var stream=getClass().getClassLoader().getResourceAsStream("assets/"+name.replace(':','/'))) {
                    if(stream==null)return null;tex=ImageIO.read(stream);textures.put(name,tex);}}
                int x=a.getArgument(2),y=a.getArgument(3),sw=a.getArgument(6),sh=a.getArgument(7);
                int u=Math.round((float)a.getArgument(4)),v=Math.round((float)a.getArgument(5));
                var p=pen();p.drawImage(tex,x,y,x+sw,y+sh,u,v,u+sw,v+sh,null);p.dispose();return null;
            }).when(g).blit(any(),any(),anyInt(),anyInt(),anyFloat(),anyFloat(),anyInt(),anyInt(),anyInt(),anyInt());
            doAnswer(a->{
                String name=a.getArgument(0).toString();
                if (name.startsWith("village-quest:dynamic/construction_elevation/")) constructionElevations++;
                var tex=textures.get(name);
                if(tex==null) {
                    try(var stream=getClass().getClassLoader().getResourceAsStream("assets/"+name.replace(':','/'))) {
                        if(stream==null)return null;
                        tex=ImageIO.read(stream);
                        textures.put(name,tex);
                    }
                }
                var p=pen();
                p.drawImage(tex,a.getArgument(1),a.getArgument(2),a.getArgument(3),a.getArgument(4),
                        Math.round((float)a.getArgument(5)*tex.getWidth()),Math.round((float)a.getArgument(7)*tex.getHeight()),
                        Math.round((float)a.getArgument(6)*tex.getWidth()),Math.round((float)a.getArgument(8)*tex.getHeight()),null);
                p.dispose();
                return null;
            }).when(g).blitRegion(any(),anyInt(),anyInt(),anyInt(),anyInt(),anyFloat(),anyFloat(),anyFloat(),anyFloat());
            doAnswer(a->{var p=pen();p.setColor(new Color((int)a.getArgument(4),true));p.setFont(new java.awt.Font("Monospaced",java.awt.Font.PLAIN,9));
                String value=a.getArgument(1);
                Font font=a.getArgument(0);
                int x=a.getArgument(2),y=a.getArgument(3);
                renderedText.add(value);
                float left=pose.m00()*x+pose.m20(),top=pose.m11()*y+pose.m21();
                float textWidth=font.width(value)*pose.m00(),textHeight=font.lineHeight*pose.m11();
                textBounds.add(new TextBounds(value,left,top,left+textWidth,top+textHeight));
                if(clip==null||clip.contains(left,top,textWidth,textHeight)) unclippedText.add(value);
                p.drawString((String)a.getArgument(1),(int)a.getArgument(2),(int)a.getArgument(3)+8);p.dispose();return 0;
            }).when(g).drawString(any(Font.class),anyString(),anyInt(),anyInt(),anyInt(),anyBoolean());
            var extractor=mock(net.minecraft.client.gui.GuiGraphicsExtractor.class,withSettings().stubOnly());when(g.unwrap()).thenReturn(extractor);
            when(extractor.pose()).thenReturn(pose);
            doAnswer(a->{ g.fill(a.getArgument(0),a.getArgument(1),a.getArgument(2),a.getArgument(3),a.getArgument(4));return null; })
                    .when(extractor).fill(anyInt(),anyInt(),anyInt(),anyInt(),anyInt());
            doAnswer(a->{ g.blit(a.getArgument(0),a.getArgument(1),a.getArgument(2),a.getArgument(3),a.getArgument(4),
                    a.getArgument(5),a.getArgument(6),a.getArgument(7),a.getArgument(8),a.getArgument(9));return null; })
                    .when(extractor).blit(any(),any(),anyInt(),anyInt(),anyFloat(),anyFloat(),anyInt(),anyInt(),anyInt(),anyInt());
            doAnswer(a->{ g.blitRegion(a.getArgument(0),a.getArgument(1),a.getArgument(2),a.getArgument(3),a.getArgument(4),
                    a.getArgument(5),a.getArgument(6),a.getArgument(7),a.getArgument(8));return null; })
                    .when(extractor).blit(any(net.minecraft.resources.Identifier.class),anyInt(),anyInt(),anyInt(),anyInt(),
                            anyFloat(),anyFloat(),anyFloat(),anyFloat());
            doAnswer(a->{g.drawString(a.getArgument(0),(String)a.getArgument(1),a.getArgument(2),a.getArgument(3),a.getArgument(4),a.getArgument(5));return null;})
                    .when(extractor).text(any(Font.class),anyString(),anyInt(),anyInt(),anyInt(),anyBoolean());
            doAnswer(a->drawComponent(a.getArgument(1),a.getArgument(2),a.getArgument(3),a.getArgument(4),false))
                    .when(g).drawString(any(Font.class),any(Component.class),anyInt(),anyInt(),anyInt(),anyBoolean());
            doAnswer(a->drawComponent(a.getArgument(1),a.getArgument(2),a.getArgument(3),a.getArgument(4),false))
                    .when(g).drawString(any(Font.class),any(Component.class),anyInt(),anyInt(),anyInt());
            doAnswer(a->drawComponent(a.getArgument(1),a.getArgument(2),a.getArgument(3),a.getArgument(4),true))
                    .when(g).drawCenteredString(any(Font.class),any(Component.class),anyInt(),anyInt(),anyInt());
            doAnswer(a->drawComponent(Component.literal(a.getArgument(1)),a.getArgument(2),a.getArgument(3),a.getArgument(4),true))
                    .when(g).drawCenteredString(any(Font.class),anyString(),anyInt(),anyInt(),anyInt());
            doAnswer(a->{drawItem(a.getArgument(0),a.getArgument(1),a.getArgument(2));return null;})
                    .when(g).renderItem(any(net.minecraft.world.item.ItemStack.class),anyInt(),anyInt());
            doAnswer(a->{drawItem(a.getArgument(0),a.getArgument(1),a.getArgument(2));return null;})
                    .when(g).renderFakeItem(any(net.minecraft.world.item.ItemStack.class),anyInt(),anyInt());
            doAnswer(a->{var seq=(FormattedCharSequence)a.getArgument(1);var value=new StringBuilder();
                seq.accept((i,style,cp)->{value.appendCodePoint(cp);return true;});
                renderedText.add(value.toString());
                var p=pen();p.setColor(new Color((int)a.getArgument(4),true));p.setFont(new java.awt.Font("Monospaced",java.awt.Font.PLAIN,9));
                p.drawString(value.toString(),(int)a.getArgument(2),(int)a.getArgument(3)+8);p.dispose();return null;
            }).when(extractor).text(any(Font.class),any(FormattedCharSequence.class),anyInt(),anyInt(),anyInt(),anyBoolean());
            doAnswer(a->{
                extractor.text(a.getArgument(0),(FormattedCharSequence)a.getArgument(1),
                        a.getArgument(2),a.getArgument(3),a.getArgument(4),a.getArgument(5));
                return 0;
            }).when(g).drawString(any(Font.class),any(FormattedCharSequence.class),anyInt(),anyInt(),anyInt(),anyBoolean());
            doAnswer(a->{clips.push(clip==null?new Rectangle(0,0,image.getWidth(),image.getHeight()):clip);
                var transform=new AffineTransform(pose.m00(),pose.m01(),pose.m10(),pose.m11(),pose.m20(),pose.m21());
                clip=transform.createTransformedShape(new Rectangle((int)a.getArgument(0),(int)a.getArgument(1),
                    (int)a.getArgument(2)-(int)a.getArgument(0),(int)a.getArgument(3)-(int)a.getArgument(1)));return null;
            }).when(g).enableScissor(anyInt(),anyInt(),anyInt(),anyInt());
            doAnswer(a->{clip=clips.pop();return null;}).when(g).disableScissor();return g;
        }

        private int drawComponent(Component component,int x,int y,int color,boolean center) {
            var value=component.getString();renderedText.add(value);
            var style=component.getStyle().getColor();
            var pen=pen();
            pen.setFont(new java.awt.Font("Monospaced",java.awt.Font.PLAIN,9));
            pen.setColor(new Color(style==null?color:0xff000000|style.getValue(),true));
            pen.drawString(value,center?x-pen.getFontMetrics().stringWidth(value)/2:x,y+8);
            pen.dispose();
            return x;
        }

        private void drawItem(net.minecraft.world.item.ItemStack stack,int x,int y) throws Exception {
            if(stack.isEmpty())return;
            var model=stack.get(net.minecraft.core.component.DataComponents.ITEM_MODEL);
            var id=model==null?net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()):model;
            String path="assets/"+id.getNamespace()+"/textures/item/"+id.getPath()+".png";
            var loader=getClass().getClassLoader();
            var texture=loader.getResourceAsStream(path);
            if (texture==null) texture=loader.getResourceAsStream(path.replace("/textures/item/","/textures/block/"));
            try(var input=texture) {
                if(input==null)return;
                var pen=pen();pen.drawImage(ImageIO.read(input),x,y,16,16,null);pen.dispose();
            }
        }
    }
    private static final Language VANILLA_ENGLISH=Language.getInstance();

    private static com.google.gson.JsonObject cachedVanillaLocale(String locale) throws Exception {
        String directory=System.getProperty("vq.preview.minecraftAssets");
        if (directory==null || locale.equals("en_us")) return new com.google.gson.JsonObject();
        var root=Path.of(directory);
        var indexes=root.resolve("indexes");
        if (!Files.isDirectory(indexes)) return new com.google.gson.JsonObject();
        String version=System.getProperty("vq.preview.minecraftVersion");
        try (var files=Files.list(indexes)) {
            var index=files.filter(p->p.getFileName().toString().startsWith(version+"-"))
                    .sorted(java.util.Comparator.reverseOrder()).findFirst();
            if (index.isEmpty()) return new com.google.gson.JsonObject();
            try (var reader=Files.newBufferedReader(index.get())) {
                var entry=JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("objects")
                        .getAsJsonObject("minecraft/lang/"+locale+".json");
                if (entry==null) return new com.google.gson.JsonObject();
                String hash=entry.get("hash").getAsString();
                var file=root.resolve("objects").resolve(hash.substring(0,2)).resolve(hash);
                if (!Files.isRegularFile(file)) return new com.google.gson.JsonObject();
                try (var language=Files.newBufferedReader(file)) {
                    return JsonParser.parseReader(language).getAsJsonObject();
                }
            }
        }
    }

    static Language language(String locale)throws Exception {
        var json=JsonParser.parseReader(new java.io.InputStreamReader(JournalV3RenderPreviewTest.class.getClassLoader().getResourceAsStream(
                "assets/village-quest/lang/"+locale+".json"),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        String[] friendIds={"block.minecraft.dandelion","block.minecraft.poppy","block.minecraft.fern","item.minecraft.netherite_ingot","item.minecraft.redstone","item.minecraft.amethyst_shard"};
        String[] friendNames=locale.equals("de_de")?new String[]{"Löwenzahn","Mohn","Farn","Netheritbarren","Redstone","Amethystscherbe"}:locale.equals("es_es")?new String[]{"Diente de león","Amapola","Helecho","Lingote de netherita","Redstone","Fragmento de amatista"}:new String[]{"Dandelion","Poppy","Fern","Netherite Ingot","Redstone Dust","Amethyst Shard"};
        for(int i=0;i<friendIds.length;i++)json.addProperty(friendIds[i],friendNames[i]);
        json.addProperty("item.minecraft.potion.effect.swiftness",locale.equals("de_de")?"Trank der Schnelligkeit":locale.equals("es_es")?"Poción de rapidez":"Potion of Swiftness");
        json.addProperty("item.minecraft.enchanted_book",locale.equals("de_de")?"Verzaubertes Buch":locale.equals("es_es")?"Libro encantado":"Enchanted Book");
        json.addProperty("item.minecraft.honey_bottle",json.get("item.village-quest.weather_tonic").getAsString());
        json.addProperty("item.minecraft.gold_ingot",json.get("item.village-quest.village_watch_seal").getAsString());
        var lang=mock(Language.class,withSettings().stubOnly());
        String[] itemNames=locale.equals("de_de")?new String[]{"Fass","Eichenholzzaun","Strohballen","Weizen","Buch"}:
            locale.equals("es_es")?new String[]{"Barril","Valla de roble","Bala de heno","Trigo","Libro"}:new String[]{"Barrel","Oak Fence","Hay Bale","Wheat","Book"};
        String[] ids={"barrel","oak_fence","hay_block","wheat","book"};for(int i=0;i<ids.length;i++)json.addProperty("block.minecraft."+ids[i],itemNames[i]);
        json.addProperty("item.minecraft.iron_pickaxe",locale.equals("de_de")?"Eisenspitzhacke":locale.equals("es_es")?"Pico de hierro":"Iron Pickaxe");
        json.addProperty("item.minecraft.bread",locale.equals("de_de")?"Brot":locale.equals("es_es")?"Pan":"Bread");
        json.addProperty("block.minecraft.coal_ore",locale.equals("de_de")?"Kohleerz":locale.equals("es_es")?"Mena de carbón":"Coal Ore");
        json.addProperty("entity.minecraft.sheep",locale.equals("de_de")?"Schafe":locale.equals("es_es")?"Ovejas":"Sheep");
        json.addProperty("item.minecraft.wheat",itemNames[3]);json.addProperty("item.minecraft.book",itemNames[4]);
        json.addProperty("gui.done",switch(locale) { case "de_de" -> "Fertig"; case "es_es" -> "Hecho"; case "fr_fr" -> "Terminé"; default -> "Done"; });
        cachedVanillaLocale(locale).entrySet().forEach(e->json.add(e.getKey(),e.getValue()));
        when(lang.getOrDefault(anyString())).thenAnswer(a->json.has((String)a.getArgument(0))
                ?json.get((String)a.getArgument(0)).getAsString():VANILLA_ENGLISH.getOrDefault(a.getArgument(0)));
        when(lang.getOrDefault(anyString(),anyString())).thenAnswer(a->json.has((String)a.getArgument(0))
                ?json.get((String)a.getArgument(0)).getAsString():VANILLA_ENGLISH.getOrDefault(a.getArgument(0),a.getArgument(1)));
        when(lang.has(anyString())).thenAnswer(a->json.has((String)a.getArgument(0))||VANILLA_ENGLISH.has(a.getArgument(0)));
        when(lang.getVisualOrder(any(FormattedText.class))).thenAnswer(a->FormattedCharSequence.forward(((FormattedText)a.getArgument(0)).getString(Integer.MAX_VALUE),Style.EMPTY));
        return lang;
    }

    @Test void exportActualJournalDrawCommandsForReferenceReview()throws Exception {
        var previous=Language.getInstance();
        var crown=de.quest.registry.ModItems.CROWN;var silver=de.quest.registry.ModItems.SILVERMARK;var tonic=de.quest.registry.ModItems.WEATHER_TONIC;var seal=de.quest.registry.ModItems.VILLAGE_WATCH_SEAL;
        de.quest.registry.ModItems.CROWN=net.minecraft.world.item.Items.GOLD_NUGGET;
        de.quest.registry.ModItems.SILVERMARK=net.minecraft.world.item.Items.IRON_NUGGET;
        de.quest.registry.ModItems.WEATHER_TONIC=net.minecraft.world.item.Items.HONEY_BOTTLE;de.quest.registry.ModItems.VILLAGE_WATCH_SEAL=net.minecraft.world.item.Items.GOLD_INGOT;
        try(var client=mockStatic(Minecraft.class);
            var tutorial=mockStatic(de.quest.client.ui.InventoryJournalTutorialState.class);
            var tour=mockStatic(UiTestTour.class);
            var surface=mockStatic(de.quest.client.ui.SurfaceMapRenderer.class);
            var kingdom=mockStatic(de.quest.client.ui.KingdomUiAssets.class,a->a.getMethod().getName().equals("money")?null:a.callRealMethod());
            var theme=mockStatic(de.quest.client.ui.VillageUiTheme.class,org.mockito.Answers.CALLS_REAL_METHODS)) {
            var previewClient = mock(Minecraft.class);
            when(previewClient.getSoundManager()).thenReturn(mock(net.minecraft.client.sounds.SoundManager.class));
            client.when(Minecraft::getInstance).thenReturn(previewClient);
            tour.when(UiTestTour::active).thenReturn(true);
            var friendRegistries=net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
            for(String locale:java.util.List.of("de_de","en_us","es_es","fr_fr")) {
                Language.inject(language(locale));
                var font=mock(Font.class,withSettings().stubOnly());when(font.width(anyString())).thenAnswer(a->((String)a.getArgument(0)).length()*6);
                when(font.split(any(FormattedText.class),anyInt())).thenAnswer(a->{
                    String value=((FormattedText)a.getArgument(0)).getString(Integer.MAX_VALUE);int max=Math.max(1,(int)a.getArgument(1));
                    var result=new ArrayList<FormattedCharSequence>();String line="";
                    for(String word:value.split("\\s+")) {String next=line.isEmpty()?word:line+" "+word;
                        if(!line.isEmpty() && next.length()*6>max) {result.add(FormattedCharSequence.forward(line,Style.EMPTY));line=word;} else line=next;}
                    if(!line.isEmpty())result.add(FormattedCharSequence.forward(line,Style.EMPTY));return result;
                });
                when(font.plainSubstrByWidth(anyString(),anyInt())).thenAnswer(a -> a.getArgument(0));
                when(font.plainSubstrByWidth(anyString(),anyInt(),anyBoolean())).thenAnswer(a -> a.getArgument(0));
                var lineHeight=Font.class.getDeclaredField("lineHeight");lineHeight.setAccessible(true);lineHeight.setInt(font,9);
                var c=Component.literal("Oakfield");
                var data=new JournalScreenData(37,12,4,2,240,12,8,5,18,3,true,false,false,false,true,true,
                    true,Component.translatable("quest.village-quest.daily.wheat.title"),Component.literal("Weizen: 12/32"),
                    true,Component.translatable("quest.village-quest.daily.coal.title"),Component.literal("Kohle: 4/16"),
                    false,c,c,false,c,c,false,c,c,true,false,true,true,false,true,true,true,java.util.List.of(),c,
                    new Payloads.NetworkSummaryData(3,1,0,c,c,c),java.util.List.of(),java.util.List.of());
                for(String section:locale.equals("de_de")?java.util.List.of("overview","network","quests","guide"):java.util.List.of("overview")) {
                    var screen=new JournalScreen(data);screen.width=700;screen.height=440;screen.selectTourSection(section);
                    var f=Screen.class.getDeclaredField("font");f.setAccessible(true);f.set(screen,font);
                    var canvas=new Canvas();screen.render(canvas.graphics(),0,0,0);
                    var folder=Path.of("build/reports/journal-v3-preview");Files.createDirectories(folder);
                    ImageIO.write(canvas.image,"png",folder.resolve(locale+"-"+section+".png").toFile());
                    theme.clearInvocations();kingdom.clearInvocations();tour.clearInvocations();client.clearInvocations();
                }
                captureJourney(data, font, locale);
                var building=new de.quest.network.BuildingPayloads.View(UUID.randomUUID(),0,true,net.minecraft.core.BlockPos.ZERO,
                    de.quest.kingdom.BuildingScanner.Role.COUNCIL,de.quest.kingdom.BuildingScanner.Range.BASIC,
                    de.quest.kingdom.BuildingScanner.Status.VALID,UUID.randomUUID(),0,UUID.randomUUID(),0,false,false,3,3,true,"Oakfield",
                    java.util.List.of(),java.util.List.of(),"",de.quest.network.BuildingPayloads.MarketLayout.EMPTY,
                    de.quest.network.BuildingPayloads.Recognition.EMPTY,de.quest.network.BuildingPayloads.Diplomacy.EMPTY);
                var extra=new java.util.LinkedHashMap<String,CompatScreen>();
                for(String page:java.util.List.of("TRUST","CHARTERS")) {
                    var atlas=(JournalScreen)UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("journal","atlas"));
                    var field=JournalScreen.class.getDeclaredField("atlasPage");field.setAccessible(true);
                    for(Object value:field.getType().getEnumConstants()) if(value.toString().equals(page))field.set(atlas,value);
                    extra.put("atlas-"+page.toLowerCase(java.util.Locale.ROOT),atlas);
                }
                for(int i=0;i<UiTestTourScreens.nodes().size();i++) {
                    String id=UiTestTourScreens.nodes().get(i).nodeId();
                    var path=new GuildPathScreen(new Payloads.GuildPathPayload(-1,240,UiTestTourScreens.nodes()));
                    for(String fieldName:java.util.List.of("selected","mapInitialized")) {
                        var field=GuildPathScreen.class.getDeclaredField(fieldName);field.setAccessible(true);
                        if(fieldName.equals("selected"))field.setInt(path,i);else field.setBoolean(path,true);
                    }
                    var center=GuildPathScreen.class.getDeclaredMethod("centerOnIndex",int.class);center.setAccessible(true);center.invoke(path,i);
                    extra.put("path-"+id,path);
                    var atlas=(JournalScreen)UiTestTourScreens.create(new de.quest.commands.UiTestTourSteps.Step("journal","atlas"));
                    var nodesMethod=JournalScreen.class.getDeclaredMethod("atlasNodes");nodesMethod.setAccessible(true);
                    var nodes=(java.util.List<?>)nodesMethod.invoke(atlas);Object node=nodes.get(i);
                    var landmarkMethod=node.getClass().getDeclaredMethod("landmark");landmarkMethod.setAccessible(true);Object landmark=landmarkMethod.invoke(node);
                    var initialized=JournalScreen.class.getDeclaredField("atlasInitialized");initialized.setAccessible(true);((boolean[])initialized.get(atlas))[0]=true;
                    for(String axis:java.util.List.of("X","Y")) {
                        var coordinate=landmark.getClass().getDeclaredMethod(axis.toLowerCase(java.util.Locale.ROOT));coordinate.setAccessible(true);
                        float fraction=(float)coordinate.invoke(landmark);
                        var offset=JournalScreen.class.getDeclaredField("atlasOffset"+axis);offset.setAccessible(true);
                        ((double[])offset.get(atlas))[0]=(axis.equals("X")?388/2.:168/2.)-fraction*(axis.equals("X")?780:390);
                    }
                    var clamp=JournalScreen.class.getDeclaredMethod("clampAtlasOffset");clamp.setAccessible(true);clamp.invoke(atlas);
                    var hovered=JournalScreen.class.getDeclaredField("atlasHoveredNode");hovered.setAccessible(true);hovered.setInt(atlas,i);
                    extra.put("atlas-path-"+id,atlas);
                }
                for(boolean editable:new boolean[]{false,true}) extra.put("setup-"+(editable?"owner":"member"),new QuestSetupScreen(
                    new de.quest.network.QuestSetupPayloads.View(UUID.randomUUID(),true,editable,de.quest.config.WorldQuestSettings.recommended(),true,false,0)));
                extra.put("building",new BuildingScreen(building));
                extra.put("diagnosis",new VillageCheckScreen(new de.quest.network.VillageCheckPayload("minecraft:overworld",java.util.List.of(
                    new de.quest.network.VillageCheckPayload.Marker(net.minecraft.core.BlockPos.ZERO,de.quest.kingdom.BuildingScanner.Status.VALID)))));
                extra.put("reward",new VanillaRewardScreen(new de.quest.network.RewardPayloads.View(UUID.randomUUID(),"daily:SMITH_SMELTING",
                    java.util.List.of(new de.quest.network.RewardPayloads.Choice("supplies",java.util.List.of(Component.literal("16 iron ingots"))),
                    new de.quest.network.RewardPayloads.Choice("coins",java.util.List.of(Component.literal("12 Silvermarks")))),"supplies"),null));
                extra.put("admin",new AdminJournalScreen(java.util.List.of("Village Quest", "[Preview] Offline composition fixture", "Source data remains server-owned")));
                for(var entry:extra.entrySet()) {
                    var screen=entry.getValue();
                    if(screen instanceof QuestSetupScreen) { screen=spy(screen);doNothing().when(screen).renderBackground(any(),anyInt(),anyInt(),anyFloat()); }
                    screen.width=700;screen.height=440;
                    var f=Screen.class.getDeclaredField("font");f.setAccessible(true);f.set(screen,font);
                    if(screen instanceof AdminJournalScreen admin)admin.init();
                    var canvas=new Canvas();screen.render(canvas.graphics(),0,0,0);
                    var folder=Path.of("build/reports/extra-v3-preview");Files.createDirectories(folder);
                    ImageIO.write(canvas.image,"png",folder.resolve(locale+"-"+entry.getKey()+".png").toFile());
                    theme.clearInvocations();kingdom.clearInvocations();tour.clearInvocations();client.clearInvocations();surface.clearInvocations();
                }
                for(int step:java.util.stream.IntStream.range(0,de.quest.commands.UiTestTourSteps.ALL.size()).toArray()) {
                    var tourStep=de.quest.commands.UiTestTourSteps.ALL.get(step);
                    var screen=tourStep.family().equals("friends")?new FriendsQuestScreen(FriendsQuestPreview.view(tourStep.state(),friendRegistries)):UiTestTourScreens.create(tourStep);
                    screen.width=700;screen.height=440;
                    if(screen instanceof QuestMasterScreen q){var d=QuestMasterScreen.class.getDeclaredField("data");d.setAccessible(true);q.updateData((QuestMasterScreen.QuestMasterData)d.get(q));}
                    var f=Screen.class.getDeclaredField("font");f.setAccessible(true);f.set(screen,font);
                    if(screen instanceof PilgrimTradeScreen pilgrim)pilgrim.init();
                    if(screen instanceof BuildingScreen buildingPreview)buildingPreview.init();
                    if(screen instanceof AdminJournalScreen admin)admin.init();
                    boolean resetPreview=de.quest.commands.UiTestTourSteps.ALL.get(step).family().equals("journal")
                            && de.quest.commands.UiTestTourSteps.ALL.get(step).state().equals("quests_reset");
                    if(resetPreview) {
                        var expanded=JournalScreen.class.getDeclaredField("expandedCardId");expanded.setAccessible(true);expanded.set(screen,"daily_reset");
                    }
                    var canvas=new Canvas();((CompatScreen)screen).render(canvas.graphics(),0,0,0);
                    for(String drawn:canvas.renderedText) org.junit.jupiter.api.Assertions.assertFalse(
                            drawn.matches(".*(?:screen|reward|message|text|quest)\\.village-quest\\..*"),
                            locale+" tour "+(step+1)+" contains an unresolved translation: "+drawn);
                    var folder=Path.of("build/reports/family-v3-preview");Files.createDirectories(folder);
                    ImageIO.write(canvas.image,"png",folder.resolve(locale+"-tour-"+(step+1)+".png").toFile());
                    if(resetPreview) {
                        var expanded=JournalScreen.class.getDeclaredField("expandedCardId");expanded.setAccessible(true);expanded.set(screen,"weekly_reset");
                        var weeklyCanvas=new Canvas();((CompatScreen)screen).render(weeklyCanvas.graphics(),0,0,0);
                        for(String drawn:weeklyCanvas.renderedText) org.junit.jupiter.api.Assertions.assertFalse(
                                drawn.matches(".*(?:screen|reward|message|text|quest)\\.village-quest\\..*"),locale+" expanded weekly contains an unresolved translation: "+drawn);
                        ImageIO.write(weeklyCanvas.image,"png",folder.resolve(locale+"-weekly-reset-expanded.png").toFile());
                    }
                    theme.clearInvocations();kingdom.clearInvocations();tour.clearInvocations();client.clearInvocations();surface.clearInvocations();
                }
            }
        }finally{Language.inject(previous);de.quest.registry.ModItems.CROWN=crown;de.quest.registry.ModItems.SILVERMARK=silver;de.quest.registry.ModItems.WEATHER_TONIC=tonic;de.quest.registry.ModItems.VILLAGE_WATCH_SEAL=seal;}
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("screen.village-quest.journal.journey." + key, args);
    }

    private static de.quest.network.JourneyPayload journeyFixture(boolean fresh) {
        var paths = de.quest.network.JourneyPayload.Path.values();
        var stages = de.quest.network.JourneyPayload.Status.values();
        var rows = new ArrayList<de.quest.network.JourneyPayload.Node>();
        for (var path : paths) {
            String first = switch (path) {
                case VILLAGE -> "story:failing_harvest";
                case EXPLORER -> "special:ferry_wizard";
                case KINGDOM -> "story:living_kingdoms";
                case GUILD -> "special:apiarist_smoker";
                case LEGEND -> "hall:great_hall";
            };
            String title = switch (path) {
                case VILLAGE -> "quest.village-quest.story.failing_harvest.title";
                case EXPLORER -> "quest.village-quest.ferry.wizard.title";
                case KINGDOM -> "quest.village-quest.story.living_kingdoms.title";
                case GUILD -> "quest.village-quest.special.apiarist_smoker.title";
                case LEGEND -> "quest.village-quest.hall.wing.great_hall";
            };
            var state = stages[fresh ? path.ordinal() == 1 ? 0 : path == paths[0] ? 2 : 1 : 5];
            var firstHint=state==stages[2] ? Component.translatable("quest.village-quest.guidance.accept_story",Component.translatable(title))
                    : fresh ? tr(path.ordinal() == 1 ? "odran" : "next.routes") : Component.empty();
            var row = new de.quest.network.JourneyPayload.Node(path, state, state == stages[0] ? tr("unknown") : Component.translatable(title),
                    firstHint).identified(first);
            if (state==stages[2]) row=row.link("questmaster",-1);
            rows.add(fresh ? row : row.archived("fixture:" + path.ordinal()));

            String second = switch (path) {
                case VILLAGE -> "story:silent_forge";
                case EXPLORER -> "explorer:milestone:2";
                case KINGDOM -> "story:crowns_and_compacts";
                case GUILD -> "guild:concord";
                case LEGEND -> "story:artifact_journey";
            };
            String secondTitle = switch (path) {
                case VILLAGE -> "quest.village-quest.story.silent_forge.title";
                case EXPLORER -> "quest.village-quest.ferry.title";
                case KINGDOM -> "quest.village-quest.story.crowns_and_compacts.title";
                case GUILD -> "screen.village-quest.journal.journey.concord";
                case LEGEND -> "quest.village-quest.story.artifact_journey.title";
            };
            var status = fresh ? path.ordinal() == 1 ? stages[0] : stages[1]
                    : switch (path) {
                        case VILLAGE -> stages[4];
                        case EXPLORER -> stages[3];
                        case KINGDOM -> stages[2];
                        case LEGEND -> stages[1];
                        case GUILD -> stages[6];
                    };
            Component hint = switch (path) {
                case VILLAGE -> fresh ? tr("complete_story", Component.translatable(title))
                        : Component.translatable("screen.village-quest.journal.story_pause.hint");
                case EXPLORER -> fresh ? tr("expedition_runes") : Component.translatable("quest.village-quest.ferry.adventure.collect_vault_map");
                case KINGDOM -> fresh ? tr("complete_story", Component.translatable(title))
                        : Component.translatable("quest.village-quest.guidance.accept_story",Component.translatable(secondTitle));
                case LEGEND -> tr("complete_story", Component.translatable("quest.village-quest.story.living_kingdoms.title"));
                case GUILD -> tr("concord_progress", fresh ? 0 : 3, fresh ? 0 : 3, fresh ? 0 : 3);
            };
            row = new de.quest.network.JourneyPayload.Node(path, status,
                    status == stages[0] ? tr("unknown") : Component.translatable(secondTitle), hint).identified(second);
            if (!fresh && (path == paths[0] || path == paths[1])) row = row.link("fixture:" + path.ordinal(), -1);
            if (!fresh && path == paths[2]) row=row.link("questmaster",-1);
            if (path == paths[4]) {
                var detail = Component.literal("✓ ").append(tr("require.story", Component.translatable("quest.village-quest.story.living_kingdoms.title")))
                        .append("\n○ ").append(tr("require.concord"))
                        .append("\n○ ").append(Component.translatable("quest.village-quest.story.artifact_journey.requirement.artifacts", 7, 10))
                        .append("\n").append(tr("require.slot_paused", tr("lane.core"), Component.translatable("quest.village-quest.story.silent_forge.title")))
                        .append("\n").append(tr("require.cooldown", 18))
                        .append("\n").append(tr("archive_artefact"));
                row = row.withRequirements(detail);
            }
            rows.add(row);

            if (path == paths[1]) rows.add(new de.quest.network.JourneyPayload.Node(path, fresh ? stages[0] : stages[2],
                    fresh ? tr("unknown") : Component.translatable("quest.village-quest.phase_b.journey.watch"),
                    fresh ? tr("expedition_runes") : tr("expedition_contact", tr("contact.innkeeper")))
                    .identified("explorer:expedition:1"));
            if (path == paths[0] || path == paths[3])
                rows.add(new de.quest.network.JourneyPayload.Node(path, stages[2], tr("repeatable.daily"),
                        tr("repeatable_info.daily")).identified("repeat:fixture:" + path.ordinal()).recurring());
        }
        if (fresh) {
            var path=de.quest.network.JourneyPayload.Path.GUILD;
            for (String id : List.of("marius_fishing","marius_supply","simon_food","simon_visit"))
                rows.add(new de.quest.network.JourneyPayload.Node(path,de.quest.network.JourneyPayload.Status.UNKNOWN,
                        tr("unknown"),tr("guest_contact",Component.literal(id.startsWith("marius")?"Marius":"Simon")))
                        .identified("special:friend:"+id));
        }
        return new de.quest.network.JourneyPayload(rows);
    }

    private static void captureJourney(JournalScreenData data, Font font, String locale) throws Exception {
        var dir = Path.of("build/reports/journal-v3-preview");
        Files.createDirectories(dir);
        for (var size : new int[][]{{800, 500}, {480, 270}, {320, 200}}) {
            for (boolean fresh : new boolean[]{true, false}) {
                var payload = journeyFixture(fresh);
                for (var path : de.quest.network.JourneyPayload.Path.values()) {
                    String root = locale + "-" + size[0] + "x" + size[1] + "-" + (fresh ? "fresh" : "advanced")
                            + "-" + path.name().toLowerCase(Locale.ROOT);
                    var live = new JournalScreen(data);
                    var legacy = new JourneyBaseline62(data, path, payload);
                    for (var screen : List.of(live, legacy)) {
                        screen.width = size[0];
                        screen.height = size[1];
                        var field = Screen.class.getDeclaredField("font");
                        field.setAccessible(true);
                        field.set(screen, font);
                        screen.updateJourney(payload);
                        screen.selectTourSection("journey");
                    }
                    clickJourney(live, 65 + path.ordinal() * 94, 55);
                    var before = new Canvas(size[0], size[1]);
                    var after = new Canvas(size[0], size[1]);
                    legacy.render(before.graphics(), 0, 0, 0);
                    live.render(after.graphics(), 0, 0, 0);
                    org.junit.jupiter.api.Assertions.assertTrue(after.renderedText.contains(
                            Component.translatable("screen.village-quest.journal.title").getString()),"Shared Journal title at "+root);
                    for (var tab : de.quest.network.JourneyPayload.Path.values()) {
                        String label = tr("tab." + tab.name().toLowerCase(Locale.ROOT)).getString();
                        org.junit.jupiter.api.Assertions.assertTrue(after.renderedText.contains(label), label);
                    }
                    var rows = payload.nodes().stream().filter(row -> row.path() == path).toList();
                    var progress = JournalScreen.journeyProgress(rows);
                    org.junit.jupiter.api.Assertions.assertTrue(after.renderedText.contains(tr("count", progress.done(), progress.total()).getString()));
                    org.junit.jupiter.api.Assertions.assertTrue(after.renderedText.stream()
                            .anyMatch(value -> value.contains(tr("chapter.next").getString())));
                    ImageIO.write(before.image, "png", dir.resolve(root + "-before.png").toFile());
                    ImageIO.write(after.image, "png", dir.resolve(root + "-after.png").toFile());
                    if (size[0] == 800 && !fresh)
                        ImageIO.write(after.image, "png", dir.resolve(locale + "-journey-" + path.name().toLowerCase(Locale.ROOT) + ".png").toFile());
                    if (path == de.quest.network.JourneyPayload.Path.LEGEND && !fresh) {
                        captureJourneyDetail(live, legacy, size, dir, root);
                    }
                    if (size[0] == 800 && !fresh) {
                        var expanded = new Canvas(size[0], size[1]);
                        clickJourney(live, 120, 110);
                        clickJourney(live, 120, 130);
                        live.render(expanded.graphics(), 0, 0, 0);
                        ImageIO.write(expanded.image, "png", dir.resolve(locale + "-journey-" +
                                path.name().toLowerCase(Locale.ROOT) + "-expanded.png").toFile());
                    }
                }
            }
        }
    }

    private static void captureJourneyDetail(JournalScreen live, JourneyBaseline62 legacy, int[] size, Path dir,
                                             String root) throws Exception {
        var geometry = JournalScreen.class.getDeclaredMethod("journeyLayout", List.class);
        var rows = JournalScreen.class.getDeclaredMethod("journeyRows");
        geometry.setAccessible(true);
        rows.setAccessible(true);
        var cards = (List<?>) geometry.invoke(live, rows.invoke(live));
        var card = cards.get(1);
        var top = card.getClass().getDeclaredMethod("y");
        var action = card.getClass().getDeclaredMethod("actionY");
        top.setAccessible(true);
        action.setAccessible(true);
        clickJourney(live, 470, 108 + (int)top.invoke(card) + (int)action.invoke(card));
        var expanded = new Canvas(size[0], size[1]);
        live.render(expanded.graphics(), 0, 0, 0);
        org.junit.jupiter.api.Assertions.assertTrue(expanded.renderedText.stream().anyMatch(value -> value.contains("7/10") || value.contains("7 / 10"))
                || expanded.renderedText.contains("▲"));
        legacy.scrollTo(38);
        var before = new Canvas(size[0], size[1]);
        legacy.render(before.graphics(), 0, 0, 0);
        ImageIO.write(before.image, "png", dir.resolve(root + "-detail-before.png").toFile());
        ImageIO.write(expanded.image, "png", dir.resolve(root + "-detail-after.png").toFile());
    }

    private static void clickJourney(JournalScreen screen, int x, int y) {
        double scale = 1 / screen.responsiveDrag(1, 520, 294);
        var click = new net.minecraft.client.input.MouseButtonEvent(
                screen.width / 2.0 + (x - 260) * scale, screen.height / 2.0 + (y - 147) * scale,
                new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0));
        org.junit.jupiter.api.Assertions.assertTrue(screen.handleMouseClicked(click, false));
    }
}
