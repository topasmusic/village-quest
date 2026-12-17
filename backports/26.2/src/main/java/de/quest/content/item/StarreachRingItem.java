package de.quest.content.item;

import de.quest.archive.GuildArchiveService;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class StarreachRingItem extends Item {
    public StarreachRingItem(Properties settings) {
        super(settings);
    }


    @Override
    public boolean isFoil(ItemStack stack) {
        return !GuildArchiveService.isSuperseded(stack);
    }
}
