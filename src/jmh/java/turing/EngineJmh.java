package turing;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.*;
import static turing.Engine.*;

/** Each invocation is one complete bounded workload; throughput is batches/second. */
@State(Scope.Thread)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
public class EngineJmh {
    @Param({"10000", "100000"})
    public int transitions;
    private CompiledProgram blank;
    private CompiledProgram write;
    private Definition search;

    @Setup(Level.Trial)
    public void setup() {
        blank = CompiledProgram.compile(ProgramParser.parse(List.of("q0 _ q0 _ R")));
        write = CompiledProgram.compile(ProgramParser.parse(List.of("q0 _ q0 1 R")));
        search = write.definition();
    }

    @Benchmark
    public long blankScan() {
        var machine = blank.newMachine("", 0);
        if (machine.run(transitions) != Status.LIMIT) throw new IllegalStateException("Unexpected status");
        return machine.steps();
    }

    @Benchmark
    public long writeScan() {
        var machine = write.newMachine("", 0);
        if (machine.run(transitions) != Status.LIMIT) throw new IllegalStateException("Unexpected status");
        return machine.steps();
    }

    @Benchmark
    public long reversibleScan() {
        var machine = blank.newMachine("", transitions);
        if (machine.run(transitions) != Status.LIMIT) throw new IllegalStateException("Unexpected status");
        return machine.undoDepth();
    }

    @Benchmark
    public long persistentSearch() {
        var report = Engine.search(search, "", new SearchOptions(transitions, transitions + 1));
        if (report.reason() != StopReason.EXPANSION_LIMIT) throw new IllegalStateException("Unexpected reason");
        return report.expanded();
    }
}
