package dev.opticore.client.ctm;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import dev.opticore.client.CtmRuleRepository;
import dev.opticore.ctm.CtmBlockIndex;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.renderer.texture.atlas.SpriteSources;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Optional;

/**
 * Atlas sprite source that stitches the tile PNGs referenced by usable CTM rules into the block atlas, so that
 * quads can sample them. Referenced from assets/minecraft/atlases/blocks.json (atlas definitions of all packs are
 * merged). It never throws: any failure only means no CTM tiles are added and affected faces stay vanilla.
 */
public final class CtmTilesSpriteSource implements SpriteSource {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final CtmTilesSpriteSource INSTANCE = new CtmTilesSpriteSource();
    private static final Codec<CtmTilesSpriteSource> CODEC = Codec.unit(INSTANCE);
    private static SpriteSourceType type;

    private CtmTilesSpriteSource() {}

    /**
     * Registers the source type. Must run before the first atlas load (called from the mod constructor, client only).
     * In 1.20.1 SpriteSources.register is private and Forge offers no event for it, so it is invoked reflectively.
     * The method is found by signature (static, (String, Codec) -> SpriteSourceType) rather than by name, because
     * names are obfuscated at runtime.
     */
    public static synchronized void register() throws ReflectiveOperationException {
        if (type != null) return;
        for (Method method : SpriteSources.class.getDeclaredMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (Modifier.isStatic(method.getModifiers()) && parameters.length == 2
                    && parameters[0] == String.class && parameters[1] == Codec.class
                    && SpriteSourceType.class.isAssignableFrom(method.getReturnType())) {
                method.setAccessible(true);
                type = (SpriteSourceType) method.invoke(null, "opticore:ctm_tiles", CODEC);
                return;
            }
        }
        throw new NoSuchMethodException("no static (String, Codec) -> SpriteSourceType method on SpriteSources");
    }

    @Override
    public void run(ResourceManager resourceManager, Output output) {
        try {
            if (!CtmRuntime.enabled()) return;
            CtmBlockIndex index = CtmBlockIndex.build(CtmRuleRepository.read(resourceManager));
            int added = 0;
            for (String tileId : index.tileIds()) {
                ResourceLocation id = new ResourceLocation(tileId);
                ResourceLocation file = new ResourceLocation(id.getNamespace(), id.getPath() + ".png");
                Optional<Resource> resource = resourceManager.getResource(file);
                if (resource.isPresent()) {
                    output.add(id, resource.get());
                    added++;
                }
            }
            LOGGER.info("OptiCore CTM: added {} of {} tile texture(s) to the block atlas", added, index.tileIds().size());
        } catch (RuntimeException | LinkageError exception) {
            LOGGER.error("OptiCore CTM: could not add tile textures to the block atlas", exception);
        }
    }

    @Override
    public SpriteSourceType type() {
        return type;
    }
}
