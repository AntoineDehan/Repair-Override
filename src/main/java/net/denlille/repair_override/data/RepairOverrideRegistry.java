package net.denlille.repair_override.data;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public final class RepairOverrideRegistry {

    private static volatile Map<Item, Ingredient> OVERRIDES = Map.of();

    private RepairOverrideRegistry() {}

    public static @Nullable Ingredient get(Item item) {
        return OVERRIDES.get(item);
    }

    public static void replaceAll(Map<Item, Ingredient> newOverrides) {
        OVERRIDES = Map.copyOf(newOverrides);
    }

    public static int size() {
        return OVERRIDES.size();
    }
}
