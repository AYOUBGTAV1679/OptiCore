#!/usr/bin/env python3
"""Static safety checks for OptiCore's client-only Mixin registration."""
import json
from pathlib import Path

root = Path(__file__).resolve().parents[1]
config_path = root / "src/main/resources/opticore.mixins.json"
config = json.loads(config_path.read_text(encoding="utf-8"))

assert config.get("required") is False, "Mixin config must remain non-global/optional"
assert config.get("package") == "dev.opticore.mixin", "Unexpected Mixin package"
assert config.get("mixins") == [], "No common/server Mixin should be registered"
client_mixins = config.get("client")
expected_client_mixins = {
    "LevelRendererDiagnosticsMixin",
    "ChunkCompileResultsAccessor",
    "RebuildTaskRegionAccessor",
    "ChunkRebuildCaptureMixin",
    "RenderChunkRegionAccessor",
}
assert isinstance(client_mixins, list), "Client Mixin list is missing"
assert len(client_mixins) == len(set(client_mixins)), "Duplicate client Mixin registration"
assert expected_client_mixins.issubset(set(client_mixins)), (
    "Required diagnostics and chunk-capture Mixins must be registered"
)
assert "RebuildTaskOuterAccessor" not in client_mixins, (
    "Do not depend on a compiler-generated enclosing-instance field"
)

mixin_path = root / "src/main/java/dev/opticore/mixin/LevelRendererDiagnosticsMixin.java"
source = mixin_path.read_text(encoding="utf-8")
expected_descriptor = (
    "renderChunkLayer(Lnet/minecraft/client/renderer/RenderType;"
    "Lcom/mojang/blaze3d/vertex/PoseStack;DDDLorg/joml/Matrix4f;)V"
)
assert expected_descriptor in source, "Renderer Mixin descriptor changed"
assert 'at = @At("HEAD")' in source, "Diagnostic injection point changed"
assert "require = 1" in source, "Injection must fail loudly if the target is missing"
assert "OPTICORE$CHUNK_LAYER_ENTRIES.incrementAndGet()" in source, (
    "Diagnostic counter missing"
)
assert "renderChunkLayer" in source and "VertexBuffer" not in source, (
    "Diagnostic hook must not start manipulating GPU buffers"
)

capture_path = root / "src/main/java/dev/opticore/mixin/ChunkRebuildCaptureMixin.java"
capture_source = capture_path.read_text(encoding="utf-8")
compile_descriptor = (
    "compile(FFFLnet/minecraft/client/renderer/ChunkBufferBuilderPack;)"
    "Lnet/minecraft/client/renderer/chunk/ChunkRenderDispatcher$RenderChunk$RebuildTask$CompileResults;"
)
assert compile_descriptor in capture_source, "Chunk compile capture descriptor changed"
assert 'at = @At("RETURN")' in capture_source, "Chunk capture must run after compile returns"
assert "ChunkMeshCapture.observeCompilation" in capture_source, "Chunk capture bridge missing"
assert all(alias in capture_source for alias in ('"chunks"', '"f_112905_"', '"a"')), (
    "Chunk-grid lookup must try the supported 1.20.1 mapping aliases"
)
assert "field.setAccessible(true)" in capture_source and "return null" in capture_source, (
    "Chunk-grid reflection must fail closed when no mapping alias resolves"
)
assert "opticore$readChunkGrid(region)" in capture_source and "target.getOrigin()" in capture_source, (
    "Capture must resolve a candidate RenderChunk origin and fail closed when unavailable"
)
assert "origin.getY() >> 4" in capture_source, (
    "Capture must preserve the target vertical section coordinate"
)
accessor_path = root / "src/main/java/dev/opticore/mixin/RenderChunkRegionAccessor.java"
accessor_source = accessor_path.read_text(encoding="utf-8")
for mapped_field in ("level", "centerX", "centerZ"):
    assert f'@Accessor("{mapped_field}")' in accessor_source, (
        f"RenderChunkRegion accessor must target mapped field {mapped_field}"
    )

assert "opticore$getCenterX()" in capture_source and "opticore$getCenterZ()" in capture_source, (
    "Capture must validate the selected RenderChunk against the region center coordinates"
)
assert "chunkX != regionAccessor.opticore$getCenterX()" in capture_source and (
    "chunkZ != regionAccessor.opticore$getCenterZ()" in capture_source
), "Capture must skip uncertain center-cell attribution"

# Diagnostic observation must never populate the reusable mesh cache until
# target-section identity and real dependency fingerprints are available.
capture_bridge_path = root / "src/main/java/dev/opticore/client/ChunkMeshCapture.java"
capture_bridge = capture_bridge_path.read_text(encoding="utf-8")
observe_start = capture_bridge.index("public static void observeCompilation(")
observe_end = capture_bridge.index("public static long observedBufferCount()", observe_start)
observe_body = capture_bridge[observe_start:observe_end]
assert "captureAndStore(" not in observe_body and "storeMesh(" not in observe_body, (
    "Diagnostic buffer observation must not enable cache insertion"
)
assert "ChunkRenderCache.storeMesh(" in capture_bridge, (
    "The explicit future storage bridge should remain separately testable"
)

print("Mixin config checks: OK (client-only registration, diagnostics, chunk compile capture)")

dyn_source = (root / "src/main/java/dev/opticore/mixin/LevelRendererDynamicLightMixin.java").read_text(encoding="utf-8")
assert "LevelRendererDynamicLightMixin" in client_mixins, "Dynamic-light Mixin must be registered as client-only"
for descriptor in (
    "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
    "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I",
):
    assert descriptor in dyn_source, f"Dynamic-light Mixin must hook {descriptor}"
assert dyn_source.count("require = 0") == 2 and "require = 1" not in dyn_source, (
    "Dynamic-light injectors must stay optional so a missing target cannot stop the game"
)
assert dyn_source.index("snapshot.isEmpty()") < dyn_source.index("snapshot.lightAt("), (
    "Dynamic-light hot path must return before doing any work when no source is active"
)
assert "OptiCoreConfig" not in dyn_source and "Minecraft.getInstance()" not in dyn_source, (
    "Dynamic-light hot path must not read config or the Minecraft singleton per light sample"
)
assert "(packed & ~0xF0)" in dyn_source and "dynamicBlock <= vanillaBlock" in dyn_source, (
    "Dynamic light may only raise the block-light nibble"
)
controller = (root / "src/main/java/dev/opticore/client/DynamicLightController.java").read_text(encoding="utf-8")
assert "<< 4, false)" not in controller and "setSectionDirty(sx << 4" not in controller, (
    "setSectionDirty takes section coordinates; never scale them back to block coordinates"
)
entity_source = (root / "src/main/java/dev/opticore/mixin/EntityRendererDynamicLightMixin.java").read_text(encoding="utf-8")
assert "EntityRendererDynamicLightMixin" in client_mixins, "Entity dynamic-light Mixin must be registered as client-only"
assert "getBlockLightLevel(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/BlockPos;)I" in entity_source, (
    "Entity dynamic-light Mixin must hook EntityRenderer.getBlockLightLevel"
)
assert entity_source.count("require = 0") == 1 and "require = 1" not in entity_source, (
    "Entity dynamic-light injector must stay optional"
)
assert entity_source.index("snapshot.isEmpty()") < entity_source.index("snapshot.lightAt("), (
    "Entity dynamic-light hot path must return before doing any work when no source is active"
)
assert "OptiCoreConfig" not in entity_source and "Minecraft.getInstance()" not in entity_source, (
    "Entity dynamic-light hot path must not read config or the Minecraft singleton"
)
assert "dynamicBlock <= vanillaBlock" in entity_source and "DynamicLightBlend.blockLightLevel" in entity_source, (
    "Entity dynamic light may only raise block light"
)
print("Dynamic-light Mixin and controller checks: OK")
