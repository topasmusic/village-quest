package de.quest.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonParser;
import de.quest.reward.StoryReward;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import org.junit.jupiter.api.Test;

final class BlockItemNamesTest {
    @Test void blockItemsUseExistingNamesInAllFourLanguages() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var description = Item.Properties.class.getDeclaredMethod("effectiveDescriptionId");
        description.setAccessible(true);
        var initializerField=Item.Properties.class.getDeclaredField("componentInitializer");
        initializerField.setAccessible(true);
        var ids = new ArrayList<>(List.of("apiary_charter_plaque", "village_ledger_plaque", "forge_charter_plaque",
                "market_charter_plaque", "pasture_charter_plaque", "watch_bell_reliquary", "guild_wayshrine",
                "guild_notice_post", "emberglass_lantern", "guild_milestone", "council_seat", "inn_barrel",
                "market_stall", "market_desk", "storehouse_anchor"));
        for (var reward : StoryReward.values()) if (reward.placeable()) ids.add(reward.id());
        for (var locale : List.of("de_de", "en_us", "es_es", "fr_fr")) {
            try (var stream = getClass().getResourceAsStream("/assets/village-quest/lang/" + locale + ".json")) {
                var catalog = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                var previous=Language.getInstance();
                var language=org.mockito.Mockito.mock(Language.class);
                org.mockito.Mockito.when(language.getOrDefault(org.mockito.ArgumentMatchers.anyString())).thenAnswer(call-> {
                    String key=call.getArgument(0);
                    return catalog.has(key)?catalog.get(key).getAsString():key;
                });
                org.mockito.Mockito.when(language.getOrDefault(org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyString())).thenAnswer(call-> {
                    String key=call.getArgument(0);
                    return catalog.has(key)?catalog.get(key).getAsString():call.getArgument(1);
                });
                Language.inject(language);
                try {
                for (var id : ids) {
                    var key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("village-quest", id));
                    var properties = ModItems.blockItemProperties(key, 1);
                    String name = (String) description.invoke(properties);
                    assertEquals("block.village-quest." + id, name);
                    var builder=DataComponentMap.builder();
                    @SuppressWarnings("unchecked") var initializer=(DataComponentInitializers.Initializer<Item>)initializerField.get(properties);
                    initializer.run(builder,net.minecraft.core.RegistryAccess.EMPTY,key);
                    var components=builder.build();
                    Component displayed=components.get(DataComponents.ITEM_NAME);
                    assertEquals(name,((TranslatableContents)displayed.getContents()).getKey());
                    assertEquals(catalog.get(name).getAsString(),displayed.getString(),locale+" "+id);
                    var lore=components.get(DataComponents.LORE);
                    if(lore!=null) for(var line:lore.lines()) {
                        String tooltip=((TranslatableContents)line.getContents()).getKey();
                        assertFalse(line.getString().equals(tooltip),locale+" unresolved tooltip "+tooltip);
                        assertFalse(line.getString().isBlank(),locale+" blank tooltip "+tooltip);
                    }
                }
                } finally { Language.inject(previous); }
            }
        }
    }
}
