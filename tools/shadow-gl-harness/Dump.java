import dev.opticore.client.shader.*;
import java.util.Scanner;

/** Reads scene parameters, prints the exact matrices OpticCore's Java code would hand to the shader. */
public class Dump {
    public static void main(String[] args) {
        Scanner in = new Scanner(System.in);
        float[] modelView = new float[16], projection = new float[16];
        for (int i = 0; i < 16; i++) modelView[i] = Float.parseFloat(in.next());
        for (int i = 0; i < 16; i++) projection[i] = Float.parseFloat(in.next());
        double px = in.nextDouble(), py = in.nextDouble(), pz = in.nextDouble();
        double lx = in.nextDouble(), ly = in.nextDouble(), lz = in.nextDouble();
        double half = in.nextDouble(), near = in.nextDouble(), far = in.nextDouble();
        int res = in.nextInt();
        ShadowLightDirection dirUnit = ShadowLightDirection.fromSunAngle(Math.acos(ly / Math.sqrt(lx*lx+ly*ly+lz*lz)));
        DirectionalShadowCamera.Camera cam = DirectionalShadowCamera.create(px, py, pz, lx, ly, lz, half, near, far, res);
        float[] shadowProj = cam.projectionMatrix();
        float[] snappedView = DirectionalShadowCamera.viewRelativeTo(cam, near, far, cam.centerX(), cam.centerY(), cam.centerZ());
        float[] playerView = DirectionalShadowCamera.viewRelativeTo(cam, near, far, px, py, pz);
        float[] samplingVp = ShadowCameraMatrices.multiply(shadowProj, playerView);
        print("SNAPPED_CENTER", new double[]{cam.centerX(), cam.centerY(), cam.centerZ()});
        print("SHADOW_PROJ", shadowProj);
        print("SNAPPED_VIEW", snappedView);
        print("ABSOLUTE_VIEW", cam.viewMatrix());
        print("SAMPLING_VP", samplingVp);
        print("VIEW_INVERSE", Matrix4Inverse.invert(modelView));
        print("PROJ_INVERSE", Matrix4Inverse.invert(projection));
        print("SCENE_VP", ShadowCameraMatrices.multiply(projection, modelView));
        print("PARAMS", new double[]{1.0 / res, cam.worldUnitsPerTexel(), far - near});
        // The fragment source exactly as Java ships it.
        System.out.println("FRAGMENT_BEGIN");
        System.out.print(FullscreenCompositeSources.FRAGMENT);
        System.out.println("FRAGMENT_END");
        System.out.println("VERTEX_BEGIN");
        System.out.print(FullscreenCompositeSources.VERTEX);
        System.out.println("VERTEX_END");
    }
    static void print(String name, float[] v) { StringBuilder b = new StringBuilder(name); for (float f : v) b.append(' ').append(Float.toString(f)); System.out.println(b); }
    static void print(String name, double[] v) { StringBuilder b = new StringBuilder(name); for (double f : v) b.append(' ').append(Double.toString(f)); System.out.println(b); }
}
