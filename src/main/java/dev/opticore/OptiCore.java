package dev.opticore;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

@Mod(OptiCore.MOD_ID)
public class OptiCore {
    public static final String MOD_ID = "opticore";

    public OptiCore() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, OptiCoreConfig.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) {
            registerClientAtlasSource();
        }
    }

    /** Client only (the class reference is resolved lazily, so a dedicated server never loads it). */
    private static void registerClientAtlasSource() {
        try {
            dev.opticore.client.ctm.CtmTilesSpriteSource.register();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            org.slf4j.LoggerFactory.getLogger(OptiCore.class)
                    .error("OptiCore: could not register the CTM atlas sprite source", exception);
        }
    }
}
