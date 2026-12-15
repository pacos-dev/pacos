package org.pacos.core.component.plugin.manager.isolation;

import com.sun.management.HotSpotDiagnosticMXBean;

import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class ClassLoaderRetentionDiagnostics {

    private static final String HEAP_DIRECTORY_PROPERTY = "pacos.test.persistenceIsolation.heapDirectory";

    private ClassLoaderRetentionDiagnostics() {
    }

    static Result capture(String experiment, List<WeakReference<ClassLoader>> shared,
                          List<WeakReference<ClassLoader>> isolated) {
        return new Result(experiment, shared.size(), isolated.size(), retainedCycles(shared), retainedCycles(isolated));
    }

    private static List<Integer> retainedCycles(List<WeakReference<ClassLoader>> references) {
        List<Integer> cycles = new ArrayList<>();
        for (int index = 0; index < references.size(); index++) {
            if (!references.get(index).refersTo(null)) {
                cycles.add(index + 1);
            }
        }
        return List.copyOf(cycles);
    }

    static void dumpOnFailure(String experiment) {
        String directory = System.getProperty(HEAP_DIRECTORY_PROPERTY);
        if (directory == null || directory.isBlank()) {
            return;
        }
        try {
            Path outputDirectory = Files.createDirectories(Path.of(directory).toAbsolutePath());
            Path output = outputDirectory.resolve(experiment + "-" + ProcessHandle.current().pid()
                    + "-" + UUID.randomUUID() + ".hprof");
            HotSpotDiagnosticMXBean diagnostic = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
            if (diagnostic == null) {
                System.out.println("HotSpot heap dump is unavailable on this JVM");
                return;
            }
            diagnostic.dumpHeap(output.toString(), true);
            System.out.println("Live heap dump: " + output);
        } catch (Exception failure) {
            System.out.println("Could not write live heap dump: " + failure);
        }
    }

    record Result(String experiment, int sharedTotal, int privateTotal, List<Integer> sharedCycles,
                  List<Integer> privateCycles) {

        String summary() {
            return experiment + ": sharedRetained=" + sharedCycles.size() + "/" + sharedTotal
                    + " cycles=" + sharedCycles + "; privateRetained=" + privateCycles.size() + "/" + privateTotal
                    + " cycles=" + privateCycles;
        }
    }
}
