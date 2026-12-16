import dev.opticore.client.shader.*;
import java.nio.file.*;
import java.util.*;

public class FullSurvey {
    public static void main(String[] args) {
        Path pack = Path.of(args[0]);
        ShaderProgramIndex.Summary index = ShaderProgramIndex.inspect(pack, false);
        List<String> ids = new ArrayList<>(index.paired());
        Collections.sort(ids);
        int ready = 0, notReady = 0;
        Map<String, Integer> reasons = new TreeMap<>();
        List<String> failing = new ArrayList<>();
        for (String id : ids) {
            ShaderProgramDescriptor.Descriptor d = ShaderProgramDescriptor.inspect(pack, false, id);
            if (d.readyForCompiler()) { ready++; continue; }
            notReady++; failing.add(id);
            for (String diag : d.diagnostics()) reasons.merge(diag.replaceAll("\\d+", "N"), 1, Integer::sum);
        }
        System.out.println("programs: " + ids.size() + "  ready: " + ready + "  not ready: " + notReady);
        reasons.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(6)
               .forEach(e -> System.out.println("   " + e.getValue() + " x " + e.getKey()));
        if (!failing.isEmpty()) System.out.println("   failing programs: " + failing.subList(0, Math.min(8, failing.size())));
    }
}
