package net.denlille.repair_override.event;

import net.denlille.repair_override.RepairOverride;
import net.denlille.repair_override.data.RepairOverrideLoader;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = RepairOverride.MODID)
public class RegisterEventHandler {

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new RepairOverrideLoader());
        RepairOverride.LOGGER.info("[RepairOverride] Registered datapack reload listener");
    }
}
