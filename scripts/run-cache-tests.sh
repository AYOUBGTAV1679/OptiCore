#!/usr/bin/env bash
# Runs Minecraft-independent cache, shader inspection, and render-graph tests with JDK 17+.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=build/cache-test-classes
rm -rf "$OUT"; mkdir -p "$OUT"
javac --release 17 -Xlint:all -Werror -d "$OUT" \
  src/main/java/dev/opticore/cache/*.java src/test/java/dev/opticore/cache/*.java \
  src/main/java/dev/opticore/client/FrameTimeMonitor.java \
  src/main/java/dev/opticore/client/ZoomController.java \
  src/test/java/dev/opticore/client/FrameTimeMonitorSelfTest.java \
  src/test/java/dev/opticore/client/ZoomControllerSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderUniformValidator.java \
  src/test/java/dev/opticore/client/shader/ShaderUniformValidatorSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderPackOptionStore.java \
  src/main/java/dev/opticore/client/shader/ShaderPackSelectionStore.java \
  src/test/java/dev/opticore/client/shader/ShaderPackSelectionStoreSelfTest.java \
  src/test/java/dev/opticore/client/shader/ShaderPackOptionStoreSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderPackArchiveValidator.java \
  src/test/java/dev/opticore/client/shader/ShaderPackArchiveValidatorSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderPropertiesParser.java \
  src/main/java/dev/opticore/client/shader/ShaderOptionParser.java \
  src/main/java/dev/opticore/client/shader/ShaderOptionSliderModel.java \
  src/test/java/dev/opticore/client/shader/ShaderOptionSliderModelSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderOptionSourceProcessor.java \
  src/test/java/dev/opticore/client/shader/ShaderOptionSourceProcessorSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderOptionDiscovery.java \
  src/test/java/dev/opticore/client/shader/ShaderOptionParserSelfTest.java \
  src/test/java/dev/opticore/client/shader/ShaderOptionDiscoverySelfTest.java \
  src/test/java/dev/opticore/client/shader/ShaderPackMetadataSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderPackInventory.java \
  src/test/java/dev/opticore/client/shader/ShaderPackInventorySelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderProgramIndex.java \
  src/main/java/dev/opticore/client/shader/ShaderProgramCacheKey.java \
  src/test/java/dev/opticore/client/shader/ShaderProgramCacheKeySelfTest.java \
  src/test/java/dev/opticore/client/shader/ShaderProgramIndexSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderSourcePreflight.java \
  src/test/java/dev/opticore/client/shader/ShaderSourcePreflightSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderIncludeResolver.java \
  src/test/java/dev/opticore/client/shader/ShaderIncludeResolverSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderGlslInterfaceScanner.java \
  src/test/java/dev/opticore/client/shader/ShaderGlslInterfaceScannerSelfTest.java \
  src/main/java/dev/opticore/client/shader/AtmosphericFogRange.java \
  src/main/java/dev/opticore/client/shader/FullscreenShaderContract.java \
  src/test/java/dev/opticore/client/shader/FullscreenShaderContractSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderStageInterfaceValidator.java \
  src/test/java/dev/opticore/client/shader/ShaderStageInterfaceValidatorSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderProgramDescriptor.java \
  src/test/java/dev/opticore/client/shader/ShaderProgramDescriptorSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderPackCompatibilityReport.java \
  src/test/java/dev/opticore/client/shader/ShaderPackCompatibilityReportSelfTest.java \
  src/main/java/dev/opticore/client/shader/Matrix4Inverse.java \
  src/main/java/dev/opticore/client/shader/Matrix3Normal.java \
  src/main/java/dev/opticore/client/shader/ShadowCameraMatrices.java \
  src/test/java/dev/opticore/client/shader/ShadowCameraMatricesSelfTest.java \
  src/main/java/dev/opticore/client/shader/DirectionalShadowCamera.java \
  src/main/java/dev/opticore/client/shader/ShadowCasterCulling.java \
  src/main/java/dev/opticore/client/shader/ShadowLightDirection.java \
  src/main/java/dev/opticore/client/shader/ShaderConditionals.java \
  src/test/java/dev/opticore/client/shader/ShaderConditionalsSelfTest.java \
  src/test/java/dev/opticore/client/shader/ShaderIncludeConditionalsSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShadowBoxMesh.java \
  src/main/java/dev/opticore/client/shader/ShadowEntityShaders.java \
  src/main/java/dev/opticore/client/shader/ShadowCasterBudget.java \
  src/test/java/dev/opticore/client/shader/ShadowEntityCastersSelfTest.java \
  src/main/java/dev/opticore/client/shader/FullscreenCompositeSources.java \
  src/test/java/dev/opticore/client/shader/FullscreenCompositeSourcesSelfTest.java \
  src/test/java/dev/opticore/client/shader/ShadowSpaceMathSelfTest.java \
  src/test/java/dev/opticore/client/shader/ShadowLightDirectionSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderStandardMacros.java \
  src/test/java/dev/opticore/client/shader/ShaderStandardMacrosSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShadowQualityPlan.java \
  src/main/java/dev/opticore/client/shader/ShadowUniforms.java \
  src/test/java/dev/opticore/client/shader/ShadowFoundationsSelfTest.java \
  src/test/java/dev/opticore/client/shader/DirectionalShadowCameraSelfTest.java \
  src/main/java/dev/opticore/client/shader/DirectionalSunSnapshot.java \
  src/test/java/dev/opticore/client/shader/DirectionalSunSnapshotSelfTest.java \
  src/test/java/dev/opticore/client/shader/Matrix3NormalSelfTest.java \
  src/test/java/dev/opticore/client/shader/Matrix4InverseSelfTest.java \
  src/main/java/dev/opticore/client/shader/SceneUniformSnapshot.java \
  src/main/java/dev/opticore/client/shader/SceneEnvironmentSnapshot.java \
  src/test/java/dev/opticore/client/shader/SceneEnvironmentSnapshotSelfTest.java \
  src/main/java/dev/opticore/client/shader/AtmosphericFogColor.java \
  src/test/java/dev/opticore/client/shader/AtmosphericFogColorSelfTest.java \
  src/main/java/dev/opticore/client/shader/AtmosphericFogRange.java \
  src/main/java/dev/opticore/client/shader/AtmosphericFogProfile.java \
  src/test/java/dev/opticore/client/shader/AtmosphericFogProfileSelfTest.java \
  src/test/java/dev/opticore/client/shader/SceneUniformSnapshotSelfTest.java \
  src/main/java/dev/opticore/client/shader/RenderTargetEvictionPlanner.java \
  src/main/java/dev/opticore/client/shader/ShaderRenderGraph.java \
  src/test/java/dev/opticore/client/shader/RenderTargetEvictionPlannerSelfTest.java \
  src/test/java/dev/opticore/client/shader/ShaderRenderGraphSelfTest.java \
  src/main/java/dev/opticore/client/shader/ShaderRenderGraphExecutor.java \
  src/test/java/dev/opticore/client/shader/ShaderRenderGraphExecutorSelfTest.java \
  src/main/java/dev/opticore/ctm/*.java src/test/java/dev/opticore/ctm/*.java \
  src/main/java/dev/opticore/light/*.java src/test/java/dev/opticore/light/*.java \
  src/main/java/dev/opticore/diagnostics/*.java src/test/java/dev/opticore/diagnostics/*.java \
  src/test/java/dev/opticore/lang/*.java
java -cp "$OUT" dev.opticore.cache.SmartChunkCacheSelfTest
java -cp "$OUT" dev.opticore.cache.ImmutableMeshSnapshotSelfTest
java -cp "$OUT" dev.opticore.client.FrameTimeMonitorSelfTest
java -cp "$OUT" dev.opticore.client.ZoomControllerSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderUniformValidatorSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderPackOptionStoreSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderPackSelectionStoreSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderPackArchiveValidatorSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderPackMetadataSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderOptionParserSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderOptionSliderModelSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderOptionSourceProcessorSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderOptionDiscoverySelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderPackInventorySelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderProgramIndexSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderProgramCacheKeySelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderSourcePreflightSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderIncludeResolverSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderGlslInterfaceScannerSelfTest
java -cp "$OUT" dev.opticore.client.shader.FullscreenShaderContractSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderStageInterfaceValidatorSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderProgramDescriptorSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderPackCompatibilityReportSelfTest
java -cp "$OUT" dev.opticore.client.shader.Matrix4InverseSelfTest
java -cp "$OUT" dev.opticore.client.shader.Matrix3NormalSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShadowCameraMatricesSelfTest
java -cp "$OUT" dev.opticore.client.shader.DirectionalShadowCameraSelfTest
java -cp "$OUT" dev.opticore.client.shader.DirectionalSunSnapshotSelfTest
java -cp "$OUT" dev.opticore.client.shader.SceneUniformSnapshotSelfTest
java -cp "$OUT" dev.opticore.client.shader.SceneEnvironmentSnapshotSelfTest
java -cp "$OUT" dev.opticore.client.shader.AtmosphericFogColorSelfTest
java -cp "$OUT" dev.opticore.client.shader.AtmosphericFogProfileSelfTest
java -cp "$OUT" dev.opticore.client.shader.RenderTargetEvictionPlannerSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderRenderGraphSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderRenderGraphExecutorSelfTest
java -cp "$OUT" dev.opticore.ctm.ConnectedTextureSelfTest
java -cp "$OUT" dev.opticore.light.DynamicLightSchedulerSelfTest
java -cp "$OUT" dev.opticore.light.DynamicLightSnapshotSelfTest
java -cp "$OUT" dev.opticore.light.DynamicLightBlendSelfTest
java -cp "$OUT" dev.opticore.ctm.CtmPropertiesSelfTest
java -cp "$OUT" dev.opticore.ctm.CtmRuleCatalogSelfTest
java -cp "$OUT" dev.opticore.ctm.CtmTileLayoutSelfTest
java -cp "$OUT" dev.opticore.ctm.CtmUvRemapperSelfTest
java -cp "$OUT" dev.opticore.ctm.CtmRuleCompilerSelfTest
java -cp "$OUT" dev.opticore.ctm.CtmFaceTileResolverSelfTest
java -cp "$OUT" dev.opticore.ctm.CtmMethodsSelfTest
java -cp "$OUT" dev.opticore.ctm.GroupIdsSelfTest
java -cp "$OUT" dev.opticore.ctm.CtmQuadUvSelfTest
java -cp "$OUT" dev.opticore.diagnostics.DiagnosticsSelfTest
java -cp "$OUT" dev.opticore.lang.LangConsistencySelfTest
java -cp "$OUT" dev.opticore.cache.RebuildRedundancySelfTest
java -cp "$OUT" dev.opticore.client.shader.ShadowFoundationsSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShadowLightDirectionSelfTest
java -cp "$OUT" dev.opticore.client.shader.FullscreenCompositeSourcesSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShadowSpaceMathSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderStandardMacrosSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShadowEntityCastersSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderConditionalsSelfTest
java -cp "$OUT" dev.opticore.client.shader.ShaderIncludeConditionalsSelfTest
