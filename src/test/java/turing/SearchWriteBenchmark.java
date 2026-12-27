package turing;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import static turing.Engine.*;

/** Isolate a growing-tape BFS workload, using the original two-budget API. */
public final class SearchWriteBenchmark {
    private SearchWriteBenchmark() {}

    public static void main(String[] args) {
        int transitions = args.length == 0 ? 1_500 : Integer.parseInt(args[0]);
        if (transitions < 1 || transitions == Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid transition count");
        var definition = ProgramParser.parse(List.of("q0 _ q0 1 R"));
        System.out.printf("Java %s | %s | transitions=%d | 2 warmups, 5 samples%n",
                System.getProperty("java.version"), System.getProperty("os.arch"), transitions);
        long[] samples = new long[5];
        for (int i = -2; i < samples.length; i++) {
            long start = System.nanoTime();
            var report = Engine.search(definition, "", new SearchOptions(transitions, transitions + 1));
            if (report.expanded() != transitions || report.discovered() != transitions + 1
                    || report.reason() != StopReason.EXPANSION_LIMIT) throw new AssertionError(report);
            if (i >= 0) samples[i] = System.nanoTime() - start;
        }
        Arrays.sort(samples);
        double milliseconds = samples[2] / 1_000_000.0;
        System.out.printf(Locale.ROOT, "%.3f ms median | %,.0f configurations/s%n",
                milliseconds, transitions * 1000.0 / milliseconds);
    }
}
