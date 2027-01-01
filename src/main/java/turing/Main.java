package turing;

import java.io.PrintStream;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static turing.Engine.*;

/** Dependency-free command-line interface; the original positional syntax is preserved. */
public final class Main {
    private Main() {}

    public static Definition parse(List<String> lines) { return ProgramParser.parse(lines); }

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("lab")) {
            try { WebLab.launch(); } catch (IOException e) { System.err.println(e); System.exit(2); }
            return;
        }
        if (args.length == 1 && args[0].equals("gui")) {
            if (java.awt.GraphicsEnvironment.isHeadless()) {
                System.err.println("Desktop display is unavailable. Use menu or --help.");
                System.exit(2);
            }
            DesktopLab.launch();
            return;
        }
        if (args.length == 1 && args[0].equals("menu")) {
            ConsoleLab.run(System.in, System.out, System.err);
            return;
        }
        int code = execute(args, System.out, System.err);
        if (code != 0) System.exit(code);
    }

    public static int execute(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 0 || args[0].equals("--help") || args[0].equals("-h")) {
            usage(out);
            return 0;
        }
        try {
            if (args[0].equals("analyze")) {
                if (args.length != 2) throw new IllegalArgumentException("analyze requires one machine file");
                var definition = parse(Files.readAllLines(Path.of(args[1])));
                var report = ProgramAnalysis.analyze(definition);
                out.printf("tapes=%d states=%d keys=%d rules=%d branchingKeys=%d%n",
                        definition.tapes(), report.states(), report.transitionKeys(), report.rules(), report.branchingKeys());
                out.println("symbolsUsed=" + report.alphabet());
                out.println(definition.sigma() == null ? "alphabet=legacy" :
                        "sigma=" + definition.sigma() + " gamma=" + definition.gamma());
                out.println("acceptStructurallyReachable=" + report.acceptStructurallyReachable());
                out.println("unreachableStates=" + report.unreachableStates());
                out.println("statesWithoutRules=" + report.statesWithoutRules());
                out.println("terminalRules=" + report.terminalRules());
                out.println("duplicateRules=" + report.duplicateRules());
                return 0;
            }
            if (args[0].equals("checkpoint")) {
                if (args.length != 5) throw new IllegalArgumentException("checkpoint requires machine, input, budget and output");
                Path machineFile = Path.of(args[1]);
                Path output = Path.of(args[4]);
                checkCheckpointDestination(machineFile, output);
                var definition = parse(Files.readAllLines(machineFile));
                var machine = new Machine(definition, args[2], 0);
                var result = machine.run(Long.parseLong(args[3]));
                CheckpointIO.save(output, machine.checkpoint());
                out.printf("%s steps=%d checkpoint=%s%n", result, machine.steps(), output);
                return 0;
            }
            if (args[0].equals("resume")) {
                if (args.length < 4 || args.length > 5)
                    throw new IllegalArgumentException("resume requires machine, checkpoint, budget and optional output");
                Path machineFile = Path.of(args[1]);
                var definition = parse(Files.readAllLines(machineFile));
                var machine = Machine.resume(CheckpointIO.load(Path.of(args[2]), definition), 0);
                var result = machine.run(Long.parseLong(args[3]));
                if (args.length == 5) {
                    Path output = Path.of(args[4]);
                    checkCheckpointDestination(machineFile, output);
                    CheckpointIO.save(output, machine.checkpoint());
                }
                out.printf("%s steps=%d state=%s%n", result, machine.steps(), machine.state());
                printTapes(machine, definition.tapes(), out);
                return 0;
            }
            if (args[0].equals("compare-increment")) {
                if (args.length != 4) throw new IllegalArgumentException("compare-increment requires machine, binary input and budget");
                var definition = parse(Files.readAllLines(Path.of(args[1])));
                var report = ModelComparison.increment(definition, args[2], Long.parseLong(args[3]));
                out.printf("Turing status=%s transitions=%d output=%s%n",
                        report.turingStatus(), report.turingSteps(), report.turingOutput());
                out.printf("Stored-program status=%s instructions=%d output=%d%n",
                        report.storedStatus(), report.instructions(), report.storedOutput());
                out.printf("expected=%d verdict=%s%n", report.expected(), report.verdict());
                if (report.verdict() == ModelComparison.Verdict.INCONCLUSIVE) return 3;
                return report.equivalent() ? 0 : 1;
            }
            if (args[0].equals("vm")) {
                if (args.length < 2 || args.length > 4)
                    throw new IllegalArgumentException("vm requires an assembly file and optional budget and memory words");
                long[] image = StoredProgramAssembler.assemble(Files.readAllLines(Path.of(args[1])));
                long budget = args.length >= 3 ? Long.parseLong(args[2]) : 10_000;
                int words = args.length == 4 ? Integer.parseInt(args[3]) : image.length;
                var vm = new StoredProgramMachine(image, words);
                var report = vm.run(budget);
                out.printf("%s instructions=%d pc=%d accumulator=%d%n",
                        report.status(), report.totalExecuted(), report.pc(), report.accumulator());
                if (report.fault() != null) err.println("VM fault: " + report.fault());
                return report.status() == StoredProgramMachine.Status.FAULT ? 2 : 0;
            }
            if (args.length < 2 || args.length > 7) throw new IllegalArgumentException("Invalid argument count");
            var definition = parse(Files.readAllLines(Path.of(args[0])));
            long limit = args.length > 2 ? Long.parseLong(args[2]) : 10_000;
            if (limit < 0) throw new IllegalArgumentException("Limit must not be negative");
            String mode = args.length > 3 ? args[3] : "run";
            switch (mode) {
                case "search", "parallel-search" -> {
                    if (mode.equals("search") && args.length > 6) throw new IllegalArgumentException("Workers require parallel-search");
                    int expandedLimit = Math.toIntExact(limit);
                    int discoveredLimit = args.length >= 5 ? Integer.parseInt(args[4])
                            : (int) Math.min(Integer.MAX_VALUE, Math.max(1_024L, 4L * expandedLimit));
                    long transitionLimit = args.length >= 6 ? Long.parseLong(args[5])
                            : Math.max(1_024L, 64L * expandedLimit);
                    var options = new SearchOptions(expandedLimit, discoveredLimit, transitionLimit);
                    var report = mode.equals("parallel-search")
                            ? Engine.searchParallel(definition, args[1], options, args.length == 7
                                ? Integer.parseInt(args[6]) : Math.min(8, Runtime.getRuntime().availableProcessors()))
                            : Engine.search(definition, args[1], options);
                    out.printf("%s expanded=%d discovered=%d frontier=%d reason=%s transitions=%d%n",
                            report.status(), report.expanded(), report.discovered(),
                            report.peakFrontier(), report.reason(), report.transitionsExamined());
                    if (report.witness() != null) {
                        out.println("path=" + report.path());
                        printTapes(report.witness(), definition.tapes(), out);
                    }
                }
                case "bounded" -> {
                    if (args.length != 5) throw new IllegalArgumentException("bounded requires a cell limit");
                    var machine = new Machine(definition, args[1], 0);
                    var report = machine.runBounded(new RunOptions(limit, Long.parseLong(args[4])));
                    out.printf("%s steps=%d state=%s reason=%s cells=%d%n", report.status(),
                            machine.steps(), machine.state(), report.reason(), report.nonBlankCells());
                    printTapes(machine, definition.tapes(), out);
                }
                case "run", "trace" -> {
                    if (args.length > 4) throw new IllegalArgumentException("Extra limits require search or bounded mode");
                    // CLI does not expose undo and therefore need not retain a journal.
                    var machine = new Machine(definition, args[1], 0);
                    Status result = mode.equals("trace") ? trace(machine, limit, out) : machine.run(limit);
                    out.printf("%s steps=%d state=%s%n", result, machine.steps(), machine.state());
                    printTapes(machine, definition.tapes(), out);
                }
                default -> throw new IllegalArgumentException("Unknown mode: " + mode);
            }
            return 0;
        } catch (IOException | IllegalArgumentException | IllegalStateException | ArithmeticException e) {
            err.println("Error: " + e.getMessage());
            return 2;
        }
    }

    private static void checkCheckpointDestination(Path machineFile, Path output) throws IOException {
        if (machineFile.toAbsolutePath().normalize().equals(output.toAbsolutePath().normalize())
                || (Files.exists(output) && Files.isSameFile(machineFile, output)))
            throw new IllegalArgumentException("Checkpoint must not overwrite the machine definition");
    }

    private static Status trace(Machine machine, long limit, PrintStream out) {
        for (long i = 0; i < limit && machine.status() == Status.RUNNING; i++) {
            if (machine.choices().size() > 1) throw new IllegalStateException("Use search for nondeterminism");
            machine.step(0);
            machine.lastTransition().ifPresent(t -> out.printf(
                    "%d %s -> %s | read=%s write=%s moves=%s | heads=%s -> %s%n",
                    t.step(), t.from(), t.to(), t.read(), t.write(), t.moves(),
                    t.headsBefore(), t.headsAfter()));
        }
        return machine.status() == Status.RUNNING ? Status.LIMIT : machine.status();
    }

    private static void printTapes(Machine machine, int count, PrintStream out) {
        for (int i = 0; i < count; i++) {
            var tape = machine.tape(i);
            String content;
            try { content = tape.contents(); }
            catch (IllegalStateException e) {
                // A sparse tape may span far more than we should allocate for display.
                long start = Math.max(Long.MIN_VALUE + 32, tape.head()) - 32;
                start = Math.min(start, Long.MAX_VALUE - 64);
                content = "[window @" + start + "] " + tape.window(start, 65);
            }
            out.printf("tape %d: %s head=%d%n", i, content, tape.head());
        }
    }

    private static void usage(PrintStream out) {
        out.println("""
                Usage:
                  java -jar engine.jar lab
                  java -jar engine.jar gui
                  java -jar engine.jar menu
                  java -jar engine.jar machine.tm input [limit] [run|trace|search] [maxDiscovered] [maxTransitions]
                  java -jar engine.jar machine.tm input limit bounded maxNonBlankCells
                  java -jar engine.jar machine.tm input limit parallel-search maxDiscovered maxTransitions workers
                  java -jar engine.jar checkpoint machine.tm input limit output.tmcp
                  java -jar engine.jar resume machine.tm input.tmcp limit [output.tmcp]
                  java -jar engine.jar compare-increment machine.tm binaryInput limit
                  java -jar engine.jar vm program.vm [limit] [memoryWords]
                  java -jar engine.jar analyze machine.tm
                Use "" for empty input; default limit: 10000.
                Search limits count expanded configurations, discovered configurations and attempted rules.
                """);
    }
}
