package turing;

import java.util.*;
import java.util.function.LongSupplier;
import static turing.Engine.*;

/** Small, reproducible smoke benchmark, not a substitute for JMH. */
public final class EngineBenchmark {
    private EngineBenchmark() {}

    public static void main(String[] args) {
        int transitions = args.length == 0 ? 200_000 : Integer.parseInt(args[0]);
        if (transitions < 1) throw new IllegalArgumentException("Transitions must be positive");
        System.out.printf("Java %s | %s | transitions=%d | 2 warmups, 5 samples%n",
                System.getProperty("java.version"), System.getProperty("os.arch"), transitions);
        var scan = Main.parse(List.of("q0 _ q0 _ R"));
        var write = Main.parse(List.of("q0 _ q0 1 R"));
        sample("blank scan / no undo", () -> run(scan, transitions, 0));
        sample("blank scan / undo journal", () -> run(scan, transitions, Integer.MAX_VALUE));
        sample("write scan / no undo", () -> run(write, transitions, 0));
        var loop = Main.parse(List.of("q0 _ q0 _ R"));
        sample("BFS / moving blank head", () -> {
            var report = Engine.search(loop, "", new SearchOptions(transitions, transitions));
            if (report.expanded() != transitions || report.status() != Status.LIMIT) {
                throw new AssertionError(report);
            }
            return report.expanded();
        });
    }

    private static long run(Definition definition, int transitions, int capacity) {
        var machine = new Machine(definition, "", capacity);
        if (machine.run(transitions) != Status.LIMIT) throw new AssertionError(machine.status());
        return machine.steps();
    }

    private static void sample(String name, LongSupplier workload) {
        for (int i = 0; i < 2; i++) workload.getAsLong();
        long[] samples = new long[5];
        long operations = 0;
        for (int i = 0; i < samples.length; i++) {
            long start = System.nanoTime();
            operations = workload.getAsLong();
            samples[i] = System.nanoTime() - start;
        }
        Arrays.sort(samples);
        double seconds = samples[2] / 1_000_000_000.0;
        System.out.printf(Locale.ROOT, "%-28s %9.3f ms median | %,.0f ops/s%n",
                name, seconds * 1000, operations / seconds);
    }
}
