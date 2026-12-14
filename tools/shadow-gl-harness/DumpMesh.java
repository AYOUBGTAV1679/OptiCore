import dev.opticore.client.shader.*;
import java.util.Scanner;

/** Prints the entity-caster box mesh and shader sources exactly as OptiCore's Java code produces them. */
public class DumpMesh {
    public static void main(String[] args) {
        Scanner in = new Scanner(System.in);
        double[] v = new double[9];
        for (int i = 0; i < 9; i++) v[i] = in.nextDouble();   // min xyz, max xyz, centre xyz
        float[] out = new float[ShadowBoxMesh.FLOATS_PER_BOX];
        ShadowBoxMesh.appendBox(out, 0, v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8]);
        StringBuilder b = new StringBuilder("MESH");
        for (float f : out) b.append(' ').append(Float.toString(f));
        System.out.println(b);
        System.out.println("VERTEX_BEGIN"); System.out.print(ShadowEntityShaders.VERTEX); System.out.println("VERTEX_END");
        System.out.println("FRAGMENT_BEGIN"); System.out.print(ShadowEntityShaders.FRAGMENT); System.out.println("FRAGMENT_END");
    }
}
