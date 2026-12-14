package dev.opticore.client.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Entities and block entities as shadow casters, drawn into the depth map right after the terrain, inside the same
 * {@link ShadowPass}. <b>They are approximated by their bounding boxes</b>: a pig casts a box, a chest casts its block.
 * Using the real entity models would need Minecraft's entity render pipeline and materials inside a depth-only pass,
 * which cannot be checked here, so it is deliberately not attempted.
 *
 * <p>Boxes are collected per frame (interpolated with the partial tick so they move smoothly), culled against the shadow
 * volume with {@link ShadowCasterCulling}, limited to the nearest few hundred, written as {@link ShadowBoxMesh}
 * triangles relative to the shadow centre and drawn with a tiny position-only program. GL state that this class
 * touches (program, vertex array, array buffer) is restored. Three consecutive failures switch it off until the
 * resources are released (world change, resource reload or toggling shadows).</p>
 */
final class ShadowEntityPass {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_ENTITY_BOXES = 256;
    private static final int MAX_BLOCK_ENTITY_BOXES = 128;
    private static final int MAX_BOXES = MAX_ENTITY_BOXES + MAX_BLOCK_ENTITY_BOXES;
    private static final int MAX_FAILURES = 3;

    private static final float[] MESH = new float[MAX_BOXES * ShadowBoxMesh.FLOATS_PER_BOX];
    private static FloatBuffer upload;
    private static GlShaderProgram program;
    private static int vao;
    private static int vbo;
    private static int failures;
    private static boolean disabled;

    private ShadowEntityPass() {}

    /** Draws the casters and returns how many boxes were drawn (0 when none, or when the pass is switched off). */
    static int draw(ClientLevel level, Vec3 cameraPosition, DirectionalShadowCamera.Camera camera,
                    ShadowQualityPlan.Plan plan, float partialTick, float[] lightViewProjection) {
        if (disabled) return 0;
        try {
            int boxes = collect(level, cameraPosition, camera, plan, partialTick);
            if (boxes > 0) render(boxes, lightViewProjection);
            failures = 0;
            return boxes;
        } catch (RuntimeException failure) {
            failures++;
            LOGGER.warn("[OptiCore] Entity shadow casters failed ({}/{}): {}", failures, MAX_FAILURES, failure.toString());
            if (failures >= MAX_FAILURES) {
                disabled = true;
                LOGGER.warn("[OptiCore] Entity shadows disabled until the shadow resources are released.");
            }
            return 0;
        }
    }

    private static int collect(ClientLevel level, Vec3 cameraPosition, DirectionalShadowCamera.Camera camera,
                               ShadowQualityPlan.Plan plan, float partialTick) {
        double half = plan.halfExtent(), near = plan.near(), far = plan.far();

        List<double[]> entityBoxes = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity.isRemoved() || entity.isInvisible() || entity.isSpectator()) continue;
            double shiftX = Mth.lerp(partialTick, entity.xOld, entity.getX()) - entity.getX();
            double shiftY = Mth.lerp(partialTick, entity.yOld, entity.getY()) - entity.getY();
            double shiftZ = Mth.lerp(partialTick, entity.zOld, entity.getZ()) - entity.getZ();
            AABB box = entity.getBoundingBox().move(shiftX, shiftY, shiftZ);
            if (box.getXsize() < 0.1 && box.getYsize() < 0.1 && box.getZsize() < 0.1) continue; // specks cast nothing visible
            addIfVisible(entityBoxes, camera, half, near, far, cameraPosition,
                    box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        }

        List<double[]> blockEntityBoxes = new ArrayList<>();
        var dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        int radius = (int) Math.ceil(half / 16.0) + 1;
        int centerChunkX = Mth.floor(cameraPosition.x) >> 4;
        int centerChunkZ = Mth.floor(cameraPosition.z) >> 4;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(centerChunkX + dx, centerChunkZ + dz);
                if (chunk == null) continue;
                for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
                    BlockEntity blockEntity = entry.getValue();
                    // Only block entities drawn by their own renderer (chests, signs, beds, banners, heads...): everything
                    // else is already part of the terrain mesh and casts through it.
                    if (blockEntity.isRemoved() || dispatcher.getRenderer(blockEntity) == null) continue;
                    BlockPos pos = entry.getKey();
                    addIfVisible(blockEntityBoxes, camera, half, near, far, cameraPosition,
                            pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0, pos.getY() + 1.0, pos.getZ() + 1.0);
                }
            }
        }

        int floats = 0;
        floats = writeNearest(entityBoxes, MAX_ENTITY_BOXES, camera, floats);
        floats = writeNearest(blockEntityBoxes, MAX_BLOCK_ENTITY_BOXES, camera, floats);
        return floats / ShadowBoxMesh.FLOATS_PER_BOX;
    }

    /** Each entry is {minX, minY, minZ, maxX, maxY, maxZ, distanceSquaredToTheCamera}. */
    private static void addIfVisible(List<double[]> into, DirectionalShadowCamera.Camera camera, double half, double near,
                                     double far, Vec3 cameraPosition, double minX, double minY, double minZ,
                                     double maxX, double maxY, double maxZ) {
        if (!ShadowCasterCulling.mayCastShadow(camera, half, near, far, minX, minY, minZ, maxX, maxY, maxZ)) return;
        double dx = (minX + maxX) * 0.5 - cameraPosition.x;
        double dy = (minY + maxY) * 0.5 - cameraPosition.y;
        double dz = (minZ + maxZ) * 0.5 - cameraPosition.z;
        into.add(new double[] {minX, minY, minZ, maxX, maxY, maxZ, dx * dx + dy * dy + dz * dz});
    }

    private static int writeNearest(List<double[]> boxes, int limit, DirectionalShadowCamera.Camera camera, int floats) {
        double[] distances = new double[boxes.size()];
        for (int i = 0; i < distances.length; i++) distances[i] = boxes.get(i)[6];
        for (int index : ShadowCasterBudget.nearest(distances, limit)) {
            double[] b = boxes.get(index);
            floats = ShadowBoxMesh.appendBox(MESH, floats, b[0], b[1], b[2], b[3], b[4], b[5],
                    camera.centerX(), camera.centerY(), camera.centerZ());
        }
        return floats;
    }

    private static void render(int boxCount, float[] lightViewProjection) {
        RenderSystem.assertOnRenderThread();
        ensureInitialized();
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        try {
            program.use();
            FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
            matrix.put(lightViewProjection).flip();
            program.setUniformMatrix4("uShadowViewProjection", matrix);
            GL30.glBindVertexArray(vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            int floats = boxCount * ShadowBoxMesh.FLOATS_PER_BOX;
            upload.clear();
            upload.put(MESH, 0, floats).flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, upload, GL15.GL_STREAM_DRAW);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, boxCount * ShadowBoxMesh.TRIANGLES_PER_BOX * 3);
        } finally {
            GL30.glBindVertexArray(previousVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousBuffer);
            GL20.glUseProgram(previousProgram);
        }
    }

    private static void ensureInitialized() {
        if (program != null && !program.isClosed() && vao != 0) return;
        release();
        GlShaderProgram compiled = GlShaderProgram.compileAndLink("OptiCore entity shadow casters",
                ShadowEntityShaders.VERTEX, ShadowEntityShaders.FRAGMENT);
        int position = GL20.glGetAttribLocation(compiled.id(), "Position");
        if (position < 0) {
            compiled.close();
            throw new IllegalStateException("Entity shadow shader has no Position attribute");
        }
        int previousVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int createdVao = GL30.glGenVertexArrays();
        int createdVbo = GL15.glGenBuffers();
        try {
            GL30.glBindVertexArray(createdVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, createdVbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) MESH.length * Float.BYTES, GL15.GL_STREAM_DRAW);
            GL20.glEnableVertexAttribArray(position);
            GL20.glVertexAttribPointer(position, 3, GL11.GL_FLOAT, false, 3 * Float.BYTES, 0L);
        } finally {
            GL30.glBindVertexArray(previousVao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, previousBuffer);
        }
        upload = BufferUtils.createFloatBuffer(MESH.length);
        program = compiled;
        vao = createdVao;
        vbo = createdVbo;
    }

    /** Frees the GL objects and re-arms the pass. Render thread only. */
    static void release() {
        if (program != null) {
            program.close();
            program = null;
        }
        if (vao != 0) {
            GL30.glDeleteVertexArrays(vao);
            vao = 0;
        }
        if (vbo != 0) {
            GL15.glDeleteBuffers(vbo);
            vbo = 0;
        }
        upload = null;
        failures = 0;
        disabled = false;
    }
}
