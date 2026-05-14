package net.denlille.repair_override.mixin;

import net.denlille.repair_override.RepairOverride;
import net.denlille.repair_override.config.ModConfigs;
import net.denlille.repair_override.data.RepairOverrideRegistry;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ElytraItem.class)
public class ElytraItemMixin {

    @Inject(method = "isValidRepairItem", at = @At("HEAD"), cancellable = true)
    private void repair_override$applyOverride(ItemStack toRepair, ItemStack repair,
                                                CallbackInfoReturnable<Boolean> cir) {
        Ingredient override = RepairOverrideRegistry.get(toRepair.getItem());
        if (override == null) return;

        boolean result = override.test(repair);
        if (ModConfigs.COMMON.debug.get()) {
            RepairOverride.LOGGER.debug("[RepairOverride] {} + {} = {}",
                    toRepair.getItem(), repair.getItem(), result);
        }
        cir.setReturnValue(result);
    }
}
