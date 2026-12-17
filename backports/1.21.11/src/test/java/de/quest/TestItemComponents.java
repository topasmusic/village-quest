package de.quest;

import java.lang.reflect.Field;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.Item;

/** Supplies item prototypes in unit tests that bootstrap vanilla without initializing Village Quest. */
public final class TestItemComponents {
    private static final Field COMPONENTS = componentsField();

    private TestItemComponents() {}

    public static void set(Item item, DataComponentMap components) {
        try {
            COMPONENTS.set(item, components);
        } catch (IllegalAccessException error) {
            throw new AssertionError(error);
        }
    }

    private static Field componentsField() {
        try {
            var field = Item.class.getDeclaredField("components");
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException error) {
            throw new AssertionError(error);
        }
    }
}
