package de.quest.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import de.quest.registry.ModRecipeBookCategories;
import net.minecraft.client.gui.components.ItemTabButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(RecipeBookComponent.class)
public abstract class RecipeBookTabButtonMixin {
    @WrapOperation(method = "updateTabs", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ItemTabButton$Builder;build()Lnet/minecraft/client/gui/components/ItemTabButton;"))
    private ItemTabButton villagequest$labelRecipeTab(ItemTabButton.Builder builder, Operation<ItemTabButton> original,
                                                       @Local RecipeBookComponent.TabInfo tabInfo) {
        var button = original.call(builder);
        if (tabInfo.category() == ModRecipeBookCategories.VILLAGE_QUEST) {
            button.setTooltip(Tooltip.create(Component.translatable("gui.village-quest.recipe_book.category")));
        }
        return button;
    }
}
