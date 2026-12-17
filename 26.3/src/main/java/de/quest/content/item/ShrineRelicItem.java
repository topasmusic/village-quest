package de.quest.content.item;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class ShrineRelicItem extends Item {
    private final boolean foil;
    public ShrineRelicItem(Properties properties, boolean foil) { super(properties); this.foil = foil; }
    @Override public boolean isFoil(ItemStack stack) { return foil; }
}
