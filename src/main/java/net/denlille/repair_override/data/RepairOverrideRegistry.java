package net.denlille.repair_override.data;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Phase 1 stub: hardcoded test overrides for Mixin validation.
 * Replaced in Phase 2 by a datapack-driven implementation.
 */
public final class RepairOverrideRegistry {

    private static final Map<Item, Ingredient> HARDCODED = Map.of(
            Items.DIAMOND_PICKAXE, Ingredient.of(Items.GOLD_INGOT)
    );

    private RepairOverrideRegistry() {}

    public static @Nullable Ingredient get(Item item) {
        return HARDCODED.get(item);
    }
}
