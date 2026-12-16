import dev.opticore.client.shader.*;
import java.nio.file.*;
import java.util.*;

/** Writes every program exactly as OptiCore would hand it to the compiler: includes expanded, standard macros injected. */
public class DumpPrograms {
    public static void main(String[] args) throws Exception {
        Path pack = Path.of(args[0]), out = Path.of(args[1]);
        Files.createDirectories(out);
        var env = new ShaderStandardMacros.Environment(12001, 460, 460, ShaderStandardMacros.Os.WINDOWS, "NVIDIA Corporation", "NVIDIA GeForce RTX", Set.of());
        List<String> ids = new ArrayList<>(ShaderProgramIndex.inspect(pack, false).paired());
        Collections.sort(ids);
        int written = 0;
        for (String id : ids) {
            var d = ShaderProgramDescriptor.inspect(pack, false, id);
            if (!d.readyForCompiler()) continue;
            String safe = id.replace("/", "__");
            Files.writeString(out.resolve(safe + ".vert"), ShaderStandardMacros.inject(d.vertex().expandedSource(), env).source());
            Files.writeString(out.resolve(safe + ".frag"), ShaderStandardMacros.inject(d.fragment().expandedSource(), env).source());
            written++;
        }
        System.out.println("wrote " + written + " programs (2 stages each)");
    }
}
