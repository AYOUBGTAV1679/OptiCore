package dev.opticore.client;

import dev.opticore.light.DynamicLightScheduler;
import dev.opticore.light.DynamicLightSelector;
import dev.opticore.light.DynamicLightSelector.Candidate;
import dev.opticore.light.DynamicLightSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.monster.Blaze;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Client-only dynamic-light source collection and bounded section invalidation.
 *
 * The light-color mixin consumes the scheduler's calculated level. This controller only
 * observes client entities; it never changes server/world block-light data.
 */
public final class DynamicLightController {
    private static final DynamicLightScheduler SCHEDULER = new DynamicLightScheduler(64);
    private static final Set<Long> ACTIVE_SOURCE_IDS = new HashSet<>();
    private static ClientLevel trackedLevel;
    private static int ticksUntilScan;

    private DynamicLightController() {}

    public static void tick(Minecraft minecraft) {
        if (!dev.opticore.OptiCoreConfig.ENABLE_DYNAMIC_LIGHT.get()
                || minecraft.level == null || minecraft.levelRenderer == null) {
            reset(minecraft.levelRenderer);
            return;
        }

        ClientLevel level = minecraft.level;
        if (trackedLevel != level) {
            // Source IDs and section coordinates are only meaningful within one client level.
            SCHEDULER.clear();
            SCHEDULER.drainDirtySections(Integer.MAX_VALUE);
            ACTIVE_SOURCE_IDS.clear();
            trackedLevel = level;
            ticksUntilScan = 0;
        }

        SCHEDULER.setMaxSources(dev.opticore.OptiCoreConfig.DYNAMIC_LIGHT_MAX_SOURCES.get());
        if (ticksUntilScan-- <= 0) {
            ticksUntilScan = dev.opticore.OptiCoreConfig.DYNAMIC_LIGHT_SCAN_INTERVAL_TICKS.get() - 1;
            scan(minecraft, level);
        }

        int budget = dev.opticore.OptiCoreConfig.DYNAMIC_LIGHT_REBUILD_BUDGET.get();
        for (long section : SCHEDULER.drainDirtySections(budget)) {
            markSectionDirty(minecraft.levelRenderer, level, section);
        }
    }

    private static void scan(Minecraft minecraft, ClientLevel level) {
        List<Candidate> candidates = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof Player player) {
                addItemSource(candidates, player, player.getMainHandItem(), 1L);
                addItemSource(candidates, player, player.getOffhandItem(), 2L);
            } else if (entity instanceof ItemEntity itemEntity) {
                addItemSource(candidates, itemEntity, itemEntity.getItem(), 3L);
            }

            int entityLight = entity.isOnFire() ? 15 : (entity instanceof Blaze ? 10 : 0);
            if (entityLight > 0) {
                candidates.add(new Candidate(sourceId(entity, 0L), entity.getX(),
                        entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(), entityLight));
            }
        }

        // Only nearby sources can affect the rendered scene. Rank by brightness and distance so
        // a crowded entity list cannot fill the cap with distant lights and drop the player's torch.
        var camera = minecraft.gameRenderer.getMainCamera().getPosition();
        List<Candidate> selected = DynamicLightSelector.select(candidates,
                camera.x, camera.y, camera.z, 48.0,
                dev.opticore.OptiCoreConfig.DYNAMIC_LIGHT_MAX_SOURCES.get());
        Set<Long> tracked = DynamicLightSelector.sync(SCHEDULER, selected, ACTIVE_SOURCE_IDS);
        ACTIVE_SOURCE_IDS.clear();
        ACTIVE_SOURCE_IDS.addAll(tracked);
    }

    private static void addItemSource(List<Candidate> candidates, Entity entity, ItemStack stack, long slot) {
        if (stack.isEmpty()) return;
        Block block = Block.byItem(stack.getItem());
        BlockState state = block.defaultBlockState();
        int light = state.getLightEmission();
        if (light <= 0) return;

        double yOffset = entity instanceof Player ? Math.min(1.35, entity.getBbHeight() * 0.8) : 0.25;
        candidates.add(new Candidate(sourceId(entity, slot), entity.getX(),
                entity.getY() + yOffset, entity.getZ(), light));
    }

    private static long sourceId(Entity entity, long slot) {
        return (((long) entity.getId()) << 3) ^ slot;
    }

    private static void reset(LevelRenderer renderer) {
        ClientLevel current = Minecraft.getInstance().level;
        if (trackedLevel == null && ACTIVE_SOURCE_IDS.isEmpty()
                && SCHEDULER.sourceCount() == 0 && SCHEDULER.pendingSections() == 0) return;

        ACTIVE_SOURCE_IDS.clear();
        trackedLevel = null;
        ticksUntilScan = 0;

        // Once the client world is gone, its renderer/sections are gone too: discard queued
        // invalidations instead of asking a stale LevelRenderer to rebuild sections from it.
        if (current == null || renderer == null) {
            SCHEDULER.reset();
            return;
        }

        // When the feature is merely disabled in a still-loaded world, remove the sources and
        // invalidate their old influence regions gradually so no stale light remains.
        SCHEDULER.clear();
        for (long section : SCHEDULER.drainDirtySections(
                dev.opticore.OptiCoreConfig.DYNAMIC_LIGHT_REBUILD_BUDGET.get())) {
            markSectionDirty(renderer, current, section);
        }
    }

    /**
     * LevelRenderer.setSectionDirty(int, int, int) takes SECTION coordinates (block coordinates divided by 16),
     * which is what the scheduler's section keys already are. Sections outside the level's height are skipped
     * because the renderer's view area would wrap them onto unrelated sections.
     */
    private static void markSectionDirty(LevelRenderer renderer, ClientLevel level, long section) {
        int sy = DynamicLightScheduler.sectionY(section);
        if (level != null && (sy < level.getMinSection() || sy >= level.getMaxSection())) return;
        renderer.setSectionDirty(DynamicLightScheduler.sectionX(section), sy, DynamicLightScheduler.sectionZ(section));
    }

    /** Lock-free view of the active sources; empty (and free to read) whenever dynamic light is off or nothing emits. */
    public static DynamicLightSnapshot snapshot() {
        return SCHEDULER.snapshot();
    }

    public static int sourceCount() {
        return SCHEDULER.sourceCount();
    }

    public static int pendingSections() {
        return SCHEDULER.pendingSections();
    }

    /** Returns extra block light only; the mixin combines it with vanilla light using max(). */
    public static int lightAt(BlockPos pos) {
        return SCHEDULER.snapshot().lightAt(pos.getX(), pos.getY(), pos.getZ());
    }
}
