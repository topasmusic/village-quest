package de.quest.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import de.quest.client.compat.GuiGraphics;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.KingdomUiAssets;
import de.quest.client.ui.QuestArtwork;
import de.quest.client.ui.JournalV3Visuals;
import de.quest.client.ui.KingdomUiHints;
import de.quest.kingdom.BuildingScanner;
import de.quest.network.BuildingPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;

/** Private checklist: the server supplies evidence, choices and permissions. */
public final class BuildingScreen extends CompatScreen {
    private final KingdomUiHints hints=new KingdomUiHints();
    private static final String TEXT = "screen.village-quest.building.";
    private static final int W = 448, H = 366, INK = 0xFF3E2918, MUTED = 0xFF80694F;
    private static List<BlockPos> highlights = List.of();
    private static ClientLevel highlightLevel;
    private static int highlightTicks;
    private BuildingPayloads.View data;
    private final List<Control> controls = new ArrayList<>();
    private int page;
    private EditBox nameField;
    private BuildingPayloads.Kind naming;
    private boolean releasing, closed;
    private boolean namingPending;
    private boolean villageEditing;
    private enum MarketPage { NONE, PLACES, TRAVEL }
    private MarketPage marketPage=MarketPage.NONE;
    private int travelIndex,travelDetailPage;
    private boolean projectEditing;
    private enum DiplomacyParent { COUNCIL, PROJECTS, RELATIONS }
    private DiplomacyParent diplomacyParent = DiplomacyParent.COUNCIL;
    private int deskHeartbeat;
    private boolean diplomacyEditing;
    private boolean crisisEditing;
    private long crisisPending=-1;
    private int crisisPendingTicks;
    private boolean compactEditing;
    private boolean councilBuildings, councilTrade;
    private String councilDestination="";
    private static final java.util.concurrent.atomic.AtomicLong COMPACT_REQUESTS = new java.util.concurrent.atomic.AtomicLong();

    private enum CompactTab { OVERVIEW, PROJECTS, CHRONICLE }
    private BuildingPayloads.CompactSection councilOptions;
    private static final String COMPACT = "screen.village-quest.compacts.";
    private CompactTab compactTab = CompactTab.OVERVIEW;
    private int compactPage, compactNameEmblem = -1;
    private UUID compactPending;
    private int compactPendingTicks;
    private Component compactFeedback = Component.empty();
    private boolean compactTimedOut;
    private boolean compactFailed, roadDiplomacy;
    private static final int COMPACT_TOP = 100, COMPACT_BOTTOM = 290;
    private static final int COUNCIL_BOTTOM = 313;
    private int compactScroll, compactScrollLimit;
    private int crisisCardsScroll, crisisCardsLimit;
    private final de.quest.client.ui.InstructionScroll compactStatus = new de.quest.client.ui.InstructionScroll();
    private int compactFocus = -1;
    private UUID compactNameToken;
    private final de.quest.client.ui.InstructionScroll crisisInstructions = new de.quest.client.ui.InstructionScroll();
    private final de.quest.client.ui.InstructionScroll diplomacyInstructions = new de.quest.client.ui.InstructionScroll();
    private boolean relationEditing,relationHome,relationDetails;
    private boolean relationList=true;
    private int relationDetailPage;
    private int partnerIndex,dealType,dealTerms;
    private long offerPendingRevision=-1;
    private int offerPendingTicks,offerPendingType;
    private UUID offerPendingPartner;
    private BuildingPayloads.Deal offerPendingDeal;
    private int placeSlot,placeScroll,placeScrollLimit,placeAlternative;
    private BlockPos placeDetails;
    private int checkHelp=-1;

    public BuildingScreen(BuildingPayloads.View data) {
        super(Component.translatable(TEXT + "title")); this.data = data;
    }
    void selectTourPage(String page) {
        marketPage=page.equals("places")?MarketPage.PLACES:page.equals("travel")?MarketPage.TRAVEL:MarketPage.NONE; projectEditing=page.equals("projects");
        relationEditing=page.equals("relations") || page.equals("relations_net"); relationList=!page.equals("relations_net");
        diplomacyEditing=page.equals("diplomacy"); crisisEditing=page.equals("crisis") || page.equals("qa14_wagon"); villageEditing=page.equals("village_choice");
        releasing=page.equals("release"); if(page.equals("check_help")) checkHelp=0;
        councilBuildings=page.equals("buildings");
        if(page.equals("naming")) naming=BuildingPayloads.Kind.RENAME;
        if(page.equals("qa11_charter")) focusCouncilPage("charter");
        if (page.startsWith("qa13_")) {
            openCompact();
            if (page.equals("qa13_projects")) compactTab=CompactTab.PROJECTS;
            if (page.equals("qa13_chronicle")) compactTab=CompactTab.CHRONICLE;
            if (page.equals("qa13_road_diplomacy")) {
                roadDiplomacy=true;
                compactFailed=true;
                compactFeedback=Component.translatable(COMPACT+"desk_expired");
            }
        }
    }
    public UUID session() { return data.session(); }
    public void focusCouncilPage(String destination) {
        councilDestination=destination;
        if (councilDestination.equals("charter") && data.compact().visible()) {
            openCompact();
            for (int i=0;i<data.compact().buttons().size();i++) {
                if (data.compact().buttons().get(i).emblem()==0 && nameField!=null) {
                    editCompactName(i);
                    break;
                }
            }
            if (nameField!=null) councilDestination="";
        } else if (councilDestination.equals("mediation") && !data.diplomacy().crisis().phase().equals("none")) {
            diplomacyEditing=true;
            crisisEditing=!data.diplomacy().crisis().kind().equals("loyalty");
            councilDestination="";
        } else if (councilDestination.equals("kingdom") && data.compact().visible()) {
            openCompact();
            councilDestination="";
        }
    }

    private void openCompact() {
        compactEditing=true;
        compactPage=0;
        compactTab=CompactTab.OVERVIEW;
        compactFocus=-1;
        compactScroll=0;
        compactScrollLimit=0;
        councilOptions=null;
        roadDiplomacy=false;
    }
    public void updateData(BuildingPayloads.View updated) {
        if (!updated.session().equals(session()) || updated.revision() < data.revision()) return;
        if (crisisPending>=0 && (!updated.diplomacy().crisis().id().equals(data.diplomacy().crisis().id())
                || updated.diplomacy().crisis().revision()!=data.diplomacy().crisis().revision()
                || updated.revision()>crisisPending && !updated.feedback().isBlank())) crisisPending=-1;
        if(offerPendingRevision>=0 && updated.revision()>offerPendingRevision && offerPendingPartner!=null)
            updated.diplomacy().partners().stream().filter(p -> p.village().equals(offerPendingPartner))
                    .filter(p -> !p.deals().get(offerPendingType).equals(offerPendingDeal)).findFirst()
                    .ifPresent(p -> { offerPendingRevision=-1;offerPendingTicks=0;offerPendingPartner=null;offerPendingDeal=null; });
        if(naming!=null && naming!=BuildingPayloads.Kind.COMPACT_ACTION && (!updated.selectedVillage().equals(data.selectedVillage())
                || naming!=BuildingPayloads.Kind.FOUND && !updated.manageable())) cancelName();
        if(naming==BuildingPayloads.Kind.CONFIRM && updated.binding()==BuildingPayloads.Binding.REGISTERED) cancelName();
        // A routine UNKNOWN/disabled preview is not a cancellation of the player's draft.
        if((naming==BuildingPayloads.Kind.FOUND || naming==BuildingPayloads.Kind.CONFIRM) && namingPending) namingPending=updated.feedback().equals(TEXT+"checking");
        UUID previousTraveler=data.marketLayout().travel().isEmpty()?BuildingPayloads.NONE:data.marketLayout().travel().get(Math.min(travelIndex,data.marketLayout().travel().size()-1)).person();
        UUID previous=data.diplomacy().partners().isEmpty()?BuildingPayloads.NONE:data.diplomacy().partners().get(Math.min(partnerIndex,data.diplomacy().partners().size()-1)).village();
        if (!updated.selectedVillage().equals(data.selectedVillage())
                || updated.compact().contactPage() != data.compact().contactPage()) compactPage = 0;
        data = updated; page = Math.min(page, Math.max(0, (data.villages().size() - 1) / 4));
        if (!councilDestination.isEmpty()) focusCouncilPage(councilDestination);
        for(int i=0;i<data.marketLayout().travel().size();i++) if(data.marketLayout().travel().get(i).person().equals(previousTraveler)) { travelIndex=i; break; }
        for(int i=0;i<data.diplomacy().partners().size();i++) if(data.diplomacy().partners().get(i).village().equals(previous)) { partnerIndex=i; break; }
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected boolean suppressInventoryKeyClose() { return naming != null && nameField != null && nameField.isFocused(); }
    @Override protected void init() {
        String old = nameField == null ? data.name() : nameField.getValue();
        nameField = new EditBox(font, (width-W)/2+16+80, (height-H)/2+10+159, 256, 20, Component.translatable(TEXT + "name"));
        nameField.setMaxLength(96); nameField.setBordered(false); nameField.setTextColor(INK);
        nameField.setTextShadow(false); nameField.setTextColorUneditable(MUTED); nameField.setValue(old);
        nameField.setVisible(naming != null); addRenderableWidget(nameField);
        positionNameField();
        if (!councilDestination.isEmpty()) focusCouncilPage(councilDestination);
    }
    private static String text(String suffix, Object... args) { return Component.translatable(TEXT + suffix, args).getString(); }
    private void line(GuiGraphics g, String value, int x, int y, int width, int color) {
        VillageUiTheme.drawStringScaled(g, font, VillageUiTheme.ellipsize(font, value, (int)(width/.8f)), x, y, color, .8f);
    }
    private void button(GuiGraphics g, int left, int top, int x, int y, int w, String label, boolean enabled,
                        boolean active, int mx, int my, Runnable action) {
        if(label.equals(text("close"))) {
            var box=KingdomUiAssets.closeBounds(left-16,top-10,W,H);
            KingdomUiAssets.closeButton(g,left-16,top-10,W,H,box.contains(mx,my));
            if(box.contains(mx,my)) hints.setTooltipForNextFrame(font,Component.literal(text(naming!=null||releasing||marketPage!=MarketPage.NONE||villageEditing||projectEditing||diplomacyEditing||crisisEditing||relationEditing||councilBuildings||councilTrade||checkHelp>=0?"back":"close")),mx,my);
            controls.add(new Control(box.x(),box.y(),box.width(),enabled,action,box.height())); return;
        }
        if(label.equals(text(data.range()==BuildingScanner.Range.BASIC?"extend":"basic")) && within(mx,my,left+x,top+y+24,w,18))
            hints.setTooltipForNextFrame(font,Component.literal(text("scan_dimensions",2*data.range().horizontal+1,2*data.range().vertical+1,
                    2*data.range().horizontal+1,data.range().horizontal,data.range().vertical)),mx,my);
        if(y>=42)y+=24;
        boolean hover = within(mx, my, left+x, top+y, w, 18);
        VillageUiTheme.drawButton(g, font, left+x, top+y, w, 18, label, enabled, hover, active);
        if (hover) {
            String reason="";
            if(!enabled) {
                if(label.equals(text("found"))) reason=foundingNext();
                else if(label.equals(buildingAction())) reason=text(data.feedback().equals(TEXT+"checking")?"checking":data.selectedVillage().equals(BuildingPayloads.NONE)?"auto_no_village":!data.manageable()?"mandate_required":"found_missing");
                else if(label.equals(text("recognition_confirm"))) reason=text(!data.manageable()?"mandate_required":"recognition_missing");
                else if(label.equals(text("save")) && namingPending) reason=text("name_checking");
                else if(label.equals(text("mark"))) reason=text("check_no_targets");
                else if(label.equals(text("release")) || label.equals(text("places"))) reason=text("anchor_required");
            }
            hints.setTooltipForNextFrame(font,Component.literal(label+(reason.isBlank()?"":"\n"+reason)),mx,my);
            if(label.equals(text(data.range()==BuildingScanner.Range.BASIC?"extend":"basic")))
                hints.setTooltipForNextFrame(font,Component.literal(label+"\n"+text("scan_dimensions",2*data.range().horizontal+1,
                        2*data.range().vertical+1,2*data.range().horizontal+1,data.range().horizontal,data.range().vertical)),mx,my);
        }
        controls.add(new Control(left+x, top+y, w, enabled, action));
    }
    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        VillageUiTheme.drawScreenShade(g, width, height); controls.clear(); hints.clear();
        int mx = responsiveMouseX(mouseX, W, H), my = responsiveMouseY(mouseY, W, H);
        float scale = beginResponsivePanel(g, W, H);
        try {
            int l = (width-W)/2+16, t = (height-H)/2+10;
            JournalV3Visuals.insetBoard(g,l-16,t-10,W,H);
            if (charterEditor()) renderCharter(g,l,t,mx,my);
            else if (naming!=null || releasing) {
                controls.clear(); subpage(g,l,t,text(naming!=null?"name":"release"),KingdomUiAssets.DetailIcon.THRONE);
                button(g,l,t,376,10,24,text("close"),true,false,mx,my,() -> { cancelName(); releasing=false; });
                if (naming!=null) {
                    line(g,naming == BuildingPayloads.Kind.COMPACT_ACTION ? compactText("name") : text("name"),
                            l+80,t+137,256,INK);
                    g.fill(l+76,t+154,l+340,t+177,0xFFE2CFAB);
                    boolean validName=de.quest.kingdom.LivingKingdomsState.validName(nameField.getValue());
                    String normalized=java.text.Normalizer.normalize(nameField.getValue().strip(),java.text.Normalizer.Form.NFC);
                    line(g,text("name_count",normalized.codePointCount(0,normalized.length())),l+244,t+137,92,validName||nameField.getValue().isEmpty()?MUTED:0xFF9A3D32);
                    VillageUiTheme.drawWrappedScaled(g,font,text(validName||nameField.getValue().isEmpty()?"name_help":"name_invalid"),l+80,t+182,256,
                            validName||nameField.getValue().isEmpty()?MUTED:0xFF9A3D32,.72f,2);
                    button(g,l,t,79,203,123,text("save"),validName&&!namingPending,false,mx,my,this::saveName);
                    if(naming==BuildingPayloads.Kind.FOUND || naming==BuildingPayloads.Kind.CONFIRM) {
                        String progress=namingPending?text("name_checking"):!data.feedback().isBlank()?Component.translatable(data.feedback()).getString():naming==BuildingPayloads.Kind.FOUND&&!data.canFound()?foundingNext():text("name_submit_hint");
                        VillageUiTheme.drawWrappedScaled(g,font,progress,l+70,t+238,276,INK,.72f,4);
                    }
                } else {
                    VillageUiTheme.drawWrappedScaled(g,font,text("release_question"),l+80,t+137,256,INK,.8f,4);
                    button(g,l,t,79,183,123,text("release"),registered()&&data.manageable(),false,mx,my,
                            () -> { action(BuildingPayloads.Kind.RELEASE); releasing=false; });
                }
                button(g,l,t,214,naming==null?183:203,123,text("cancel"),true,false,mx,my,() -> { cancelName(); releasing=false; });
            } else if (checkHelp>=0) renderCheckHelp(g,l,t,mx,my);
            else if (crisisEditing) renderCrisis(g,l,t,mx,my);
            else if (relationEditing) renderRelations(g,l,t,mx,my);
            else if (villageEditing) renderVillageChoices(g,l,t,mx,my);
            else if (marketPage==MarketPage.PLACES) renderMarketPlaces(g,l,t,mx,my);
            else if (marketPage==MarketPage.TRAVEL) renderMarketTravel(g,l,t,mx,my);
            else if (projectEditing) renderProjects(g,l,t,mx,my);
            else if (diplomacyEditing) renderDiplomacy(g,l,t,mx,my);
            else if (compactEditing) renderCompact(g,l,t,mx,my);
            else if (data.role()==BuildingScanner.Role.COUNCIL && data.binding()==BuildingPayloads.Binding.REGISTERED
                    && data.status()==BuildingScanner.Status.VALID && !councilBuildings)
                renderCouncilHub(g,l,t,mx,my);
            else if (data.role()==BuildingScanner.Role.COUNCIL) renderCouncil(g,l,t,mx,my);
            else renderAnchor(g,l,t,mx,my);
            super.render(g,mx,my,delta);
            hints.draw(g,font,l,t,W,H);
        } finally { endResponsivePanel(g,scale); }
    }
    private void subpage(GuiGraphics g,int l,int t,String title,KingdomUiAssets.DetailIcon icon) {
        subpage(g,l,t,title,icon,94,190);
    }

    private void subpage(GuiGraphics g,int l,int t,String title,KingdomUiAssets.DetailIcon icon,int cardTop,int cardHeight) {
        hints.clear();
        JournalV3Visuals.insetBoard(g,l-16,t-10,W,H); KingdomUiAssets.managementHeader(g,font,title,icon,l-16,t-10,W);
        KingdomUiAssets.card(g,l+26,t+cardTop,363,cardHeight,false);
    }
    private void renderAnchor(GuiGraphics g,int l,int t,int mx,int my) {
        KingdomUiAssets.managementHeader(g,font,text("role."+data.role().name().toLowerCase(Locale.ROOT)),KingdomUiAssets.buildingIcon(data.role()),l-16,t-10,W);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,this::onClose);
        line(g,buildingStatus(),l+18,t+72,380,data.status()==BuildingScanner.Status.VALID?0xFF306C42:MUTED);
        if(within(mx,my,l+18,t+66,380,20)) hints.setTooltipForNextFrame(font,List.of(
                Component.literal(buildingStatus()),Component.literal(membershipHelp())),mx,my);
        KingdomUiAssets.card(g,l+18,t+92,228,153,false);
        KingdomUiAssets.section(g,font,text("building_check"),l+18,t+92,228,data.status()==BuildingScanner.Status.VALID);
        for(int i=0;i<data.rows().size();i++) drawCheckRow(g,l,t,mx,my,i,228);
        if(data.rows().isEmpty()) VillageUiTheme.drawWrappedScaled(g,font,text("checking"),l+26,t+120,212,MUTED,.8f,4);
        KingdomUiAssets.card(g,l+254,t+92,144,217,false);
        KingdomUiAssets.section(g,font,text("village_membership"),l+254,t+92,144,registered());
        boolean selected=!data.selectedVillage().equals(BuildingPayloads.NONE),official=registered();
        VillageUiTheme.drawWrappedScaled(g,font,selected?data.name():text("unassigned"),l+262,t+117,128,INK,.8f,3);
        VillageUiTheme.drawWrappedScaled(g,font,membershipHelp(),l+262,t+144,128,MUTED,.72f,5);
        if(needsVillageChoice()) button(g,l,t,262,168,128,text("choose_village"),true,false,mx,my,() -> villageEditing=true);
        if(data.binding()!=BuildingPayloads.Binding.REGISTERED) button(g,l,t,262,190,128,buildingAction(),selected&&data.manageable()&&data.status()==BuildingScanner.Status.VALID&&!data.feedback().equals(TEXT+"checking"),false,mx,my,() -> action(BuildingPayloads.Kind.CONFIRM));
        else VillageUiTheme.drawWrappedScaled(g,font,text("registered_to",data.name()),l+262,t+204,128,0xFF306C42,.75f,3);
        if(selected&&!data.manageable()) button(g,l,t,262,212,128,text("mandate"),true,false,mx,my,() -> action(BuildingPayloads.Kind.MANDATE));
        if(data.role()==BuildingScanner.Role.MARKET&&official) button(g,l,t,262,234,128,text("places"),true,false,mx,my,() -> marketPage=MarketPage.PLACES);
        if(data.manageable()&&official) button(g,l,t,262,256,128,text("release"),true,false,mx,my,() -> releasing=true);
        button(g,l,t,18,226,110,text("recheck"),true,false,mx,my,() -> action(BuildingPayloads.Kind.RECHECK));
        button(g,l,t,134,226,112,text(data.range()==BuildingScanner.Range.BASIC?"extend":"basic"),true,false,mx,my,() -> action(BuildingPayloads.Kind.EXTEND));
        boolean hasOpening=!data.innOpening().getString().isBlank();
        if (hasOpening) {
            VillageUiTheme.drawWrappedScaled(g,font,data.innOpening().getString(),l+22,t+278,220,INK,.72f,3);
            if(within(mx,my,l+18,t+276,228,28)) hints.setTooltipForNextFrame(font,List.of(data.innOpening(),
                    Component.translatable("screen.village-quest.inn.opening.conditions")),mx,my);
        }
        String feedback=data.feedback().isBlank()?(data.status()!=BuildingScanner.Status.VALID?text("found_missing"):""):Component.translatable(data.feedback()).getString();
        int feedbackY=hasOpening?308:277;
        VillageUiTheme.drawWrappedScaled(g,font,feedback,l+22,t+feedbackY,220,INK,.72f,4);
        if(within(mx,my,l+18,t+feedbackY-2,228,34)) hints.setTooltipForNextFrame(font,Component.literal(feedback),mx,my);
    }
    private boolean registered() { return data.binding()==BuildingPayloads.Binding.REGISTERED || data.binding()==BuildingPayloads.Binding.CHANGED; }
    private boolean needsVillageChoice() { return !registered() && data.villages().size()>1; }
    private String buildingAction() {
        return text(switch(data.binding()) {
            case CHANGED -> "apply_area";
            case ELSEWHERE -> "move_building";
            default -> data.role()==BuildingScanner.Role.COUNCIL?"open_council":"open_building";
        },text("role."+data.role().name().toLowerCase(Locale.ROOT)));
    }
    private String buildingStatus() {
        return registered()?text(data.status()==BuildingScanner.Status.VALID?"registered_ready":data.status()==BuildingScanner.Status.UNKNOWN?"registered_checking":"registered_repairs")
                :text("status."+data.status().name().toLowerCase(Locale.ROOT));
    }
    private String membershipHelp() {
        return text(data.binding()==BuildingPayloads.Binding.CHANGED?"area_pending":registered()?"membership_saved":data.villages().isEmpty()?"auto_no_village":data.selectedVillage().equals(BuildingPayloads.NONE)?"auto_ambiguous":!data.manageable()?"mandate_required":"auto_detected");
    }
    private void drawCheckRow(GuiGraphics g,int l,int t,int mx,int my,int i,int w) {
        var row=data.rows().get(i); int y=89+i*16;
        if(i%2==1) g.fill(l+20,t+y+24-1,l+16+w,t+y+24+15,0x18A68C56);
        drawCheckIcon(g,row.check(),l+22,t+y+24-1);
        String label=text("check."+row.check().name().toLowerCase(Locale.ROOT));
        VillageUiTheme.drawWrappedScaled(g,font,label,l+40,t+y+24,w-72,INK,.7f,2);
        line(g,row.found()+"/"+row.required(),l+w-27,t+y+24+3,26,row.passed()?0xFF306C42:0xFF9A3D32);
        controls.add(new Control(l+20,t+y+24-1,w-4,true,() -> checkHelp=i,16));
        if(within(mx,my,l+20,t+y+24-1,w-4,16)) hints.setTooltipForNextFrame(font,List.of(Component.literal(label),
                Component.literal(checkHint(data.role(),row.check())),Component.translatable(TEXT+"open_details")),mx,my);
    }
    public static String checkHint(BuildingScanner.Role role,BuildingScanner.Check check) {
        String key=check.name().toLowerCase(Locale.ROOT);
        if(check==BuildingScanner.Check.SEATS || check==BuildingScanner.Check.CONTAINERS)
            return text("hint."+role.name().toLowerCase(Locale.ROOT)+"."+key);
        return text("hint."+key);
    }
    private String foundingNext() {
        if(data.status()!=BuildingScanner.Status.VALID) return text("found_missing");

        return text(data.canFound()?"found_ready":"found_locked");
    }
    private void renderCouncil(GuiGraphics g,int l,int t,int mx,int my) {
        boolean founding=data.selectedVillage().equals(BuildingPayloads.NONE) && data.villages().isEmpty();
        boolean official=registered();
        KingdomUiAssets.managementHeader(g,font,text(official?"nav_buildings":"council_registration"),KingdomUiAssets.DetailIcon.THRONE,l-16,t-10,W);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,this::onClose);
        KingdomUiAssets.card(g,l+18,t+42,380,43,false);
        KingdomUiAssets.detailIcon(g,KingdomUiAssets.DetailIcon.THRONE,l+24,t+50,24);
        String village=data.selectedVillage().equals(BuildingPayloads.NONE)?text("unassigned"):data.name();
        JournalV3Visuals.heading(g,font,village,l+54,t+50,needsVillageChoice()?214:336,1.1f,INK);
        line(g,buildingStatus(),l+54,t+68,needsVillageChoice()?214:336,
                data.status()==BuildingScanner.Status.VALID?0xFF306C42:MUTED);
        if(within(mx,my,l+54,t+48,needsVillageChoice()?214:336,32))
            hints.setTooltipForNextFrame(font,Component.literal(village+"\n"+buildingStatus()),mx,my);
        if(needsVillageChoice()) button(g,l,t,278,44,120,text("choose_village"),true,false,mx,my,() -> villageEditing=true);
        KingdomUiAssets.card(g,l+18,t+93,180,149,false);
        KingdomUiAssets.section(g,font,text("council_criteria"),l+18,t+93,180,data.status()==BuildingScanner.Status.VALID);
        for(int i=0;i<data.rows().size();i++) drawCheckRow(g,l,t,mx,my,i,180);
        if(data.rows().isEmpty()) VillageUiTheme.drawWrappedScaled(g,font,text("checking"),l+28,t+123,160,MUTED,.8f,4);
        button(g,l,t,24,194,81,text("recheck"),true,false,mx,my,() -> action(BuildingPayloads.Kind.RECHECK));
        button(g,l,t,109,194,83,text(data.range()==BuildingScanner.Range.BASIC?"extend":"basic"),true,false,mx,my,() -> action(BuildingPayloads.Kind.EXTEND));
        if (official) renderCouncilManagement(g,l,t,mx,my);
        else renderCouncilRegistration(g,l,t,mx,my,founding);
        String feedback=data.feedback().isBlank()?(official?membershipHelp():founding?foundingNext():membershipHelp())
                :Component.translatable(data.feedback()).getString();
        VillageUiTheme.drawWrappedScaled(g,font,feedback,l+25,t+251,166,INK,.75f,5);
        if(within(mx,my,l+18,t+246,180,51)) hints.setTooltipForNextFrame(font,Component.literal(feedback),mx,my);
    }

    private void renderCouncilRegistration(GuiGraphics g,int l,int t,int mx,int my,boolean founding) {
        KingdomUiAssets.card(g,l+206,t+93,192,199,false);
        KingdomUiAssets.section(g,font,text(founding?"population_later":"village_membership"),l+206,t+93,192,false);
        if(founding) {
            requirement(g,l,t,89,KingdomUiAssets.DetailIcon.ADULT,text("require_adults"),data.foundingObserved()?data.adults()+" / 3":"?",data.adults()>=3&&data.foundingObserved());
            requirement(g,l,t,109,KingdomUiAssets.DetailIcon.BED,text("require_beds"),data.foundingObserved()?data.beds()+" / 3":"?",data.beds()>=3&&data.foundingObserved());
            requirement(g,l,t,129,KingdomUiAssets.DetailIcon.JOB,text("require_job"),data.foundingObserved()?(data.job()?"1 / 1":"0 / 1"):"?",data.job()&&data.foundingObserved());
            VillageUiTheme.drawWrappedScaled(g,font,text("founding_help"),l+214,t+175,176,INK,.7f,4);
            if(within(mx,my,l+210,t+111,184,58)) hints.setTooltipForNextFrame(font,Component.literal(text(my<t+131?"found_adults":my<t+151?"found_beds":"found_job")),mx,my);
        } else if(!data.selectedVillage().equals(BuildingPayloads.NONE) && !data.manageable()) {
            showCouncilMandate(g,l,t,mx,my,119,179);
        } else {
            VillageUiTheme.drawWrappedScaled(g,font,text("council_open_intro"),l+214,t+119,176,INK,.8f,6);
        }
        boolean ready=data.status()==BuildingScanner.Status.VALID && (founding?data.canFound():!data.selectedVillage().equals(BuildingPayloads.NONE)&&data.manageable());
        button(g,l,t,214,241,176,founding?text("found"):buildingAction(),ready&&!data.feedback().equals(TEXT+"checking"),false,mx,my,
                () -> { if(founding) name(BuildingPayloads.Kind.FOUND); else if(data.binding()==BuildingPayloads.Binding.UNREGISTERED) name(BuildingPayloads.Kind.CONFIRM); else action(BuildingPayloads.Kind.CONFIRM); });
    }

    private void renderCouncilManagement(GuiGraphics g,int l,int t,int mx,int my) {
        KingdomUiAssets.card(g,l+206,t+93,192,data.manageable()?95:166,false);
        KingdomUiAssets.section(g,font,text("council_village_actions"),l+206,t+93,192,true);
        if (data.binding()==BuildingPayloads.Binding.CHANGED) {
            boolean ready=data.manageable()&&data.status()==BuildingScanner.Status.VALID&&!data.feedback().equals(TEXT+"checking");
            button(g,l,t,24,276,168,buildingAction(),ready,false,mx,my,() -> action(BuildingPayloads.Kind.CONFIRM));
        }
        if(data.manageable()) {
            button(g,l,t,214,94,84,text("projects"),true,false,mx,my,() -> projectEditing=true);
            button(g,l,t,304,94,86,text("rename"),true,false,mx,my,() -> name(BuildingPayloads.Kind.RENAME));
        } else {
            showCouncilMandate(g,l,t,mx,my,118,166);
        }
        int y=data.manageable()?118:186;
        button(g,l,t,214,y,176,text("relations"),true,false,mx,my,() -> {relationEditing=true;relationHome=false;relationDetailPage=0;});
        if (data.compact().visible()) button(g,l,t,214,y+23,176,
                compactText(data.compact().crowned()?"council_title":"title"),true,false,mx,my,this::openCompact);
        if(data.manageable()) {
            KingdomUiAssets.card(g,l+206,t+193,192,71,false);
            KingdomUiAssets.section(g,font,text("council_anchor_actions"),l+206,t+193,192,false);
            councilSecondary(g,l,t,mx,my,214,215,176,text("story_target"),() -> action(BuildingPayloads.Kind.REBIND));
            // Release opens the existing confirmation and never sends directly from this page.
            councilSecondary(g,l,t,mx,my,214,238,176,text("release"),() -> releasing=true);
        }
    }

    private void showCouncilMandate(GuiGraphics g,int l,int t,int mx,int my,int textY,int buttonY) {
        VillageUiTheme.drawWrappedScaled(g,font,text("council_mandate_requirement",de.quest.shrine.VillageBondLevel.TRUSTED.label()),
                l+214,t+textY,176,INK,.75f,5);
        button(g,l,t,214,buttonY-24,176,text("mandate"),true,false,mx,my,() -> action(BuildingPayloads.Kind.MANDATE));
    }

    private void councilSecondary(GuiGraphics g,int l,int t,int mx,int my,int x,int y,int w,String label,Runnable action) {
        boolean hover=within(mx,my,l+x,t+y,w,18);
        VillageUiTheme.drawButton(g,font,l+x,t+y,w,18,label,true,hover,false,VillageUiTheme.ButtonTone.PAPER);
        if(hover) hints.setTooltipForNextFrame(font,Component.literal(label),mx,my);
        controls.add(new Control(l+x,t+y,w,true,action));
    }

    private void renderCouncilHub(GuiGraphics g,int l,int t,int mx,int my) {
        subpage(g,l,t,text(councilTrade?"nav_trade":"council_title"),KingdomUiAssets.DetailIcon.THRONE,43,265);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,this::onClose);
        JournalV3Visuals.heading(g,font,data.name(),l+41,t+54,226,1.35f,INK);
        if (councilTrade) {
            button(g,l,t,40,136,330,Component.translatable("screen.village-quest.journal.quests.open_routes").getString(),
                    true,false,mx,my,()->de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.CARAVAN_MAP,"routes"));
            return;
        }
        JournalV3Visuals.illustration(g,QuestArtwork.Motif.COMPACTS_MEETING.largeTexture(),l+264,t+52,111,42);
        String realm=data.compact().lines().stream().filter(entry -> compactKey(entry).equals("realm"))
                .findFirst().map(Component::getString).orElseGet(() -> text("council_no_realm"));
        VillageUiTheme.drawWrappedScaled(g,font,realm,l+42,t+75,214,INK,.8f,2);
        if(within(mx,my,l+39,t+73,218,23)) hints.setTooltipForNextFrame(font,Component.literal(realm),mx,my);
        var crisis = data.diplomacy().crisis();
        if (!crisis.phase().equals("none") && !crisis.phase().equals("resolved") && !crisis.phase().equals("lapsed"))
            line(g,text("crisis_phase."+crisis.phase()),l+42,t+99,210,0xFF875021);

        hubCard(g,l,t,mx,my,39,119,"nav_buildings","hub_buildings",KingdomUiAssets.DetailIcon.TABLE,true,()->councilBuildings=true);
        hubCard(g,l,t,mx,my,211,119,"diplomacy","hub_diplomacy",KingdomUiAssets.DetailIcon.BOOK,true,
                () -> enterDiplomacy(DiplomacyParent.COUNCIL));
        if (mediationGuided()) highlightLastControl(g);
        hubCard(g,l,t,mx,my,39,193,"nav_trade","hub_trade",KingdomUiAssets.DetailIcon.STALL_GREEN,true,()->councilTrade=true);
        hubCard(g,l,t,mx,my,211,193,"nav_kingdom","hub_kingdom",KingdomUiAssets.DetailIcon.THRONE,
                data.compact().visible() || data.manageable(), () -> { if(data.compact().visible()) openCompact(); else projectEditing=true; });
        if (guidedCompactAction()>=0) highlightLastControl(g);
    }

    private void hubCard(GuiGraphics g,int l,int t,int mx,int my,int x,int y,String title,String description,
                         KingdomUiAssets.DetailIcon icon,boolean enabled,Runnable open) {
        int cardWidth=164,cardHeight=64;
        boolean hover=within(mx,my,l+x,t+y,cardWidth,cardHeight);
        KingdomUiAssets.card(g,l+x,t+y,cardWidth,cardHeight,hover&&enabled);
        KingdomUiAssets.detailIcon(g,icon,l+x+8,t+y+12,23);
        VillageUiTheme.drawButton(g,font,l+x+36,t+y+10,118,19,text(title),enabled,hover,false);
        VillageUiTheme.drawWrappedScaled(g,font,text(description),l+x+36,t+y+35,118,MUTED,.75f,3);
        controls.add(new Control(l+x,t+y,cardWidth,enabled,open,cardHeight));
    }

    private boolean mediationGuided() {
        String pinned = de.quest.client.config.QuestTrackerFocus.current().quest();
        var mediation=data.diplomacy().crisis();
        return data.manageable() && !data.diplomacy().readOnly() && (pinned.isEmpty() || pinned.equals("special:promise"))
                && switch (mediation.phase()) {
                    case "open" -> mediation.heard()==3;
                    case "withdrawn" -> (mediation.heard()&2)!=0;
                    case "ready" -> true;
                    default -> false;
                };
    }

    private void highlightLastControl(GuiGraphics graphics) {
        var control=controls.getLast();
        if (control.enabled()) de.quest.client.ui.QuestGuidance.frame(graphics,control.x(),control.y(),control.width(),control.height());
    }
    private void renderCompact(GuiGraphics g, int l, int t, int mx, int my) {
        controls.clear();
        hints.clear();
        JournalV3Visuals.insetBoard(g,l-16,t-10,W,H);
        KingdomUiAssets.managementHeader(g,font,compactText(data.compact().crowned() ? "council_title" : "title"),
                KingdomUiAssets.DetailIcon.THRONE,l-16,t-10,W);
        button(g, l, t, 376, 10, 24, text("close"), true, false, mx, my, this::onClose);
        boolean road = roadActive();
        if (data.compact().crowned() && !road) {
            renderCrownCouncil(g, l, t, mx, my);
            drawCompactFocus(g);
            return;
        }
        KingdomUiAssets.card(g,l+26,t+94,363,199,false);
        if (road) {
            renderRoadDecision(g,l,t,mx,my);
            drawCompactFocus(g);
            return;
        }
        JournalV3Visuals.illustration(g,QuestArtwork.Motif.COMPACTS_MEETING.largeTexture(),l+136,t+33,144,54);
        var buttons = java.util.stream.IntStream.range(0,data.compact().buttons().size())
                .filter(i->data.compact().buttons().get(i).emblem()<=0).boxed().toList();
        var lines = data.compact().lines();
        int pages = Math.max(1, Math.max((buttons.size() + 4) / 5, (lines.size() + 3) / 4));
        compactPage = Math.min(compactPage, pages - 1);
        int y = 104;
        for (int i = compactPage * 4; i < Math.min(lines.size(), (compactPage + 1) * 4); i++) {
            var info = lines.get(i);
            line(g, info.getString(), l + 35, t + y, 344, INK);
            if (within(mx, my, l + 35, t + y, 344, 13)) hints.setTooltipForNextFrame(font, info, mx, my);
            y += 13;
        }
        for (int i = compactPage * 5; i < Math.min(buttons.size(), (compactPage + 1) * 5); i++) {
            int index = buttons.get(i);
            renderCompactOption(g, l, t, mx, my, index, 39, 136 + (i % 5) * 20, 332);
        }
        renderCompactFooter(g, l, t, mx, my, pages, true);
        drawCompactFocus(g);
    }

    private static final String ROAD = "screen.village-quest.compacts.road.";

    private boolean roadActive() {
        return data.compact().lines().stream().anyMatch(line ->
                de.quest.client.ui.QuestGuidance.key(line).equals(ROAD + "decision.intro"));
    }

    private BuildingPayloads.CompactButton roadOption(String name) {
        return data.compact().buttons().stream().filter(option ->
                de.quest.client.ui.QuestGuidance.key(option.label()).equals(ROAD + name)).findFirst().orElse(null);
    }

    private void renderRoadDecision(GuiGraphics g, int l, int t, int mx, int my) {
        JournalV3Visuals.illustration(g,QuestArtwork.Motif.ROAD_OF_CONCORD.largeTexture(),l+136,t+33,144,54);
        var panel = data.compact();
        Component intro = roadDiplomacy ? panel.lines().stream()
                .filter(line -> List.of(ROAD+"evidence",ROAD+"agreement").contains(de.quest.client.ui.QuestGuidance.key(line)))
                .findFirst().orElse(Component.empty()) : Component.translatable(ROAD+"decision.intro");
        var introLines = wrapCompact(intro.getString(), 334, .8f);
        int introHeight = introLines.size()*9 + 12;
        var decisions = panel.buttons().stream()
                .filter(option -> List.of("share_receipt","close_post","check_manifest","blame_courier").stream()
                        .anyMatch(key -> de.quest.client.ui.QuestGuidance.key(option.label()).equals(ROAD+key))).toList();
        var post = roadOption("find_post");
        var cards = List.of("diplomacy", "relief", "defence");
        var details = cards.stream().map(choice -> compactText("road.decision."+choice+".detail")).toList();
        var requirements = cards.stream().map(choice -> compactText(choice.equals("relief") && panel.lines().stream()
                .anyMatch(line -> de.quest.client.ui.QuestGuidance.key(line).equals(ROAD+"relief_ready"))
                ? "road.decision.relief.prepared" : "road.decision."+choice+".requirement")).toList();
        int maxCardHeight = java.util.stream.IntStream.range(0,cards.size())
                .map(i -> storyCardHeight(113, details.get(i), requirements.get(i))).max().orElse(0);
        int detailHeight = roadDiplomacy ? decisions.stream().mapToInt(option ->
                wrapCompact(roadConsequence(option).getString(), 334, .74f).size()*9 + 31).sum() + 24
                : maxCardHeight + (post==null?0:26);
        int contentHeight = introHeight + detailHeight + 4;
        compactScrollLimit=Math.max(0, contentHeight-(COMPACT_BOTTOM-COMPACT_TOP));
        compactScroll=Math.clamp(compactScroll,0,compactScrollLimit);
        int contentY=t+COMPACT_TOP-compactScroll;
        boolean hover = within(mx,my,l+30,t+COMPACT_TOP,351,COMPACT_BOTTOM-COMPACT_TOP);
        int first = controls.size();
        g.enableScissor(l+29,t+COMPACT_TOP,l+382,t+COMPACT_BOTTOM);
        try {
            compactLines(g,introLines,l+36,contentY+4,INK,.8f);
            int y=contentY+introHeight;
            if (roadDiplomacy) {
                for (var choice:decisions) {
                    var explanation=roadConsequence(choice);
                    button(g,l,t,36,y-t-24,334,choice.label().getString(),compactPending==null,false,mx,hover?my:-1,
                            ()->compactAction(choice.token(),""));
                    var control=controls.getLast();
                    if (hover && within(mx,my,control.x(),control.y(),control.width(),control.height()))
                        hints.setTooltipForNextFrame(font,explanation,mx,my);
                    y=compactLines(g,wrapCompact(explanation.getString(),334,.74f),l+38,y+21,MUTED,.74f)+10;
                }
                button(g,l,t,36,y-t-24,124,text("back"),compactPending==null,false,mx,hover?my:-1,this::onClose);
            } else {
                if (post!=null) {
                    button(g,l,t,36,y-t-24,334,post.label().getString(),compactPending==null,false,mx,hover?my:-1,
                            ()->compactAction(post.token(),""));
                    boolean needsLocation=panel.lines().stream().anyMatch(line ->
                            de.quest.client.ui.QuestGuidance.key(line).equals(ROAD+"ask_council"));
                    String pin=de.quest.client.config.QuestTrackerFocus.current().quest();
                    if (needsLocation && (pin.isEmpty() || pin.equals("story:kingdom:crowns_and_compacts"))) highlightLastControl(g);
                    y+=26;
                }
                for (int i=0;i<cards.size();i++) {
                    var choice=cards.get(i);
                    var option=switch(choice) {
                        case "diplomacy" -> roadOption("check_manifest")==null ? roadOption("share_receipt") : roadOption("check_manifest");
                        case "relief" -> roadOption("prepare_relief");
                        default -> roadOption("prepare_defence");
                    };
                    storyCard(g,l+30+i*117,y,113,maxCardHeight,mx,hover?my:-1,List.of("talk","trade","active").get(i),
                            compactText("road.decision."+choice+".title"),details.get(i),requirements.get(i),
                            compactText("road.decision."+choice+".select"),option!=null && compactPending==null,() -> {
                                if (choice.equals("diplomacy")) {
                                    roadDiplomacy=true;
                                    compactScroll=0;
                                } else compactAction(option.token(),"");
                            });
                }
            }
        } finally { g.disableScissor(); }
        finishCompactScroll(g,l,t,COMPACT_BOTTOM,contentHeight,first);
        renderCompactFooter(g,l,t,mx,my,1,false);
    }

    private static Component roadConsequence(BuildingPayloads.CompactButton option) {
        return Component.translatable(de.quest.client.ui.QuestGuidance.key(option.label())+".consequence");
    }

    private List<String> wrapCompact(String text, int width, float scale) {
        return text.isBlank() ? List.of() : VillageUiTheme.wrapScaledLines(font,text,width,scale);
    }

    private int compactLines(GuiGraphics g,List<String> lines,int x,int y,int color,float scale) {
        for (String line:lines) {
            VillageUiTheme.drawStringScaled(g,font,line,x,y,color,scale);
            y+=9;
        }
        return y;
    }

    private void finishCompactScroll(GuiGraphics g,int l,int t,int bottom,int contentHeight,int firstControl) {
        controls.subList(firstControl,controls.size()).removeIf(control ->
                control.y()<t+COMPACT_TOP || control.y()+control.height()>t+bottom);
        int viewport=bottom-COMPACT_TOP;
        VillageUiTheme.drawScrollBar(g,l+380,t+COMPACT_TOP,viewport,viewport,contentHeight,compactScroll,compactScrollLimit);
    }

    private int storyCardHeight(int width,String detail,String requirement) {
        return 61 + 9*(wrapCompact(detail,width-14,.72f).size()+wrapCompact(requirement,width-14,.68f).size());
    }

    private void storyCard(GuiGraphics g,int x,int y,int w,int h,int mx,int my,String icon,
                           String title,String detail,String requirement,String action,boolean enabled,Runnable choose) {
        KingdomUiAssets.card(g,x,y,w,h,false);
        de.quest.client.ui.NpcDialogTheme.icon(g,icon,x+7,y+7,17);
        line(g,title,x+29,y+11,w-34,INK);
        int row=compactLines(g,wrapCompact(detail,w-14,.72f),x+7,y+29,INK,.72f);
        compactLines(g,wrapCompact(requirement,w-14,.68f),x+7,row+3,MUTED,.68f);
        int actionY=y+h-24;
        VillageUiTheme.drawButton(g,font,x+5,actionY,w-10,18,action,enabled,within(mx,my,x+5,actionY,w-10,18),false);
        if (within(mx,my,x,y,w,h)) hints.setTooltipForNextFrame(font,Component.literal(
                detail+(requirement.isEmpty()?"":"\n"+requirement)),mx,my);
        controls.add(new Control(x+5,actionY,w-10,enabled,choose));
    }

    private void renderCrownCouncil(GuiGraphics g, int l, int t, int mx, int my) {
        var panel=data.compact();
        var sovereign=panel.lines().stream().filter(line -> compactKey(line).equals("sovereign")).findFirst();
        int emblem=panel.realmEmblem();
        int accent = switch (emblem) {
            case 1 -> 0xFF3B716F;
            case 2 -> 0xFF695878;
            case 3 -> 0xFF5C667C;
            case 4 -> 0xFF786029;
            case 5 -> 0xFF78554A;
            default -> 0xFF4F6340;
        };
        g.fill(l+26,t+41,l+389,t+73,accent);
        g.fill(l+27,t+42,l+388,t+72,0x52302013);
        JournalV3Visuals.illustration(g,QuestArtwork.Motif.COMPACTS_CORONATION.largeTexture(),l+256,t+42,106,30);
        if (emblem>=0) {
            var stack=de.quest.kingdom.CrownCompactsRewards.previewBanner(minecraft.level==null?null:minecraft.level.registryAccess(),
                    de.quest.kingdom.CrownCompacts.Emblem.values()[emblem]);
            if (!stack.isEmpty()) {
                var pose=g.pose();
                pose.pushMatrix();
                try { pose.translate(l+36,t+46).scale(1.25f); g.renderFakeItem(stack,0,0); }
                finally { pose.popMatrix(); }
            }
        }
        JournalV3Visuals.heading(g,font,panel.realmName().isBlank()?compactText("council_title"):panel.realmName(),
                l+63,t+45,185,1f,0xFFF9E8B4);
        sovereign.ifPresent(line -> VillageUiTheme.drawWrappedScaled(g,font,line.getString(),l+63,t+58,185,0xFFF4E4C0,.74f,2));
        boolean showCouncilAction = councilOptions != null || hasCouncilOptions(BuildingPayloads.CompactSection.MANAGEMENT);
        int tabX = 35;
        for (var tab:CompactTab.values()) {
            int tabWidth = !showCouncilAction ? 112 : switch (tab) {
                case OVERVIEW -> 90;
                case PROJECTS -> 64;
                case CHRONICLE -> 65;
            };
            button(g,l,t,tabX,52,tabWidth,compactText("tab_"+tab.name().toLowerCase(Locale.ROOT)),
                    true,tab==compactTab && councilOptions==null,mx,my,() -> {
                        compactTab=tab; councilOptions=null; compactScroll=0; compactFocus=-1;
                    });
            tabX += tabWidth+4;
            if (councilOptions==null && tab==CompactTab.PROJECTS && compactTab!=tab
                    && (data.compact().buttons().stream().anyMatch(BuildingPayloads.CompactButton::guided)
                        || data.compact().lines().stream().anyMatch(entry -> compactKey(entry).startsWith("project.guide_"))))
                highlightLastControl(g);
        }
        if (councilOptions!=null)
            button(g,l,t,tabX,52,113,text("back"),compactPending==null,false,mx,my,this::onClose);
        else if (showCouncilAction)
            button(g,l,t,tabX,52,113,compactText("council_management"),compactPending==null,false,mx,my,
                    ()->openCouncilOptions(BuildingPayloads.CompactSection.MANAGEMENT));

        String status = compactStatusText();
        int statusRows = councilStatusRows(status);
        int contentBottom = councilContentBottom(statusRows);
        KingdomUiAssets.card(g,l+26,t+96,363,contentBottom-96+3,false);
        int first=controls.size();
        boolean hover = within(mx,my,l+30,t+COMPACT_TOP,351,contentBottom-COMPACT_TOP);
        int y=t+COMPACT_TOP+3-compactScroll;
        int start=y;
        int mouse=hover?my:-1;
        g.enableScissor(l+29,t+COMPACT_TOP,l+382,t+contentBottom);
        try {
            if (councilOptions!=null) {
                String heading=councilOptions==BuildingPayloads.CompactSection.AGENDA ? "council_change_agenda" : "council_management";
                y=councilSection(g,l,y,compactText(heading),accent);
                y=renderCouncilOptions(g,l,t,mx,mouse,y,councilOptions);
                if (y==start+21) y=councilLine(g,l,y,Component.translatable(COMPACT+"no_actions"),"info",mx,mouse,accent);
                if (councilOptions==BuildingPayloads.CompactSection.MANAGEMENT && panel.contactPages()>1) {
                    int page=panel.contactPage();
                    button(g,l,t,39,y-t-24,28,"‹",page>0 && compactPending==null,false,mx,mouse,()->compactContactPage(page-1));
                    button(g,l,t,343,y-t-24,28,"›",page+1<panel.contactPages() && compactPending==null,false,mx,mouse,()->compactContactPage(page+1));
                    line(g,compactText("contacts_page",page+1,panel.contactPages()),l+78,y+5,250,INK);
                    y+=24;
                }
            } else if (compactTab==CompactTab.CHRONICLE) {
                for (var entry:panel.chronicle()) {
                    String key=compactKey(entry);
                    String icon=key.startsWith("history.")?"talk":key.startsWith("project.")?"active":"turn_in";
                    y=councilLine(g,l,y,entry,icon,mx,mouse,accent);
                }
            } else if (compactTab==CompactTab.PROJECTS) {
                y=renderCouncilProjects(g,l,t,mx,mouse,y,accent);
            } else {
                var agenda=panel.lines().stream().filter(line->compactKey(line).equals("project.agenda_current")).findFirst();
                if (agenda.isPresent()) {
                    y=councilLine(g,l,y,agenda.orElseThrow(),"info",mx,mouse,accent);
                    if (hasCouncilOptions(BuildingPayloads.CompactSection.AGENDA)) {
                        button(g,l,t,39,y-t-24,154,compactText("council_change_agenda"),compactPending==null,false,mx,mouse,
                                ()->openCouncilOptions(BuildingPayloads.CompactSection.AGENDA));
                        y+=24;
                    }
                }
                var members=panel.lines().stream().filter(line->compactKey(line).equals("member")).toList();
                if (!members.isEmpty()) {
                    y=councilSection(g,l,y,compactText("council_members"),accent);
                    for (var member:members) y=councilLine(g,l,y,member,"talk",mx,mouse,accent);
                }
                y=councilSection(g,l,y,compactText("tab_projects"),accent);
                for (var entry:panel.lines()) {
                    String key=compactKey(entry);
                    if (key.equals("realm") || key.equals("sovereign") || key.equals("member") || key.equals("project.agenda_current")
                            || key.startsWith("road.")) continue;
                    y=councilLine(g,l,y,entry,"active",mx,mouse,accent);
                }

            }
        } finally { g.disableScissor(); }
        int height=y-start+6;
        compactScrollLimit=Math.max(0,height-(contentBottom-COMPACT_TOP));
        compactScroll=Math.clamp(compactScroll,0,compactScrollLimit);
        finishCompactScroll(g,l,t,contentBottom,height,first);
        if (statusRows>0) {
            int statusTop = councilStatusTop(statusRows);
            drawCompactStatus(g,l,t+statusTop,mx,my,status,compactPending==null && compactFailed,
                    COUNCIL_BOTTOM-statusTop,statusRows);
        }
    }

    private int councilStatusRows(String status) {
        return Math.min(3,wrapCompact(status,336,.78f).size());
    }

    private static int councilStatusTop(int rows) {
        return COUNCIL_BOTTOM-9*(rows+1);
    }

    private static int councilContentBottom(int statusRows) {
        return statusRows==0 ? COUNCIL_BOTTOM-3 : councilStatusTop(statusRows)-6;
    }

    private static String compactKey(Component component) {
        return de.quest.client.ui.QuestGuidance.key(component).replaceFirst("^screen[.]village-quest[.]compacts[.]", "");
    }

    private boolean hasCouncilOptions(BuildingPayloads.CompactSection section) {
        return data.compact().buttons().stream().anyMatch(option -> option.section()==section);
    }

    private void openCouncilOptions(BuildingPayloads.CompactSection section) {
        councilOptions=section;
        compactScroll=0;
        compactFocus=-1;
    }

    private int councilSection(GuiGraphics g,int l,int y,String heading,int accent) {
        g.fill(l+36,y+2,l+371,y+3,accent);
        line(g,heading,l+40,y+7,325,INK);
        return y+21;
    }

    private int councilLine(GuiGraphics g,int l,int y,Component entry,String icon,int mx,int my,int accent) {
        var lines=wrapCompact(entry.getString(),306,.77f);
        int height=Math.max(21,lines.size()*9+8);
        g.fill(l+40,y,l+41,y+height,accent);
        de.quest.client.ui.NpcDialogTheme.icon(g,icon,l+44,y+3,14);
        if (entry.getStyle().getHoverEvent() instanceof net.minecraft.network.chat.HoverEvent.ShowItem item) {
            var stack=item.item().create();
            g.renderFakeItem(stack,l+43,y+2);
            if (within(mx,my,l+43,y,326,height)) hints.setTooltipForNextFrame(font,getTooltipFromItem(minecraft,stack),mx,my);
        }
        compactLines(g,lines,l+64,y+4,INK,.77f);
        return y+height;
    }

    private int renderCouncilProjects(GuiGraphics g,int l,int t,int mx,int my,int y,int accent) {
        var buttons=data.compact().buttons();
        for (var entry : data.compact().lines()) {
            if (compactKey(entry).startsWith("project.guide_"))
                y = councilLine(g,l,y,entry,"info",mx,my,accent);
        }
        boolean offered=false;
        for (String kind:List.of("road","knowledge","supply","peace")) {
            var partners=java.util.stream.IntStream.range(0,buttons.size()).filter(i ->
                    compactKey(buttons.get(i).label()).equals("project.propose_"+kind)).boxed().toList();
            if (partners.isEmpty()) continue;
            offered=true;
            var reward=switch(kind) {
                case "road" -> de.quest.reward.StoryReward.CONCORD_WAYSTONE;
                case "knowledge" -> de.quest.reward.StoryReward.KINGDOM_CHRONICLE;
                case "supply" -> de.quest.reward.StoryReward.ROYAL_SUPPLY_CHEST;
                default -> de.quest.reward.StoryReward.PEACE_BANNER;
            };
            var description=wrapCompact(compactText("council_project."+kind+".detail"),318,.78f);
            int cardHeight=61+description.size()*9+partners.size()*22;
            KingdomUiAssets.card(g,l+35,y,339,cardHeight,false);
            g.fill(l+36,y+1,l+373,y+4,accent);
            line(g,compactText("council_project."+kind+".title"),l+45,y+10,308,INK);
            int row=compactLines(g,description,l+45,y+26,INK,.78f);
            var available=de.quest.reward.StoryRewardService.previewItems(reward);
            if (!available.isEmpty()) {
                var stack=available.getFirst();
                g.renderFakeItem(stack,l+45,row+2);
                line(g,stack.getHoverName().getString(),l+64,row+6,293,INK);
                if (within(mx,my,l+45,row,316,20)) hints.setTooltipForNextFrame(font,getTooltipFromItem(minecraft,stack),mx,my);
            }
            if (available.isEmpty()) line(g,reward.label().getString(),l+45,row+6,308,INK);
            row+=24;
            for (int partner:partners) {
                renderCompactOption(g,l,t,mx,my,partner,45,row-t-24,319);
                row+=22;
            }
            y+=cardHeight+6;
        }
        if (!offered) {
            for (var line:data.compact().lines()) {
                String key=compactKey(line);
                if (key.startsWith("project.") && !key.startsWith("project.agenda") && !key.startsWith("project.guide_")
                        || de.quest.client.ui.QuestGuidance.key(line).equals("quest.village-quest.reward.preview_item"))
                    y=councilLine(g,l,y,line,"active",mx,my,accent);
            }
        }
        return renderCouncilOptions(g,l,t,mx,my,y,BuildingPayloads.CompactSection.PROJECT);
    }

    private int renderCouncilOptions(GuiGraphics g,int l,int t,int mx,int my,int y,BuildingPayloads.CompactSection section) {
        var buttons=data.compact().buttons();
        for (int i=0;i<buttons.size();i++) {
            var button=buttons.get(i);
            if (button.section()!=section || compactKey(button.label()).startsWith("project.propose_")) continue;
            renderCompactOption(g,l,t,mx,my,i,39,y-t-24,332);
            y+=23;
        }
        return y;
    }

    private void renderCompactOption(GuiGraphics g, int l, int t, int mx, int my, int index, int x, int y, int width) {
        var option = data.compact().buttons().get(index);
        if (option.emblem() > 0) return;
        String caption = option.emblem() == 0 ? compactText("prepare") : option.label().getString();
        String fitted = VillageUiTheme.ellipsize(font, caption, width - 18);
        int left = l + x, top = t + y + 24;
        boolean hover = within(mx, my, left, top, width, 18);
        boolean enabled = compactPending == null;
        VillageUiTheme.drawButton(g, font, left, top, width, 18, fitted, enabled, hover, false);
        if (hover) hints.setTooltipForNextFrame(font, Component.literal(caption), mx, my);
        controls.add(new Control(left, top, width, enabled, () -> {
            if (option.name()) editCompactName(index);
            else compactAction(option.token(), "");
        }));
        if (enabled && (index==guidedCompactAction() || option.guided())) highlightLastControl(g);
    }

    private int guidedCompactAction() {
        String pinned=de.quest.client.config.QuestTrackerFocus.current().quest();
        if (!data.manageable() || !(pinned.isEmpty() || pinned.equals("story:kingdom:crowns_and_compacts"))
                || data.compact().crowned()) return -1;
        var options=data.compact().buttons();
        for (String action : List.of("found","call_coronation","prepare","sign","npc_sign","invite")) {
            int index=-1;
            for (int i=0;i<options.size();i++) {
                var row=options.get(i);
                boolean matches=action.equals("prepare")
                        ? row.emblem()==0 && data.compact().draftName().isBlank()
                        : de.quest.client.ui.QuestGuidance.key(row.label()).equals("screen.village-quest.compacts."+action);
                if (!matches) continue;
                if (index>=0) return -1; // Several legitimate partners or charters remain neutral.
                index=i;
            }
            if (index>=0) return index;
        }
        return -1;
    }

    private void editCompactName(int index) {
        var option = data.compact().buttons().get(index);
        compactNameEmblem = option.emblem() == 0 ? Math.max(0, data.compact().draftEmblem()) : option.emblem();
        var selected = emblemOption(compactNameEmblem);
        compactNameToken = compactNameEmblem >= 0 && selected != null ? selected.token() : option.token();
        compactFeedback = Component.empty();
        name(BuildingPayloads.Kind.COMPACT_ACTION);
        nameField.setValue(option.emblem() == 0 ? data.compact().draftName() : "");
        positionNameField();
    }

    private BuildingPayloads.CompactButton emblemOption(int emblem) {
        return data.compact().buttons().stream().filter(choice -> choice.emblem() == emblem).findFirst().orElse(null);
    }

    private boolean charterEditor() {
        return naming == BuildingPayloads.Kind.COMPACT_ACTION && compactNameEmblem >= 0;
    }

    private void positionNameField() {
        if (nameField == null) return;
        int left = (width-W)/2+16;
        int top = (height-H)/2+10;
        nameField.setX(left + (charterEditor() ? 44 : 80));
        nameField.setY(top + (charterEditor() ? 235 : 159));
        nameField.setWidth(charterEditor() ? 326 : 256);
        nameField.setSuggestion(charterEditor() && nameField.getValue().isEmpty() ? compactText("name_placeholder") : null);
    }

    private void renderCharter(GuiGraphics g, int l, int t, int mx, int my) {
        subpage(g,l,t,compactText("prepare"),KingdomUiAssets.DetailIcon.THRONE,62,256);
        button(g,l,t,376,10,24,text("close"),(compactPending==null || compactTimedOut),false,mx,my,this::onClose);
        line(g,compactText("emblem_pick"),l+42,t+76,330,INK);
        renderEmblemChoices(g,l,t,mx,my);
        positionNameField();
        String value = nameField.getValue();
        boolean valid = de.quest.kingdom.LivingKingdomsState.validName(value);
        boolean invalid = !value.isEmpty() && !valid;
        boolean canSubmit = compactPending==null && valid && data.manageable() && emblemOption(compactNameEmblem)!=null;
        nameField.setEditable(compactPending==null);
        line(g,compactText("name"),l+42,t+213,330,INK);
        g.fill(l+41,t+230,l+374,t+253,0xFFAE8D5D);
        g.fill(l+42,t+231,l+373,t+252,0xFFF2DFB9);
        String status = compactPending!=null && !compactTimedOut ? compactText("sending")
                : !compactFeedback.getString().isEmpty() ? compactFeedback.getString()
                : text(invalid ? "name_invalid" : "name_help");
        VillageUiTheme.drawWrappedScaled(g,font,status,l+42,t+259,330,
                invalid || compactPending==null && !compactFeedback.getString().isEmpty() && compactFailed ? 0xFF9A3D32 : INK,.76f,3);
        button(g,l,t,42,270,158,text("save"),canSubmit,false,mx,my,this::saveName);
        if (canSubmit && guidedCompactAction()>=0) highlightLastControl(g);
        button(g,l,t,214,270,158,text("cancel"),(compactPending==null || compactTimedOut),false,mx,my,this::onClose);
    }

    private void renderEmblemChoices(GuiGraphics g, int l, int t, int mx, int my) {
        var emblems = de.quest.kingdom.CrownCompacts.Emblem.values();
        for (int emblem = 0; emblem < emblems.length; emblem++) {
            var option = emblemOption(emblem);
            int x = l + 42 + (emblem % 3) * 112;
            int y = t + 93 + (emblem / 3) * 56;
            boolean selected = emblem == compactNameEmblem;
            boolean enabled = option!=null && compactPending==null;
            boolean hover = within(mx,my,x,y,106,51);
            g.fill(x,y,x+106,y+51,selected ? 0xFF315D50 : 0xFF9C7D53);
            g.fill(x+2,y+2,x+104,y+49,selected ? 0xFFC9DFBA : hover && enabled ? 0xFFF5E3BA : 0xFFE7D1A8);
            var banner = de.quest.kingdom.CrownCompactsRewards.previewBanner(
                    minecraft.level==null ? null : minecraft.level.registryAccess(), emblems[emblem]);
            var pose = g.pose();
            pose.pushMatrix();
            try {
                pose.translate(x+5,y+5).scale(1.7f);
                g.renderFakeItem(banner,0,0);
            } finally { pose.popMatrix(); }
            String label = option == null ? "" : option.label().getString();
            VillageUiTheme.drawWrappedScaled(g,font,label,x+34,y+8,68,INK,.77f,2);
            if (selected) line(g,compactText("emblem_selected"),x+9,y+37,91,0xFF264739);
            if (hover && option!=null) hints.setTooltipForNextFrame(font,option.label(),mx,my);
            int design = emblem;
            controls.add(new Control(x,y,106,enabled,() -> {
                compactNameEmblem = design;
                compactNameToken = option.token();
            },51));
        }
    }

    private void drawCompactFocus(GuiGraphics g) {
        if (compactFocus < 0 || compactFocus >= controls.size()) return;
        var control = controls.get(compactFocus);
        if (!control.enabled()) return;
        int x = control.x() - 1, y = control.y() - 1;
        int right = control.x() + control.width() + 1, bottom = control.y() + control.height() + 1;
        int ink = 0xFF315D50;
        g.fill(x, y, right, y + 1, ink);
        g.fill(x, bottom - 1, right, bottom, ink);
        g.fill(x, y, x + 1, bottom, ink);
        g.fill(right - 1, y, right, bottom, ink);
    }

    private void renderCompactFooter(GuiGraphics g, int l, int t, int mx, int my, int pages, boolean showContacts) {
        if (showContacts && data.compact().contactPages() > 1) {
            int contact = data.compact().contactPage();
            int contactPages = data.compact().contactPages();
            button(g, l, t, 35, 237, 34, "<", contact > 0, false, mx, my, () -> compactContactPage(contact - 1));
            button(g, l, t, 345, 237, 34, ">", contact + 1 < contactPages, false, mx, my, () -> compactContactPage(contact + 1));
            line(g, compactText("contacts_page", contact + 1, contactPages), l + 86, t + 266, 245, INK);
        }
        if (pages > 1) {
            button(g, l, t, 35, 257, 34, "<", compactPage > 0, false, mx, my, () -> compactPage--);
            button(g, l, t, 345, 257, 34, ">", compactPage + 1 < pages, false, mx, my, () -> compactPage++);
            line(g, compactText("page", compactPage + 1, pages), l + 86, t + 286, 245, INK);
        }
        drawCompactStatus(g,l,t,mx,my,compactStatusText(),compactPending==null && compactFailed);
    }

    private String compactStatusText() {
        return compactPending!=null && !compactTimedOut ? compactText("sending") : compactFeedback.getString();
    }

    private void drawCompactStatus(GuiGraphics g,int l,int t,int mx,int my,String status,boolean error) {
        drawCompactStatus(g,l,t+295,mx,my,status,error,37,4);
    }

    private void drawCompactStatus(GuiGraphics g,int l,int top,int mx,int my,String status,boolean error,int height,int rows) {
        if (!status.isBlank()) {
            KingdomUiAssets.card(g,l+26,top,363,height,false);
            compactStatus.draw(g,font,status,l+35,top+5,344,rows,.78f,error ? 0xFF9A3D32 : INK);
            if (within(mx,my,l+35,top+2,344,height-4))
                hints.setTooltipForNextFrame(font,Component.literal(status),mx,my);
        }
    }

    private void compactAction(UUID token, String name) {
        if (closed || compactPending!=null) return;
        if (token==null || !ClientPlayNetworking.canSend(BuildingPayloads.CompactAction.ID)) {
            compactFailed = true;
            compactFeedback = Component.translatable("screen.village-quest.compacts.action_changed");
            return;
        }
        compactPending = new UUID(session().getMostSignificantBits(), COMPACT_REQUESTS.incrementAndGet());
        compactPendingTicks = 0;
        compactTimedOut = false;
        compactFeedback = Component.empty();
        UiTestTour.send(new BuildingPayloads.CompactAction(session(), compactPending, token, name));
    }

    public void compactResult(BuildingPayloads.CompactResult result) {
        if (!result.request().equals(compactPending)) return;
        compactPending = null;
        compactFailed = !result.success();
        compactTimedOut = false;
        compactFeedback = result.detail().getString().isBlank() ? Component.translatable(result.feedback()) : result.detail();
        if (naming == BuildingPayloads.Kind.COMPACT_ACTION) {
            if (result.success()) cancelName();
            else if (charterEditor()) {
                var current = emblemOption(compactNameEmblem);
                compactNameToken = current == null ? null : current.token();
            }
        }
    }

    private void compactContactPage(int page) {
        if (!closed && compactPending==null && ClientPlayNetworking.canSend(BuildingPayloads.Action.ID)) {
            UiTestTour.send(new BuildingPayloads.Action(session(), data.revision(), BuildingPayloads.Kind.COMPACT_CONTACT_PAGE,
                    data.selectedVillage(), "", page));
        }
    }
    private static String compactText(String key, Object... args) {
        return Component.translatable("screen.village-quest.compacts." + key, args).getString();
    }
    private void requirement(GuiGraphics g,int l,int t,int y,KingdomUiAssets.DetailIcon icon,String label,String count,boolean passed) {
        if(icon==KingdomUiAssets.DetailIcon.JOB) g.renderItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COMPOSTER),l+214,t+y+24-2);
        else KingdomUiAssets.detailIcon(g,icon,l+214,t+y+24-2,16);
        line(g,label,l+235,t+y+24+2,72,INK); line(g,count,l+311,t+y+24+2,34,passed?0xFF306C42:0xFF9A3D32);
        g.fill(l+348,t+y+24,l+391,t+y+24+13,!data.foundingObserved()?0xFFE2CFAB:passed?0xFFC0D99F:0xFFF2BEAA);
        VillageUiTheme.drawStringScaled(g,font,text(!data.foundingObserved()?"require_checking":passed?"require_ok":"require_missing"),l+352,t+y+24+4,!data.foundingObserved()?MUTED:passed?0xFF285B31:0xFF943E30,.65f);
    }
    private static KingdomUiAssets.DetailIcon checkIcon(BuildingScanner.Check check) {
        return switch(check) {
            case ENTRY -> KingdomUiAssets.DetailIcon.LANTERN; case LIGHT -> KingdomUiAssets.DetailIcon.TORCH;
            case ROOF -> KingdomUiAssets.DetailIcon.ROOF; case TABLE -> KingdomUiAssets.DetailIcon.TABLE;
            case SEATS -> KingdomUiAssets.DetailIcon.CHAIR; case BOOKS -> KingdomUiAssets.DetailIcon.BOOK;
            case BED -> KingdomUiAssets.DetailIcon.BED; default -> KingdomUiAssets.DetailIcon.JOB;
        };
    }
    private static void drawCheckIcon(GuiGraphics g,BuildingScanner.Check check,int x,int y) {
        var item=switch(check) {
            case ENTRY -> net.minecraft.world.item.Items.OAK_DOOR;
            case BARRELS -> net.minecraft.world.item.Items.BARREL;
            case KITCHEN -> net.minecraft.world.item.Items.SMOKER;
            case CONTAINERS -> net.minecraft.world.item.Items.CHEST;
            case COUNTER -> net.minecraft.world.item.Items.OAK_SLAB;
            case WORKSTATION -> net.minecraft.world.item.Items.CRAFTING_TABLE;
            case HANDOVER -> net.minecraft.world.item.Items.HOPPER;
            default -> null;
        };
        if(item==null) KingdomUiAssets.detailIcon(g,checkIcon(check),x,y,14);
        else g.renderItem(new net.minecraft.world.item.ItemStack(item),x,y);
    }
    private void renderCheckHelp(GuiGraphics g,int l,int t,int mx,int my) {
        if(checkHelp>=data.rows().size()) { checkHelp=-1; return; }
        var row=data.rows().get(checkHelp); String key=row.check().name().toLowerCase(Locale.ROOT);
        controls.clear(); hints.clear(); JournalV3Visuals.insetBoard(g,l-16,t-10,W,H); KingdomUiAssets.managementHeader(g,font,text("check."+key),checkIcon(data.rows().get(checkHelp).check()),l-16,t-10,W);
        KingdomUiAssets.card(g,l+26,t+94,363,190,false);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,() -> checkHelp=-1);
        drawCheckIcon(g,row.check(),l+35,t+109);
        line(g,text("check_count",row.found(),row.required(),Math.max(0,row.required()-row.found())),l+62,t+114,315,INK);
        line(g,text(row.passed()?"require_ok":"require_missing"),l+62,t+128,315,row.passed()?0xFF306C42:0xFF9A3D32);
        VillageUiTheme.drawWrappedScaled(g,font,checkHint(data.role(),row.check()),l+35,t+141,340,INK,.8f,6);
        String positions=row.targets().isEmpty()?text("check_no_targets"):text("check_targets",String.join(" · ",row.targets().stream().limit(4).map(BuildingScreen::coordinates).toList()));
        VillageUiTheme.drawWrappedScaled(g,font,positions,l+35,t+205,340,MUTED,.75f,4);
        button(g,l,t,35,232,340,text("mark"),!row.targets().isEmpty(),false,mx,my,() -> mark(checkHelp));
        button(g,l,t,35,273,120,text("back"),true,false,mx,my,() -> checkHelp=-1);
    }
    private void openNetworkMap() { UiTestTour.command("vq routes"); }
    private void renderVillageChoices(GuiGraphics g,int l,int t,int mx,int my) {
        controls.clear(); hints.clear(); JournalV3Visuals.insetBoard(g,l-16,t-10,W,H); KingdomUiAssets.managementHeader(g,font,text("village"),KingdomUiAssets.DetailIcon.FOUNDING,l-16,t-10,W);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,() -> villageEditing=false);
        KingdomUiAssets.card(g,l+30,t+89,355,157,false);
        if(data.villages().isEmpty()) VillageUiTheme.drawWrappedScaled(g,font,text("village_none"),l+44,t+107,325,INK,.8f,4);
        for(int n=0;n<4;n++) {
            int i=page*4+n; if(i>=data.villages().size()) break; var choice=data.villages().get(i);
            button(g,l,t,44,79+n*31,327,choice.name(),true,data.selectedVillage().equals(choice.id()),mx,my,
                    () -> {action(BuildingPayloads.Kind.SELECT,choice.id(),"");villageEditing=false;});
        }
        button(g,l,t,30,239,28,"<",page>0,false,mx,my,() -> page--);
        line(g,(page+1)+" / "+Math.max(1,(data.villages().size()+3)/4),l+82,t+268,80,MUTED);
        button(g,l,t,180,239,28,">",(page+1)*4<data.villages().size(),false,mx,my,() -> page++);
    }
    private static final int RELATION_CONTACTS = 4;
    private static final int RELATION_DETAIL_LINES = 14;
    private void renderRelations(GuiGraphics g,int l,int t,int mx,int my) {
        controls.clear(); subpage(g,l,t,text("relations"),KingdomUiAssets.DetailIcon.BOOK);
        var diplomacy=data.diplomacy(); var partners=diplomacy.partners();
        button(g,l,t,30,44,160,text("network_map"),true,false,mx,my,this::openNetworkMap);
        button(g,l,t,200,44,69,text("relations_net"),true,!relationList,mx,my,() -> relationList=false);
        button(g,l,t,275,44,69,text("relations_list"),true,relationList,mx,my,() -> relationList=true);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,() -> relationEditing=false);
        if(partners.isEmpty()) {
            KingdomUiAssets.card(g,l+26,t+96,363,190,false);
            KingdomUiAssets.section(g,font,text("relations_empty"),l+38,t+109,339,false);
            VillageUiTheme.drawWrappedScaled(g,font,text("diplomacy_none"),l+42,t+136,330,MUTED,.8f,5);
            return;
        }
        KingdomUiAssets.card(g,l+26,t+96,181,190,false);
        KingdomUiAssets.card(g,l+218,t+96,171,190,false);
        partnerIndex=Math.min(partnerIndex,partners.size()-1); var partner=partners.get(partnerIndex);
        int group=partnerIndex/RELATION_CONTACTS,groups=(partners.size()+RELATION_CONTACTS-1)/RELATION_CONTACTS;
        int first=group*RELATION_CONTACTS,count=Math.min(RELATION_CONTACTS,partners.size()-first);
        button(g,l,t,30,76,24,"<",group>0 || diplomacy.page()>0,false,mx,my,() -> relationPage(-1));
        line(g,text("relations_page_compact",first+1,first+count),l+60,t+106,111,MUTED);
        button(g,l,t,179,76,24,">",group+1<groups || diplomacy.page()+1<diplomacy.pages(),false,mx,my,() -> relationPage(1));
        if(relationList) {
            for(int i=0;i<count;i++) {
                int index=first+i; var row=partners.get(index); int x=l+30,y=t+126+i*39;
                boolean selected=!relationHome && partnerIndex==index;
                KingdomUiAssets.card(g,x,y,173,36,selected);
                KingdomUiAssets.detailIcon(g,KingdomUiAssets.DetailIcon.FOUNDING,x+4,y+8,18);
                if(selected) g.fill(x+1,y+1,x+3,y+35,0xFFE2B04D);
                VillageUiTheme.drawWrappedScaled(g,font,row.name(),x+26,y+3,143,INK,.72f,3);
                VillageUiTheme.drawStringScaled(g,font,text("relation_state."+row.relation().state()),x+26,y+28,MUTED,.55f);
                controls.add(new Control(x,y,173,true,() -> selectRelation(index),36));
                if(within(mx,my,x,y,173,36)) hints.setTooltipForNextFrame(font,List.of(
                        Component.literal(row.name()),Component.literal(text("relation_state."+row.relation().state()))),mx,my);
            }
        } else {
            // A tree keeps every village label readable and gives each agreement its own stroke.
            KingdomUiAssets.card(g,l+43,t+126,160,22,relationHome);
            VillageUiTheme.drawWrappedScaled(g,font,data.name(),l+48,t+129,150,INK,.7f,2);
            controls.add(new Control(l+43,t+126,160,true,() -> {relationHome=true;relationDetailPage=0;},22));
            if(within(mx,my,l+43,t+126,160,22)) hints.setTooltipForNextFrame(font,Component.literal(data.name()),mx,my);
            for(int i=0;i<count;i++) {
                int index=first+i; var row=partners.get(index); int y=t+155+i*30;
                for(int type=0;type<3;type++) if(row.deals().get(type).status()==2) {
                    int color=type==2?0xFF677DAC:type==1?0xFF8E743D:0xFF3E795A;
                    relationLine(g,l+34+type*2,t+137,l+34+type*2,y+14,color);
                    relationLine(g,l+34+type*2,y+14,l+44,y+14,color);
                }
                if(row.deals().stream().noneMatch(d -> d.status()==2)) {
                    int color=row.relation().state().equals("strained")?0xFFAB4D40:0xFFB3A58C;
                    relationLine(g,l+34,t+137,l+34,y+14,color);relationLine(g,l+34,y+14,l+44,y+14,color);
                }
                KingdomUiAssets.card(g,l+43,y,160,28,!relationHome&&partnerIndex==index);
                VillageUiTheme.drawWrappedScaled(g,font,row.name(),l+48,y+3,150,INK,.7f,3);
                controls.add(new Control(l+43,y,160,true,() -> selectRelation(index),28));
                if(within(mx,my,l+32,y,171,28)) hints.setTooltipForNextFrame(font,List.of(
                        Component.literal(row.name()),Component.literal(text("relations_legend"))),mx,my);
            }
        }
        String title=relationHome?data.name():partner.name();
        VillageUiTheme.drawWrappedScaled(g,font,title,l+224,t+102,160,INK,.75f,3);
        g.fill(l+224,t+129,l+383,t+130,0xFFBC9454);
        if(within(mx,my,l+220,t+100,167,30)) hints.setTooltipForNextFrame(font,Component.literal(title),mx,my);
        if(relationHome || relationDetails) {
            String detail=relationHome?text("relations_scope"):relationDescription(partner);
            var detailLines=relationLines(font,detail);
            int detailPages=Math.max(1,(detailLines.size()+RELATION_DETAIL_LINES-1)/RELATION_DETAIL_LINES);
            relationDetailPage=Math.max(0,Math.min(relationDetailPage,detailPages-1));
            for(int i=0;i<RELATION_DETAIL_LINES && relationDetailPage*RELATION_DETAIL_LINES+i<detailLines.size();i++)
                VillageUiTheme.drawStringScaled(g,font,detailLines.get(relationDetailPage*RELATION_DETAIL_LINES+i),l+224,t+136+i*8,INK,.72f);
            button(g,l,t,224,237,24,"<",relationDetailPage>0,false,mx,my,() -> relationDetailPage--);
            button(g,l,t,361,237,24,">",relationDetailPage+1<detailPages,false,mx,my,() -> relationDetailPage++);
        } else {
            line(g,text("relation_state."+partner.relation().state()),l+224,t+136,160,INK);
            var icons=new KingdomUiAssets.DetailIcon[]{KingdomUiAssets.DetailIcon.STALL_GREEN,KingdomUiAssets.DetailIcon.JOB,KingdomUiAssets.DetailIcon.ADULT};
            for(int i=0;i<3;i++) {
                var agreement=partner.deals().get(i);
                KingdomUiAssets.metric(g,font,icons[i],text("diplomacy_type."+i),agreementSummary(agreement),l+224,t+151+i*28,160,26,agreement.status()==2);
                if(within(mx,my,l+224,t+151+i*28,160,26)) hints.setTooltipForNextFrame(font,List.of(
                        Component.literal(text("diplomacy_type."+i)),Component.literal(agreementStatus(agreement))),mx,my);
            }
            String route=partner.connection().equals("none")?text("diplomacy_route_none"):
                    Component.translatable("screen.village-quest.trade_route.availability."+partner.connection()).getString();
            VillageUiTheme.drawWrappedScaled(g,font,route,l+224,t+238,160,MUTED,.7f,2);
            if(within(mx,my,l+224,t+236,160,20)) hints.setTooltipForNextFrame(font,Component.literal(route),mx,my);
        }
        button(g,l,t,254,237,100,text(relationDetails?"relations_summary":"relations_details"),!relationHome,false,mx,my,() -> {relationDetails=!relationDetails;relationDetailPage=0;});
        button(g,l,t,30,267,173,text("relations_scope_short"),true,relationHome,mx,my,() -> {relationHome=true;relationDetailPage=0;});
        button(g,l,t,224,267,161,text("diplomacy"),!relationHome,false,mx,my,() -> {
            relationEditing=false; projectEditing=false; enterDiplomacy(DiplomacyParent.RELATIONS);
        });
    }
    static List<String> relationLines(net.minecraft.client.gui.Font font,String detail) {
        var result=new ArrayList<String>();
        for(String paragraph:detail.split("\n")) result.addAll(VillageUiTheme.wrapScaledLines(font,paragraph,160,.72f));
        return List.copyOf(result);
    }
    private static String agreementStatus(BuildingPayloads.Deal deal) {
        return text("diplomacy_status."+(deal.status()==0?(deal.incoming()?"incoming":"outgoing"):Integer.toString(deal.status())));
    }
    private static String agreementSummary(BuildingPayloads.Deal deal) {
        return text("relation_agreement."+(deal.status()==0?(deal.incoming()?"incoming":"outgoing"):Integer.toString(deal.status())));
    }
    private void selectRelation(int index) { partnerIndex=index; relationHome=false; relationDetailPage=0; relationDetails=false; }
    @Override public boolean keyPressed(KeyEvent key) {
        if (key.key()==InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if(crisisEditing && crisisInstructions.key(key)) return true;
        if(!crisisEditing && diplomacyEditing && diplomacyInstructions.key(key)) return true;
        if(naming!=null) {
            if(key.key()==InputConstants.KEY_RETURN || key.key()==InputConstants.KEY_NUMPADENTER) { saveName(); return true; }
        }
        if (compactEditing && naming == null) {
            int move=switch (key.key()) {
                case InputConstants.KEY_UP -> -18;
                case InputConstants.KEY_DOWN -> 18;
                case InputConstants.KEY_PAGEUP -> -130;
                case InputConstants.KEY_PAGEDOWN -> 130;
                default -> 0;
            };
            if (move!=0 && compactScrollLimit>0) {
                compactScroll=Math.clamp(compactScroll+move,0,compactScrollLimit);
                compactFocus=-1;
                return true;
            }
            if (key.key() == InputConstants.KEY_TAB && !controls.isEmpty()) {
                int step = key.hasShiftDown() ? -1 : 1;
                if (compactFocus < 0 && step < 0) compactFocus = 0;
                for (int i = 0; i < controls.size(); i++) {
                    compactFocus = Math.floorMod(compactFocus + step, controls.size());
                    if (controls.get(compactFocus).enabled()) break;
                }
                return true;
            }
            if ((key.key() == InputConstants.KEY_RETURN || key.key() == InputConstants.KEY_NUMPADENTER)
                    && compactFocus >= 0 && compactFocus < controls.size()) {
                var control = controls.get(compactFocus);
                if (control.enabled()) control.action().run();
                return true;
            }
        }
        if(marketPage==MarketPage.TRAVEL) {
            if(key.key()==InputConstants.KEY_LEFT || key.key()==InputConstants.KEY_RIGHT) {
                int size=data.marketLayout().travel().size(); if(size>0) travelIndex=Math.floorMod(travelIndex+(key.key()==InputConstants.KEY_LEFT?-1:1),size);
                travelDetailPage=0;
                return true;
            }
            if(key.key()==InputConstants.KEY_PAGEUP || key.key()==InputConstants.KEY_PAGEDOWN) {
                travelDetailPage=Math.max(0,travelDetailPage+(key.key()==InputConstants.KEY_PAGEUP?-1:1)); return true;
            }
        }
        if(relationEditing) {
            switch(key.key()) {
                case InputConstants.KEY_TAB -> { relationList=!relationList; return true; }
                case InputConstants.KEY_UP,InputConstants.KEY_DOWN -> {
                    int direction=key.key()==InputConstants.KEY_UP?-1:1;
                    if(!data.diplomacy().partners().isEmpty()) selectRelation(Math.floorMod(partnerIndex+direction,data.diplomacy().partners().size()));
                    return true;
                }
                case InputConstants.KEY_PAGEUP,InputConstants.KEY_PAGEDOWN -> {
                    int direction=key.key()==InputConstants.KEY_PAGEUP?-1:1;
                    if(direction<0 && (partnerIndex/RELATION_CONTACTS>0 || data.diplomacy().page()>0)
                            || direction>0 && ((partnerIndex/RELATION_CONTACTS+1)*RELATION_CONTACTS<data.diplomacy().partners().size() || data.diplomacy().page()+1<data.diplomacy().pages())) relationPage(direction);
                    return true;
                }
                case InputConstants.KEY_LEFT,InputConstants.KEY_RIGHT -> { relationDetailPage=Math.max(0,relationDetailPage+(key.key()==InputConstants.KEY_LEFT?-1:1)); return true; }
                case InputConstants.KEY_RETURN -> { if(!relationHome && !data.diplomacy().partners().isEmpty()) {relationEditing=false;projectEditing=false;enterDiplomacy(DiplomacyParent.RELATIONS);} return true; }
                default -> { }
            }
        }
        return super.keyPressed(key);
    }
    private String relationDescription(BuildingPayloads.Partner partner) {
        var relation=partner.relation();
        var parts=new ArrayList<String>();
        parts.add(text("relation_state."+relation.state())); parts.add(text("relation_trend."+relation.trend()));
        for(var cause:relation.causes()) parts.add(text("relation_cause."+cause,relation.repairVillage()));
        parts.add(text("relation_repair."+relation.repair(),relation.repairVillage(),relation.need().equals("none")?"":
                Component.translatable("text.village-quest.village_network.need."+relation.need())));
        return String.join("\n",parts);
    }
    private void relationPage(int direction) {
        int group=partnerIndex/RELATION_CONTACTS+direction,groups=(data.diplomacy().partners().size()+RELATION_CONTACTS-1)/RELATION_CONTACTS;
        relationHome=false; relationDetailPage=0;
        if(group>=0 && group<groups) partnerIndex=group*RELATION_CONTACTS;
        else diplomacyPage(data.diplomacy().page()+direction);
    }
    private static void relationLine(GuiGraphics g,int x,int y,int targetX,int targetY,int color) {
        int steps=Math.max(Math.abs(targetX-x),Math.abs(targetY-y));
        for(int i=0;i<=steps;i++) { int px=x+(targetX-x)*i/Math.max(1,steps),py=y+(targetY-y)*i/Math.max(1,steps); g.fill(px,py,px+1,py+1,color); }
    }
    private static KingdomUiAssets.DetailIcon recognitionIcon(String key) {
        return switch(key) {
            case "council" -> KingdomUiAssets.DetailIcon.THRONE; case "inn" -> KingdomUiAssets.DetailIcon.LANTERN;
            case "market","two_stands","three_stands","four_stands","five_stands","active_visit" -> KingdomUiAssets.DetailIcon.STALL_GREEN;
            case "voices","meeting","aid" -> KingdomUiAssets.DetailIcon.ADULT;
            case "trade","route_agreement","two_pairs" -> KingdomUiAssets.DetailIcon.FOUNDING;
            default -> KingdomUiAssets.DetailIcon.JOB;
        };
    }
    private void renderProjects(GuiGraphics g,int l,int t,int mx,int my) {
        controls.clear(); subpage(g,l,t,text("projects"),KingdomUiAssets.DetailIcon.FOUNDING);
        var project=data.recognition();
        button(g,l,t,263,44,90,text("diplomacy"),data.manageable(),false,mx,my,() -> { projectEditing=false; enterDiplomacy(DiplomacyParent.PROJECTS); });
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,this::onClose);
        KingdomUiAssets.section(g,font,text("recognition_status",project.level(),5,text("recognition_level."+project.level())),l+30,t+94,355,project.level()>=5);
        if(project.level()>=5) { KingdomUiAssets.detailIcon(g,KingdomUiAssets.DetailIcon.THRONE,l+165,t+144,64);
            VillageUiTheme.drawWrappedScaled(g,font,text("recognition_complete"),l+40,t+224,330,INK,.8f,4); return; }
        line(g,text("project."+project.level()),l+30,t+119,355,INK);
        var requirements=de.quest.kingdom.KingdomRecognition.requirements(project.level()).stream().sorted().toList();
        int done=project.readOnly()?0:requirements.size()-project.missing().size();
        line(g,text("project_progress",done,requirements.size()),l+30,t+132,355,MUTED);
        for(int i=0;i<requirements.size();i++) {
            String key=requirements.get(i).name().toLowerCase(Locale.ROOT); boolean passed=!project.readOnly()&&!project.missing().contains(key);
            int x=l+30+(i%2)*181,y=t+148+(i/2)*33;
            KingdomUiAssets.metric(g,font,recognitionIcon(key),text("recognition_short."+key),text(project.readOnly()?"require_checking":passed?"require_ok":"require_missing"),x,y,174,29,passed);
            if(within(mx,my,x,y,174,29)) {
                if(key.equals("voices") && !project.readOnly()) {
                    var lines=new java.util.ArrayList<Component>();
                    lines.add(Component.literal(text(project.missingConversations().isEmpty()?"conversations_complete":"conversations_missing")));
                    for(var roleKey:project.missingConversations()) lines.add(Component.literal(text("conversation_role."+roleKey)));
                    hints.setTooltipForNextFrame(font,lines,mx,my);
                } else hints.setTooltipForNextFrame(font,Component.literal(text("recognition_need."+key)+(key.equals("worksite")?"\n"+text("worksite_check"):"")),mx,my);
            }
            if(key.equals("worksite")) controls.add(new Control(x,y,174,data.manageable()&&!project.readOnly(),() -> action(BuildingPayloads.Kind.WORKSITE_CHECK),29));
        }
        boolean ready=data.manageable() && !project.readOnly() && project.missing().isEmpty();
        button(g,l,t,30,267,355,text("recognition_confirm"),ready,false,mx,my,() -> {
            if(!closed && ClientPlayNetworking.canSend(BuildingPayloads.Action.ID)) UiTestTour.send(new BuildingPayloads.Action(
                    session(),data.revision(),BuildingPayloads.Kind.PROJECT,data.selectedVillage(),Long.toString(project.revision()),project.level()));
        });
    }
    private void renderDiplomacy(GuiGraphics g,int l,int t,int mx,int my) {
        controls.clear(); subpage(g,l,t,text("diplomacy"),KingdomUiAssets.DetailIcon.THRONE,95,223);
        var diplomacy=data.diplomacy(); var partners=diplomacy.partners();
        button(g,l,t,238,44,115,text("crisis_panel"),!diplomacy.crisis().phase().equals("none"),false,mx,my,() -> crisisEditing=true);
        if (mediationGuided()) highlightLastControl(g);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,this::onClose);
        if(partners.isEmpty()) { VillageUiTheme.drawWrappedScaled(g,font,text("diplomacy_none"),l+30,t+109,350,MUTED,.8f,5); return; }
        partnerIndex=Math.min(partnerIndex,partners.size()-1); var partner=partners.get(partnerIndex); var deal=partner.deals().get(dealType);
        button(g,l,t,30,50,28,"<",partnerIndex>0 || diplomacy.page()>0,false,mx,my,() -> {
            if(partnerIndex>0) partnerIndex--;else diplomacyPage(diplomacy.page()-1);
        });
        line(g,partner.name(),l+68,t+79,273,INK);
        if(within(mx,my,l+65,t+73,280,21)) hints.setTooltipForNextFrame(font,Component.literal(partner.name()+"\n"+text("diplomacy_page",diplomacy.page()+1,diplomacy.pages(),partnerIndex+1,partners.size())),mx,my);
        button(g,l,t,357,50,28,">",partnerIndex+1<partners.size() || diplomacy.page()+1<diplomacy.pages(),false,mx,my,() -> {
            if(partnerIndex+1<partners.size()) partnerIndex++;else diplomacyPage(diplomacy.page()+1);
        });
        var icons=new KingdomUiAssets.DetailIcon[]{KingdomUiAssets.DetailIcon.STALL_GREEN,KingdomUiAssets.DetailIcon.JOB,KingdomUiAssets.DetailIcon.ADULT};
        for(int i=0;i<3;i++) {
            int choice=i,x=l+30+i*120,y=t+102;
            KingdomUiAssets.metric(g,font,icons[i],text("diplomacy_type."+i),text("diplomacy_goal."+i),x,y,112,42,dealType==i);
            controls.add(new Control(x,y,112,true,() -> dealType=choice,42));
            if(within(mx,my,x,y,112,42)) hints.setTooltipForNextFrame(font,Component.literal(text("diplomacy_help."+i)),mx,my);
            button(g,l,t,30+i*120,126,112,text("diplomacy_terms."+i),true,dealTerms==i,mx,my,() -> dealTerms=choice);
        }
        String agreement=text("diplomacy_help."+dealType);
        String terms=text("diplomacy_terms_help."+dealTerms);
        String status=deal.status()==0?(deal.incoming()?"incoming":"outgoing"):Integer.toString(deal.status());
        var details=new ArrayList<String>(List.of(agreement,terms,text("diplomacy_status."+status)));
        if(deal.status()==0 && !deal.reaction().equals("none")) {
            String response=text("diplomacy_response."+deal.personality()+"."+deal.reaction(),text("diplomacy_terms."+deal.preferred()),
                    deal.need().equals("none")?"":Component.translatable("text.village-quest.village_network.need."+deal.need()));
            details.add(response);
        } else if(deal.status()>=0) details.add(text("diplomacy_current",text("diplomacy_terms."+deal.terms())));
        var route=partner.connection().equals("none")?text("diplomacy_route_none"):Component.translatable("screen.village-quest.trade_route.availability."+partner.connection()).getString();
        details.add(text("diplomacy_route",route));
        diplomacyInstructions.draw(g,font,String.join("\n\n",details),l+34,t+176,347,
                visibleInstructions(106),.8f,INK);
        boolean editable=data.manageable() && !diplomacy.readOnly();
        boolean meeting=dealType==2 && (deal.status()==1 || deal.status()==3 && diplomacy.crisis().kind().equals("loyalty") && diplomacy.crisis().phase().equals("reconciling"));
        if(meeting) {
            button(g,l,t,30,267,220,text(partner.meeting()?"diplomacy_meeting_confirm":"diplomacy_meeting_invite"),editable,false,mx,my,
                    () -> diplomacyAction(BuildingPayloads.Kind.DIPLOMACY_MEETING,partner,deal,partner.meeting()?1:0));
            if(partner.meeting()) button(g,l,t,257,267,128,text("diplomacy_meeting_cancel"),editable,false,mx,my,
                    () -> diplomacyAction(BuildingPayloads.Kind.DIPLOMACY_MEETING,partner,deal,2));
        } else {
            boolean outgoing=deal.status()==0 && !deal.incoming();
            boolean unchanged=outgoing && dealTerms==deal.terms();
            boolean retry=unchanged && deal.reaction().equals("unknown");
            boolean recover=offerPendingRevision>=0 && offerPendingTicks>=200;
            String offerLabel=recover?"diplomacy_offer_reopen":offerPendingRevision>=0?"diplomacy_offer_sending":retry?"diplomacy_offer_retry":unchanged?"diplomacy_offer_sent":
                    deal.incoming()?"diplomacy_counter":outgoing?"diplomacy_offer_change":"diplomacy_offer";
            button(g,l,t,30,267,170,text(offerLabel),recover || editable&&deal.status()<=0&&offerPendingRevision<0&&(!unchanged||retry),false,mx,my,
                    () -> { if(recover) {closeSession();super.onClose();}
                        else diplomacyAction(BuildingPayloads.Kind.DIPLOMACY_OFFER,partner,deal,dealType*3+dealTerms); });
            if(recover && within(mx,my,l+30,t+291,170,18)) hints.setTooltipForNextFrame(font,Component.literal(text("diplomacy_offer_reopen_hint")),mx,my);
            if(!recover && outgoing && within(mx,my,l+30,t+291,170,18)) hints.setTooltipForNextFrame(font,Component.literal(text("diplomacy_offer_next")),mx,my);
            button(g,l,t,215,267,170,text("diplomacy_accept"),editable&&deal.status()==0&&deal.incoming()
                    && (deal.reaction().equals("none") || deal.reaction().equals("ready")),false,mx,my,
                    () -> diplomacyAction(BuildingPayloads.Kind.DIPLOMACY_ACCEPT,partner,deal,dealType));
        }
    }
    private void diplomacyPage(int page) {
        partnerIndex=0;
        if(!closed && ClientPlayNetworking.canSend(BuildingPayloads.Action.ID)) UiTestTour.send(new BuildingPayloads.Action(
                session(),data.revision(),BuildingPayloads.Kind.DIPLOMACY_PAGE,data.selectedVillage(),"",page));
    }
    private void renderCrisis(GuiGraphics g,int l,int t,int mx,int my) {
        controls.clear(); subpage(g,l,t,text(data.diplomacy().crisis().kind().equals("loyalty")?"loyalty_panel":"crisis_panel"),
                KingdomUiAssets.DetailIcon.LANTERN,49,239);
        var crisis=data.diplomacy().crisis(); boolean loyalty=crisis.kind().equals("loyalty");
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,() -> crisisEditing=false);
        if(crisis.phase().equals("none")) return;
        line(g,text("crisis_pair",crisis.host(),crisis.other()),l+30,t+56,355,INK);
        KingdomUiAssets.section(g,font,text("crisis_phase."+crisis.phase()),l+30,t+72,355,false);
        var need=Component.translatable("text.village-quest.village_network.need."+crisis.need());
        line(g,text(crisis.competing()?"crisis_competing":"crisis_need",need),l+30,t+93,355,MUTED);
        if(crisis.phase().equals("open") || crisis.phase().equals("aid"))
            line(g,text("crisis_time",(crisis.remaining()+1199)/1200),l+30,t+106,355,MUTED);
        line(g,text("crisis_heard",(crisis.heard()&1)!=0?1:0,(crisis.heard()&2)!=0?1:0),l+30,t+119,355,MUTED);
        String instruction=text((loyalty?"loyalty":"crisis")+"_instruction."+crisis.phase(),crisis.host(),crisis.other(),need);
        instruction=instruction.replaceAll("(?<=[.!?]) +(?=\\p{Lu})","\n\n");
        if(crisis.phase().equals("reconciling")) instruction+="\n\n"+text(loyalty&&crisis.personality()==2?"loyalty_repair.2":"crisis_repair."+crisis.personality());
        instruction += "\n\n" + text("crisis_time.rules");
        crisisInstructions.draw(g,font,instruction,l+34,t+136,347,visibleInstructions(crisisTextHeight(crisis.phase())),.8f,INK);
        boolean editable=data.manageable() && !data.diplomacy().readOnly() && crisisPending<0;
        String confirmation=crisisPending>=0?text("crisis_sending"):data.feedback().isBlank()?""
                :Component.translatable(data.feedback()).getString();
        drawCompactStatus(g,l,t+293,mx,my,confirmation,
                data.feedback().equals(TEXT+"stale") || data.feedback().equals(TEXT+"denied"),23,2);
        if(crisis.phase().equals("open")) {
            int height = java.util.stream.IntStream.of(0,1,4)
                    .map(i->storyCardHeight(115,text("crisis_card."+i+".detail"),"")).max().orElse(84);
            int top=t+204, bottom=t+289;
            crisisCardsLimit=Math.max(0,height+2-(bottom-top));
            crisisCardsScroll=Math.clamp(crisisCardsScroll,0,crisisCardsLimit);
            int first=controls.size();
            int mouse=my>=top && my<bottom?my:-1;
            g.enableScissor(l+29,top,l+385,bottom);
            try {
                for(int i:new int[]{0,1,4}) {
                    int choice=i,slot=i==4?2:i;
                    storyCard(g,l+30+slot*119,top-crisisCardsScroll,113,height,mx,mouse,List.of("trade","locked","talk").get(slot),
                            text("crisis_card."+choice+".title"),text("crisis_card."+choice+".detail"),"",
                            text("crisis_card."+choice+".select"),editable&&(!loyalty||choice==4||crisis.heard()==3),
                            () -> crisisAction(crisis,choice));
                }
            } finally { g.disableScissor(); }
            controls.subList(first,controls.size()).removeIf(control->control.y()<top || control.y()+control.height()>bottom);
            VillageUiTheme.drawScrollBar(g,l+382,top,bottom-top,bottom-top,height+2,crisisCardsScroll,crisisCardsLimit);
        } else if(crisis.phase().equals("withdrawn") || crisis.phase().equals("ready")) {
            int choice=crisis.phase().equals("ready")?3:2;
            button(g,l,t,30,262,355,text("crisis_choice."+choice),editable&&(choice==3 || (crisis.heard()&2)!=0),false,
                    mx,my,() -> crisisAction(crisis,choice));
            if (mediationGuided()) highlightLastControl(g);
        }
    }
    private int visibleInstructions(int height) {
        return Math.max(1,height/Math.max(7,Math.round((font.lineHeight+2)*.8f)));
    }
    private static int crisisTextHeight(String phase) {
        return switch (phase) { case "open" -> 64; case "withdrawn","ready" -> 129; default -> 149; };
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        int l=(width-W)/2+16,t=(height-H)/2+10;
        if(marketPage==MarketPage.PLACES && placeScrollLimit>0 && vertical!=0 &&
                within(responsiveMouseX(x,W,H),responsiveMouseY(y,W,H),l+26,t+182,363,102)) {
            placeScroll=Math.clamp(placeScroll-(int)Math.signum(vertical),0,placeScrollLimit);
            return true;
        }
        if (compactEditing && naming==null) {
            int mx=responsiveMouseX(x,W,H), my=responsiveMouseY(y,W,H);
            int bottom = COMPACT_BOTTOM;
            if (data.compact().crowned() && !roadActive()) {
                int rows = councilStatusRows(compactStatusText());
                bottom = councilContentBottom(rows);
                int statusTop = councilStatusTop(rows);
                if (rows>0 && within(mx,my,l+26,t+statusTop,363,COUNCIL_BOTTOM-statusTop)
                        && compactStatus.scroll(vertical)) return true;
            } else if (within(mx,my,l+26,t+295,363,40) && compactStatus.scroll(vertical)) return true;
            if (within(mx,my,l+26,t+COMPACT_TOP,363,bottom-COMPACT_TOP)
                    && compactScrollLimit>0 && vertical!=0) {
                compactScroll=Math.clamp(compactScroll-(int)Math.signum(vertical)*18,0,compactScrollLimit);
                compactFocus=-1;
                return true;
            }
        }
        if (crisisEditing) {
            int mx=responsiveMouseX(x,W,H), my=responsiveMouseY(y,W,H);
            if (within(mx,my,l+26,t+295,363,40) && compactStatus.scroll(vertical)) return true;
            if (data.diplomacy().crisis().phase().equals("open")
                    && within(mx,my,l+26,t+204,363,86) && crisisCardsLimit>0 && vertical!=0) {
                crisisCardsScroll=Math.clamp(crisisCardsScroll-(int)Math.signum(vertical)*18,0,crisisCardsLimit);
                return true;
            }
        }
        if(crisisEditing && within(responsiveMouseX(x,W,H),responsiveMouseY(y,W,H),l+34,t+136,347,
                crisisTextHeight(data.diplomacy().crisis().phase()))
                && crisisInstructions.scroll(vertical)) return true;
        if(!crisisEditing && diplomacyEditing && within(responsiveMouseX(x,W,H),responsiveMouseY(y,W,H),l+30,t+176,355,106)
                && diplomacyInstructions.scroll(vertical)) return true;
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    private void crisisAction(BuildingPayloads.Crisis crisis,int choice) {
        if(!closed && crisisPending<0 && ClientPlayNetworking.canSend(BuildingPayloads.Action.ID)) {
            crisisPending=data.revision();
            crisisPendingTicks=0;
            UiTestTour.send(new BuildingPayloads.Action(session(),data.revision(),BuildingPayloads.Kind.CRISIS_CHOICE,
                    crisis.id(),Long.toString(crisis.revision()),choice));
        }
    }
    private void diplomacyAction(BuildingPayloads.Kind kind,BuildingPayloads.Partner partner,BuildingPayloads.Deal deal,int choice) {
        if(kind==BuildingPayloads.Kind.DIPLOMACY_OFFER && offerPendingRevision>=0) return;
        if(!closed && ClientPlayNetworking.canSend(BuildingPayloads.Action.ID)) {
            if(kind==BuildingPayloads.Kind.DIPLOMACY_OFFER) {
                offerPendingRevision=data.revision();offerPendingTicks=0;
                offerPendingPartner=partner.village();offerPendingType=choice/3;offerPendingDeal=deal;
            }
            UiTestTour.send(new BuildingPayloads.Action(session(),data.revision(),kind,partner.village(),Long.toString(deal.revision()),choice));
        }
    }
    private record MarketStand(BlockPos counter,List<Integer> choices) {}

    private List<MarketStand> marketStands() {
        var groups=new java.util.LinkedHashMap<BlockPos,List<Integer>>();
        var candidates=data.marketLayout().candidates();
        for(int i=0;i<candidates.size();i++) groups.computeIfAbsent(candidates.get(i).counter(),ignored -> new ArrayList<>()).add(i);
        for(var place:data.marketLayout().assigned()) groups.computeIfAbsent(place.counter(),ignored -> new ArrayList<>());
        return groups.entrySet().stream().map(entry -> new MarketStand(entry.getKey(),entry.getValue())).toList();
    }

    private boolean freeCandidate(BuildingPayloads.Stand candidate) {
        if(!candidate.usable()) return false;
        var blocks=List.of(candidate.position(),candidate.counter(),candidate.container());
        return data.marketLayout().assigned().stream().noneMatch(a -> a.slot()!=placeSlot &&
                (blocks.contains(a.position()) || blocks.contains(a.counter()) || blocks.contains(a.container())));
    }

    private void renderMarketPlaces(GuiGraphics g,int l,int t,int mx,int my) {
        controls.clear();
        hints.clear();
        JournalV3Visuals.insetBoard(g,l-16,t-10,W,H);
        KingdomUiAssets.managementHeader(g,font,text("places"),KingdomUiAssets.DetailIcon.STALL_GREEN,l-16,t-10,W);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,this::marketBack);
        var layout=data.marketLayout();
        var stands=marketStands();
        var assigned=layout.assigned().stream().filter(p -> p.slot()==placeSlot).findFirst();
        line(g,text("place_summary",stands.size(),layout.assigned().size(),layout.capacity()),l+26,t+67,363,INK);
        for(int i=0;i<5;i++) {
            int index=i,x=26+i*74;
            boolean selected=placeSlot==i;
            var occupant=layout.assigned().stream().filter(p -> p.slot()==index).findFirst();
            boolean blocked=occupant.isPresent() && !occupant.get().usable();
            String status=occupant.isEmpty()?"place_free":blocked?"place_blocked":"place_assigned";
            VillageUiTheme.drawButton(g,font,l+x,t+81,68,46,"",true,within(mx,my,l+x,t+81,68,46),selected);
            KingdomUiAssets.detailIcon(g,KingdomUiAssets.stall(i),l+x+23,t+84,22);
            line(g,text("place_slot",i+1),l+x+8,t+104,52,0xFFFFE9BE);
            g.fill(l+x+5,t+114,l+x+63,t+124,blocked?0xFFE0A17E:occupant.isPresent()?0xFF91BC6B:0xFFCBB995);
            VillageUiTheme.drawStringScaled(g,font,VillageUiTheme.ellipsize(font,text(status),82),l+x+8,t+116,INK,.65f);
            controls.add(new Control(l+x,t+81,68,true,() -> {placeSlot=index; placeDetails=null;},46));
        }
        KingdomUiAssets.card(g,l+26,t+132,363,27,assigned.isPresent());
        line(g,text("place_slot",placeSlot+1)+" · "+text(assigned.isEmpty()?"place_free":
                assigned.get().usable()?"place_assigned":"place_blocked"),l+34,t+141,175,INK);
        assigned.ifPresent(place -> {
            button(g,l,t,210,113,81,text("place_mark"),true,false,mx,my,() -> highlightPlace(place));
            button(g,l,t,298,113,86,text("place_remove"),data.manageable(),false,mx,my,
                    () -> placeAction(BuildingPayloads.Kind.PLACE_REMOVE,0));
        });
        KingdomUiAssets.section(g,font,text("places_available"),l+26,t+163,363,false);
        placeScrollLimit=Math.max(0,stands.size()-3);
        placeScroll=Math.clamp(placeScroll,0,placeScrollLimit);
        var candidates=layout.candidates();
        for(int row=0;row<3 && placeScroll+row<stands.size();row++) {
            int index=placeScroll+row,y=182+row*34;
            var stand=stands.get(index);
            var occupant=layout.assigned().stream().filter(a -> a.counter().equals(stand.counter())).findFirst();
            var free=stand.choices().stream().filter(i -> freeCandidate(candidates.get(i))).toList();
            boolean details=stand.counter().equals(placeDetails);
            var choices=free.isEmpty()?stand.choices():free;
            int option=details && !choices.isEmpty()?Math.floorMod(placeAlternative,choices.size()):0;
            int candidate=choices.isEmpty()?-1:choices.get(option);
            var place=candidate<0?occupant.orElseThrow():candidates.get(candidate);
            boolean current=assigned.filter(a -> samePlace(a,place)).isPresent();
            boolean blocked=free.isEmpty() || occupant.filter(a -> !a.usable()).isPresent();
            KingdomUiAssets.card(g,l+26,t+y,355,32,details || current);
            line(g,text("place_stand",index+1),l+33,t+y+4,115,INK);
            line(g,text(blocked?"place_blocked":occupant.isPresent()?"place_assigned":"place_available"),l+33,t+y+16,107,MUTED);
            if(details) {
                line(g,coordinates(place.position()),l+135,t+y+18,88,MUTED);
                if(within(mx,my,l+132,t+y+17,93,14)) hints.setTooltipForNextFrame(font,List.of(
                        Component.translatable(TEXT+"place_counter",coordinates(place.counter())),
                        Component.translatable(TEXT+"place_container",coordinates(place.container()))),mx,my);
                button(g,l,t,135,y-22,56,text("back"),true,false,mx,my,() -> placeDetails=null);
                if(choices.size()>1) button(g,l,t,194,y-22,33,(option+1)+"/"+choices.size(),true,false,mx,my,() -> placeAlternative++);
            } else button(g,l,t,135,y-17,75,text("place_details"),true,false,mx,my,() -> {
                placeDetails=stand.counter();
                placeAlternative=0;
            });
            button(g,l,t,229,y-17,80,text("place_mark"),true,false,mx,my,() -> highlightPlace(place));
            boolean canAssign=candidate>=0 && !free.isEmpty() && data.manageable() && !current;
            button(g,l,t,314,y-17,62,text(assigned.isPresent()?"place_replace":"place_assign"),canAssign,current,mx,my,
                    () -> placeAction(BuildingPayloads.Kind.PLACE_ASSIGN,candidate));
        }
        if(placeScrollLimit>0) VillageUiTheme.drawScrollBar(g,l+383,t+183,97,3,stands.size(),placeScroll,placeScrollLimit);
        if(stands.isEmpty()) VillageUiTheme.drawWrappedScaled(g,font,text("places_none"),l+31,t+192,352,MUTED,.8f,5);
        var status=data.feedback().isBlank()?text(data.manageable()?"place_status_hint":"mandate_required"):
                Component.translatable(data.feedback()).getString();
        VillageUiTheme.drawWrappedScaled(g,font,status,l+26,t+287,363,INK,.76f,2);
        button(g,l,t,218,292,166,text("travel_title"),true,false,mx,my,() -> marketPage=MarketPage.TRAVEL);
    }

    private void highlightPlace(BuildingPayloads.Stand place) {
        highlights=List.of(place.position(),place.counter(),place.container());
        highlightLevel=minecraft.level;
        highlightTicks=200;
    }

    private void marketBack() {
        marketPage=marketPage==MarketPage.TRAVEL?MarketPage.PLACES:MarketPage.NONE;
    }

    private static boolean samePlace(BuildingPayloads.Stand a,BuildingPayloads.Stand b) {
        return a.position().equals(b.position()) && a.counter().equals(b.counter()) && a.container().equals(b.container());
    }
    private void renderMarketTravel(GuiGraphics g,int l,int t,int mx,int my) {
        controls.clear(); subpage(g,l,t,text("travel_title"),KingdomUiAssets.DetailIcon.STALL_BLUE);
        button(g,l,t,376,10,24,text("close"),true,false,mx,my,this::marketBack);
        var trips=data.marketLayout().travel(); travelIndex=Math.min(travelIndex,Math.max(0,trips.size()-1));
        if(trips.isEmpty()) VillageUiTheme.drawWrappedScaled(g,font,text("travel_empty"),l+30,t+118,350,MUTED,.8f,7);
        else {
            var trip=trips.get(travelIndex);
            boolean returning=trip.phase().equals("returning");
            KingdomUiAssets.card(g,l+30,t+102,145,27,trip.phase().equals("home"));
            KingdomUiAssets.card(g,l+239,t+102,145,27,trip.phase().equals("stay")||trip.phase().equals("evening"));
            line(g,trip.home(),l+36,t+112,133,INK); line(g,trip.host(),l+245,t+112,133,INK);
            relationLine(g,l+178,t+115,l+236,t+115,trip.paused()?MUTED:0xFF56824B);
            line(g,returning?"<":" >",l+202,t+108,20,INK);
            VillageUiTheme.drawWrappedScaled(g,font,text("travel_phase."+trip.phase()),l+30,t+137,350,trip.paused()?0xFF9A3D32:INK,.8f,2);
            var lines=List.of(text("travel_person",trip.name()),text("travel_between",trip.home(),trip.host()),
                    trip.paused() && !trip.phase().equals("home")?text("travel_paused"):
                            trip.remaining()>0?text("travel_time",(trip.remaining()+19)/20):text("places_daytime"),
                    trip.late()?text("travel_late"):text("travel_routine"),text("travel_route"));
            var wrapped=travelLines(font,lines); int pages=Math.max(1,(wrapped.size()+6)/7); travelDetailPage=Math.min(travelDetailPage,pages-1);
            for(int i=0;i<7 && travelDetailPage*7+i<wrapped.size();i++)
                VillageUiTheme.drawStringScaled(g,font,wrapped.get(travelDetailPage*7+i),l+30,t+156+i*10,INK,.8f);
            button(g,l,t,286,211,24,"<",travelDetailPage>0,false,mx,my,() -> travelDetailPage--);
            line(g,text("travel_detail_pages"),l+230,t+241,50,MUTED);
            line(g,(travelDetailPage+1)+"/"+pages,l+316,t+241,38,MUTED);
            button(g,l,t,360,211,24,">",travelDetailPage+1<pages,false,mx,my,() -> travelDetailPage++);
            if(within(mx,my,l+28,t+104,356,126)) hints.setTooltipForNextFrame(font,Component.literal(text("travel_phase."+trip.phase())+"\n"+String.join("\n",lines)),mx,my);
            if(trips.size()>1) button(g,l,t,30,239,28,"<",true,false,mx,my,() -> {travelIndex=Math.floorMod(travelIndex-1,trips.size());travelDetailPage=0;});
            line(g,text("travel_trader_page",travelIndex+1,trips.size()),l+65,t+268,110,MUTED);
            if(trips.size()>1) button(g,l,t,180,239,28,">",true,false,mx,my,() -> {travelIndex=(travelIndex+1)%trips.size();travelDetailPage=0;});
        }
    }
    static List<String> travelLines(net.minecraft.client.gui.Font font,List<String> paragraphs) {
        var result=new ArrayList<String>();
        for(var paragraph:paragraphs) {
            for(var line:VillageUiTheme.wrapScaledLines(font,paragraph,350,.8f)) {
                var part=new StringBuilder();
                for(int cp:line.codePoints().toArray()) {
                    String glyph=new String(Character.toChars(cp));
                    if(!part.isEmpty() && font.width(part+glyph)*.8f>350) { result.add(part.toString()); part.setLength(0); }
                    part.append(glyph);
                }
                if(!part.isEmpty()) result.add(part.toString());
            }
            result.add("");
        }
        return List.copyOf(result);
    }
    private static String coordinates(BlockPos p) { return p.getX()+", "+p.getY()+", "+p.getZ(); }
    private void placeAction(BuildingPayloads.Kind kind,int candidate) {
        if(!closed && ClientPlayNetworking.canSend(BuildingPayloads.Action.ID))
            UiTestTour.send(new BuildingPayloads.Action(session(),data.revision(),kind,data.selectedVillage(),Integer.toString(placeSlot),candidate));
    }
    private void name(BuildingPayloads.Kind kind) {
        naming=kind; namingPending=false; nameField.setValue(data.name().isBlank()?text("default_name"):data.name()); nameField.setVisible(true); nameField.moveCursorToEnd(false); setInitialFocus(nameField);
    }
    private void cancelName() {
        naming=null; namingPending=false; compactNameEmblem=-1;
        if(nameField!=null) { nameField.setEditable(true); nameField.setVisible(false); nameField.setFocused(false); }
        setFocused(null);
    }
    private void saveName() {
        if(naming==null || nameField==null || closed || namingPending || !de.quest.kingdom.LivingKingdomsState.validName(nameField.getValue())
                || !ClientPlayNetworking.canSend(BuildingPayloads.Action.ID)) return;
        if (naming == BuildingPayloads.Kind.COMPACT_ACTION) {
            compactAction(compactNameToken, nameField.getValue());
            return;
        }
        action(naming,data.selectedVillage(),nameField.getValue());
        if(naming==BuildingPayloads.Kind.FOUND || naming==BuildingPayloads.Kind.CONFIRM) namingPending=true;
        else cancelName();
    }
    private void action(BuildingPayloads.Kind kind) { action(kind,data.selectedVillage(),""); }
    private void action(BuildingPayloads.Kind kind, UUID target, String name) {
        if (!closed && ClientPlayNetworking.canSend(BuildingPayloads.Action.ID))
            UiTestTour.send(new BuildingPayloads.Action(session(),data.revision(),kind,target,name,0));
    }
    @Override protected boolean handleMouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button()!=InputConstants.MOUSE_BUTTON_LEFT) return super.handleMouseClicked(click,doubled);
        int x=responsiveMouseX(click.x(),W,H), y=responsiveMouseY(click.y(),W,H);
        for (Control control : List.copyOf(controls)) if (within(x,y,control.x,control.y,control.width,control.height)) {
            if (control.enabled) control.action.run(); return true;
        }
        if (naming!=null) return nameField.mouseClicked(new MouseButtonEvent(x,y,click.buttonInfo()),doubled);
        return false;
    }
    private void enterDiplomacy(DiplomacyParent parent) {
        diplomacyParent = parent;
        diplomacyEditing = true;
    }

    @Override public void tick() {
        super.tick();
        if (++deskHeartbeat >= 200) {
            deskHeartbeat = 0;
            action(BuildingPayloads.Kind.KEEP_OPEN);
        }
        if(offerPendingRevision>=0 && offerPendingTicks<200) offerPendingTicks++;
        if (compactPending!=null && !compactTimedOut && ++compactPendingTicks>=200) {
            compactTimedOut = true;
            compactFeedback = Component.translatable("screen.village-quest.quest_dialog.timeout");
            compactFailed = true;
        }
        if (crisisPending>=0 && ++crisisPendingTicks>=100) {
            crisisPending=-1;
            action(BuildingPayloads.Kind.RECHECK);
        }
    }
    @Override public void onClose() {
        if (compactPending!=null && !compactTimedOut) return;
        if (compactTimedOut) { closeSession(); super.onClose(); return; }
        if(checkHelp>=0) { checkHelp=-1; return; }
        if(naming!=null || releasing) { cancelName(); releasing=false; return; }
        if (compactEditing && councilOptions!=null) { openCouncilOptions(null); return; }
        if (compactEditing && roadDiplomacy) { roadDiplomacy = false; compactScroll=0; return; }
        if (compactEditing) { compactEditing = false; return; }
        if(crisisEditing) { crisisEditing=false; return; }
        if(diplomacyEditing) {
            diplomacyEditing=false;
            projectEditing=diplomacyParent==DiplomacyParent.PROJECTS;
            relationEditing=diplomacyParent==DiplomacyParent.RELATIONS;
            return;
        }
        if(projectEditing) { projectEditing=false; return; }
        if(marketPage!=MarketPage.NONE) { marketBack(); return; }
        if(villageEditing) { villageEditing=false; return; }
        if(relationEditing) { relationEditing=false; return; }
        if (councilBuildings || councilTrade) {
            councilBuildings=false; councilTrade=false;
            return;
        }
        closeSession(); super.onClose();
    }
    @Override public void removed() {
        var next=minecraft.gui.screen();
        if (!(next instanceof CompatScreen screen) || screen.navigationParent()!=this) closeSession();
        super.removed();
    }
    private void closeSession() { if (!closed) { action(BuildingPayloads.Kind.CLOSE); closed=true; } }
    private void mark(int row) {
        if (minecraft.level==null) return; highlights=data.rows().get(row).targets(); highlightLevel=minecraft.level; highlightTicks=200;
    }
    /** Bounded local visual aid survives closing the checklist; no server evidence or block mutation. */
    public static void tickHighlights(Minecraft client) {
        if (client.level==null || client.level!=highlightLevel || highlightTicks<=0) { clearHighlights(); return; }
        if (highlightTicks--%10==0) for (BlockPos pos:highlights) if (client.level.hasChunkAt(pos))
            client.level.addParticle(ParticleTypes.HAPPY_VILLAGER,pos.getX()+.5,pos.getY()+.8,pos.getZ()+.5,0,.03,0);
    }
    public static void clearHighlights() { highlights=List.of(); highlightLevel=null; highlightTicks=0; }
    private static boolean within(int x,int y,int left,int top,int w,int h) { return x>=left&&x<left+w&&y>=top&&y<top+h; }
    private record Control(int x,int y,int width,boolean enabled,Runnable action,int height) {
        Control(int x,int y,int width,boolean enabled,Runnable action) { this(x,y,width,enabled,action,18); }
    }
}
