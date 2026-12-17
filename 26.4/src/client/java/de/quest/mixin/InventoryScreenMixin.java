package de.quest.mixin;

import de.quest.client.ui.InventoryJournalButtonLayout;
import de.quest.client.ui.InventoryJournalCompat;
import de.quest.client.ui.InventoryJournalTutorialState;
import de.quest.client.ui.TutorialHintRenderer;
import de.quest.client.ui.VillageUiTheme;
import de.quest.client.ui.VillageTooltip;
import net.minecraft.client.Minecraft;
import de.quest.client.compat.GuiGraphics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import de.quest.VillageQuest;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin extends AbstractRecipeBookScreen<InventoryMenu> {
    @Unique
    private static final Identifier VILLAGE_QUEST$JOURNAL_BUTTON_TEXTURE =
            Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "textures/gui/journal_inventory_button.png");
    @Unique
    private static final int VILLAGE_QUEST$JOURNAL_ICON_SIZE = 14;
    @Unique
    private static final int VILLAGE_QUEST$JOURNAL_TEXTURE_SIZE = 14;
    @Unique
    private static final int VILLAGE_QUEST$FALLBACK_BUTTON_WIDTH = 20;
    @Unique
    private static final int VILLAGE_QUEST$FALLBACK_BUTTON_HEIGHT = 18;
    @Unique
    private static final int VILLAGE_QUEST$FALLBACK_BUTTON_X_OFFSET = 126;
    @Unique
    private static final int VILLAGE_QUEST$FALLBACK_BUTTON_Y_OFFSET = 61;
    @Unique
    private float villageQuest$journalRevealProgress = 0.0f;
    @Unique
    private Button villageQuest$journalFallbackButton;

    protected InventoryScreenMixin(InventoryMenu menu, RecipeBookComponent<?> recipes, Inventory inventory, Component title) {
        super(menu, recipes, inventory, title);
    }

    @Unique
    private InventoryJournalButtonLayout.Layout villageQuest$journalLayout() {
        return InventoryJournalButtonLayout.resolve((HandledScreenAccessor) (Object) this, villageQuest$useTopRightFallback());
    }

    @Unique
    private int villageQuest$inventoryLeft() {
        return ((HandledScreenAccessor) (Object) this).villageQuest$getX();
    }

    @Unique
    private int villageQuest$inventoryRight() {
        HandledScreenAccessor accessor = (HandledScreenAccessor) (Object) this;
        return accessor.villageQuest$getX() + accessor.villageQuest$getBackgroundWidth();
    }

    @Unique
    private int villageQuest$inventoryTop() {
        return ((HandledScreenAccessor) (Object) this).villageQuest$getY();
    }

    @Unique
    private boolean villageQuest$useTopRightFallback() {
        return InventoryJournalCompat.shouldUseTopRightFallback(Minecraft.getInstance());
    }

    @Unique
    private boolean villageQuest$isJournalButtonEnabled() {
        return InventoryJournalCompat.isInventoryJournalButtonEnabled(Minecraft.getInstance());
    }

    @Unique
    private boolean villageQuest$shouldRenderJournalOverlay() {
        return InventoryJournalCompat.shouldRenderInventoryJournalOverlay(Minecraft.getInstance());
    }

    @Unique
    private boolean villageQuest$shouldUseWidgetFallbackButton() {
        return InventoryJournalCompat.shouldUseWidgetFallbackButton(Minecraft.getInstance());
    }

    @Unique
    private boolean villageQuest$shouldShowJournalTutorial() {
        Minecraft client = Minecraft.getInstance();
        return client != null
                && (villageQuest$shouldRenderJournalOverlay() || villageQuest$shouldUseWidgetFallbackButton())
                && client.player != null
                && InventoryJournalTutorialState.shouldShowInventoryHint();
    }

    @Unique
    private void villageQuest$sendJournalCommand() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.player.connection == null) {
            return;
        }
        InventoryJournalTutorialState.markInventoryHintSeen();
        de.quest.client.network.UiNavigation.open(de.quest.network.UiNavigationPayload.Target.JOURNAL);
    }

    @Unique
    private void villageQuest$updateFallbackButton() {
        if (this.villageQuest$journalFallbackButton == null) {
            return;
        }
        boolean visible = villageQuest$shouldUseWidgetFallbackButton();
        this.villageQuest$journalFallbackButton.setVisible(visible);
        this.villageQuest$journalFallbackButton.active = visible;
        if (!visible) {
            return;
        }
        int x = villageQuest$inventoryLeft() + VILLAGE_QUEST$FALLBACK_BUTTON_X_OFFSET;
        int y = villageQuest$inventoryTop() + VILLAGE_QUEST$FALLBACK_BUTTON_Y_OFFSET;
        this.villageQuest$journalFallbackButton.setPosition(x, y);
    }

    @Override
    protected void init() {
        super.init();
        if (this.villageQuest$journalFallbackButton == null) {
            this.villageQuest$journalFallbackButton = Button.builder(
                            Component.translatable("screen.village-quest.inventory.journal_button"),
                            button -> villageQuest$sendJournalCommand()
                    )
                    .bounds(0, 0, VILLAGE_QUEST$FALLBACK_BUTTON_WIDTH, VILLAGE_QUEST$FALLBACK_BUTTON_HEIGHT)
                    .build();
        }
        addRenderableWidget(this.villageQuest$journalFallbackButton);
        villageQuest$updateFallbackButton();
    }

    @Unique
    private VisibleArea villageQuest$visibleArea(InventoryJournalButtonLayout.Layout layout, float revealProgress) {
        int renderX = layout.renderX(revealProgress);
        int renderY = layout.renderY(revealProgress);
        if (layout.mode() == InventoryJournalButtonLayout.LayoutMode.BOOKMARK_TAB_RIGHT) {
            int x = Math.max(renderX, villageQuest$inventoryRight());
            int width = (renderX + layout.width()) - x;
            return new VisibleArea(x, renderY, width, layout.height());
        }
        if (layout.mode() == InventoryJournalButtonLayout.LayoutMode.BOOKMARK_TAB_TOP_RIGHT) {
            int height = Math.min(layout.height(), villageQuest$inventoryTop() - renderY);
            return new VisibleArea(renderX, renderY, layout.width(), height);
        }
        return new VisibleArea(renderX, renderY, layout.width(), layout.height());
    }

    @Unique
    private boolean villageQuest$isHoveringJournalButton(double mouseX, double mouseY, float revealProgress) {
        if (!villageQuest$shouldRenderJournalOverlay()) {
            return false;
        }
        InventoryJournalButtonLayout.Layout layout = villageQuest$journalLayout();
        VisibleArea visibleArea = villageQuest$visibleArea(layout, revealProgress);
        if (visibleArea.width() <= 0 || visibleArea.height() <= 0) {
            return false;
        }
        return mouseX >= visibleArea.x()
                && mouseX < visibleArea.x() + visibleArea.width()
                && mouseY >= visibleArea.y()
                && mouseY < visibleArea.y() + visibleArea.height();
    }

    @Unique
    private boolean villageQuest$isHoveringJournalButton(double mouseX, double mouseY) {
        return villageQuest$isHoveringJournalButton(mouseX, mouseY, villageQuest$journalRevealProgress);
    }

    @Inject(
            method = "extractBackground",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/screens/inventory/AbstractRecipeBookScreen;extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V",
                    shift = At.Shift.AFTER
            )
    )
    private void villageQuest$renderJournalButtonBehindInventory(GuiGraphicsExtractor context, CallbackInfo ci) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        villageQuest$updateFallbackButton();
        if (!villageQuest$shouldRenderJournalOverlay()) {
            return;
        }
        try {
            InventoryJournalButtonLayout.Layout layout = villageQuest$journalLayout();
            boolean hovered = villageQuest$isHoveringJournalButton(mouseX, mouseY);
            boolean tutorialVisible = villageQuest$shouldShowJournalTutorial();
            villageQuest$journalRevealProgress = Mth.lerp(0.35f, villageQuest$journalRevealProgress, hovered || tutorialVisible ? 1.0f : 0.0f);
            if (villageQuest$journalRevealProgress < 0.02f) {
                villageQuest$journalRevealProgress = 0.0f;
            } else if (villageQuest$journalRevealProgress > 0.98f) {
                villageQuest$journalRevealProgress = 1.0f;
            }

            int x = layout.renderX(villageQuest$journalRevealProgress);
            int y = layout.renderY(villageQuest$journalRevealProgress);
            int width = layout.width();
            int height = layout.height();
            // Same tab surface as the journal. Existing reveal geometry and fallback stay intact.
            VillageUiTheme.drawTab(new GuiGraphics(context),x,y,width,height,false,hovered);

            int iconAreaWidth = layout.mode() == InventoryJournalButtonLayout.LayoutMode.BOOKMARK_TAB_RIGHT
                    ? layout.contentWidth()
                    : width;
            int iconBaseX = layout.mode() == InventoryJournalButtonLayout.LayoutMode.BOOKMARK_TAB_RIGHT
                    ? x + layout.overlap()
                    : x;
            int iconAreaHeight = layout.mode() == InventoryJournalButtonLayout.LayoutMode.BOOKMARK_TAB_TOP_RIGHT
                    ? layout.contentHeight()
                    : height;
            int iconBaseY = layout.mode() == InventoryJournalButtonLayout.LayoutMode.BOOKMARK_TAB_TOP_RIGHT
                    ? y
                    : y;
            int iconX = iconBaseX + Math.max(1, (iconAreaWidth - VILLAGE_QUEST$JOURNAL_ICON_SIZE) / 2);
            int iconY = iconBaseY + Math.max(1, (iconAreaHeight - VILLAGE_QUEST$JOURNAL_ICON_SIZE) / 2);
            context.blit(
                    GuiPipeline.TEXTURED,
                    VILLAGE_QUEST$JOURNAL_BUTTON_TEXTURE,
                    iconX,
                    iconY,
                    0.0f,
                    0.0f,
                    VILLAGE_QUEST$JOURNAL_ICON_SIZE,
                    VILLAGE_QUEST$JOURNAL_ICON_SIZE,
                    VILLAGE_QUEST$JOURNAL_TEXTURE_SIZE,
                    VILLAGE_QUEST$JOURNAL_TEXTURE_SIZE
            );

        } catch (Throwable throwable) {
            InventoryJournalCompat.disableInventoryJournalOverlayForSession("inventory journal button render", throwable);
        }
    }

    @Unique
    private void villageQuest$renderJournalTutorial(GuiGraphicsExtractor context) {
        if (!villageQuest$shouldShowJournalTutorial()) {
            return;
        }

        int targetX;
        int targetY;
        int targetWidth;
        int targetHeight;
        if (villageQuest$shouldUseWidgetFallbackButton()
                && this.villageQuest$journalFallbackButton != null
                && this.villageQuest$journalFallbackButton.isVisible()) {
            targetX = this.villageQuest$journalFallbackButton.getX();
            targetY = this.villageQuest$journalFallbackButton.getY();
            targetWidth = VILLAGE_QUEST$FALLBACK_BUTTON_WIDTH;
            targetHeight = VILLAGE_QUEST$FALLBACK_BUTTON_HEIGHT;
        } else if (villageQuest$shouldRenderJournalOverlay()) {
            InventoryJournalButtonLayout.Layout layout = villageQuest$journalLayout();
            targetX = layout.renderX(villageQuest$journalRevealProgress);
            targetY = layout.renderY(villageQuest$journalRevealProgress);
            targetWidth = layout.width();
            targetHeight = layout.height();
        } else {
            return;
        }

        TutorialHintRenderer.drawHint(
                new GuiGraphics(context),
                Minecraft.getInstance().font,
                Component.translatable("screen.village-quest.inventory.journal_button_tutorial"),
                this.width,
                this.height,
                targetX,
                targetY,
                targetWidth,
                targetHeight,
                TutorialHintRenderer.Placement.RIGHT,
                true,
                (int) Math.round(Math.sin(System.currentTimeMillis() / 180.0d) * 2.0d)
        );
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void villageQuest$renderJournalTooltip(GuiGraphicsExtractor context, CallbackInfo ci) {
        int mouseX = context.mouseX();
        int mouseY = context.mouseY();
        var tooltip=new VillageTooltip();
        villageQuest$updateFallbackButton();
        if(villageQuest$shouldUseWidgetFallbackButton() && villageQuest$journalFallbackButton!=null && villageQuest$journalFallbackButton.isVisible()) {
            var button=villageQuest$journalFallbackButton;
            var graphics=new GuiGraphics(context);
            VillageUiTheme.drawTab(graphics,button.getX(),button.getY(),button.getWidth(),button.getHeight(),false,(button.isHovered() || button.isFocused()));
            VillageUiTheme.drawIcon(graphics,VillageUiTheme.icon("story"),button.getX()+3,button.getY()+2,14);
            if((button.isHovered() || button.isFocused())) tooltip.set(Component.translatable("screen.village-quest.inventory.journal_button"));
        }
        villageQuest$renderJournalTutorial(context);
        if (!villageQuest$shouldRenderJournalOverlay()) {
            tooltip.draw(new GuiGraphics(context),Minecraft.getInstance().font,mouseX,mouseY);
            return;
        }
        boolean hovered = villageQuest$isHoveringJournalButton(mouseX, mouseY);
        if (hovered) {
            tooltip.set(Component.translatable("screen.village-quest.inventory.journal_button"));
        }
        tooltip.draw(new GuiGraphics(context),Minecraft.getInstance().font,mouseX,mouseY);
    }

    @Unique
    private record VisibleArea(int x, int y, int width, int height) {}
}
