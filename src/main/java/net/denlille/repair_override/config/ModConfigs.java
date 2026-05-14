package net.denlille.repair_override.config;

import net.minecraftforge.common.ForgeConfigSpec;
import org.apache.commons.lang3.tuple.Pair;

public final class ModConfigs {

    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Common COMMON;

    static {
        Pair<Common, ForgeConfigSpec> pair = new ForgeConfigSpec.Builder().configure(Common::new);
        COMMON = pair.getLeft();
        COMMON_SPEC = pair.getRight();
    }

    private ModConfigs() {}

    public static class Common {
        public final ForgeConfigSpec.BooleanValue debug;

        Common(ForgeConfigSpec.Builder builder) {
            this.debug = builder
                    .comment("Enable debug logging for repair overrides.")
                    .define("debug", false);
        }
    }
}
