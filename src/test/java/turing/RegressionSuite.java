package turing;

import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static turing.Engine.*;

/**
 * Dependency-free executable regressions; also invoked by JUnit during Maven verify.
 * Every check throws AssertionError even when Java assertions are disabled.
 */
public final class RegressionSuite {
    private RegressionSuite() {}
    private static int checks;

    public static void main(String[] args) throws IOException {
        runAll();
        System.out.println("Regression suite passed: " + checks + " checks");
    }

    public static void runAll() throws IOException {
        checks = 0;
        binaryIncrementAndRollback();
        palindromes();
        multiTape();
        convergence();
        cyclesAndBudgets();
        exactConfigurationEquality();
        persistentTapeProperties();
        writeHeavySearchAndTransitionBudgets();
        witnessAndRollback();
        journalAndResumption();
        boundedExecution();
        parsingAndAnalysis();
        sparseTape();
        cli();
    }

    private static Definition example(String file) throws IOException {
        return Main.parse(Files.readAllLines(Path.of("examples", file + ".tm")));
    }

    private static Definition program(String... lines) { return Main.parse(List.of(lines)); }

    private static void eq(Object expected, Object actual) {
        checks++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private static void check(boolean condition, String description) {
        checks++;
        if (!condition) throw new AssertionError(description);
    }

    private static void error(Class<? extends Throwable> type, String message, Runnable action) {
        checks++;
        try {
            action.run();
        } catch (Throwable exception) {
            if (type.isInstance(exception) && (message == null || exception.getMessage().contains(message))) return;
            throw new AssertionError("Unexpected exception", exception);
        }
        throw new AssertionError("Expected " + type.getSimpleName());
    }

    private static void binaryIncrementAndRollback() throws IOException {
        var definition = example("increment");
        var random = new Random(1729);
        for (int i = 0; i < 256; i++) {
            var number = new BigInteger(1 + random.nextInt(384), random);
            String input = number.toString(2);
            var machine = new Machine(definition, input);
            eq(Status.ACCEPTED, machine.run(800));
            eq(number.add(BigInteger.ONE).toString(2), machine.tape(0).contents());
            while (machine.undo()) {}
            eq(input, machine.tape(0).contents());
            eq(0L, machine.steps());
            eq(0L, machine.tape(0).head());
            eq(Status.RUNNING, machine.status());
        }
        // Leading blank cells and an empty input work as ordinary tape symbols.
        var empty = new Machine(definition, "");
        eq(Status.ACCEPTED, empty.run(5));
        eq("1", empty.tape(0).contents());
    }

    private static void palindromes() throws IOException {
        var definition = example("palindrome");
        for (int length = 0; length <= 9; length++) {
            for (int value = 0; value < (1 << length); value++) {
                String bits = length == 0 ? "" : Integer.toBinaryString(value | (1 << length)).substring(1);
                boolean palindrome = bits.contentEquals(new StringBuilder(bits).reverse());
                eq(palindrome ? Status.ACCEPTED : Status.REJECTED,
                        new Machine(definition, bits, 0).run(200));
            }
        }
    }

    private static void multiTape() throws IOException {
        var machine = new Machine(example("copy"), "101100");
        eq(Status.ACCEPTED, machine.run(7));
        eq("101100", machine.tape(0).contents());
        eq("101100", machine.tape(1).contents());
        while (machine.undo()) {}
        eq("101100", machine.tape(0).contents());
        eq("", machine.tape(1).contents());
        eq(0L, machine.tape(1).head());
        // Every matching symbol is read before any tape is mutated.
        var simultaneous = new Machine(program("tapes 2", "q0 1_ accept _1 LR"), "1");
        eq(Status.ACCEPTED, simultaneous.step(0));
        var trace = simultaneous.lastTransition().orElseThrow();
        eq(List.of('1', '_'), trace.read());
        eq(List.of(-1L, 1L), trace.headsAfter());
        check(simultaneous.undo(), "Undo multi-tape transition");
        eq("1", simultaneous.tape(0).contents());
        eq("", simultaneous.tape(1).contents());
    }

    private static void convergence() throws IOException {
        var result = Engine.search(example("convergence"), "", new SearchOptions(20, 20));
        eq(Status.REJECTED, result.status());
        eq(StopReason.EXHAUSTED, result.reason());
        eq(5L, result.expanded());
        eq(5, result.discovered());
        var duplicates = Engine.search(program("q0 _ reject _ S", "q0 _ reject _ S"),
                "", new SearchOptions(10, 10));
        eq(StopReason.EXHAUSTED, duplicates.reason());
        eq(2, duplicates.discovered());

        // Random forward-only graphs must never be reported as cyclic.
        var random = new Random(99);
        for (int iteration = 0; iteration < 150; iteration++) {
            var lines = new ArrayList<String>();
            for (int i = 0; i < 12; i++) {
                for (int edge = 0; edge < 3; edge++) {
                    int target = i + 1 + random.nextInt(12 - i);
                    lines.add("q" + i + " _ " + (target == 12 ? "reject" : "q" + target) + " _ S");
                }
            }
            eq(StopReason.EXHAUSTED,
                    Engine.search(Main.parse(lines), "", new SearchOptions(30, 30)).reason());
        }
    }

    private static void cyclesAndBudgets() throws IOException {
        var self = Engine.search(example("loop"), "", new SearchOptions(10, 10));
        eq(Status.LIMIT, self.status());
        eq(StopReason.REACHABLE_CYCLE, self.reason());
        eq(1L, self.expanded());
        var cycle = program("q0 _ a _ S", "a _ b _ S", "b _ a _ S", "a _ reject _ S");
        eq(StopReason.REACHABLE_CYCLE, Engine.search(cycle, "", new SearchOptions(20, 20)).reason());
        var unbounded = program("q0 _ q0 _ R");
        var expansion = Engine.search(unbounded, "", new SearchOptions(7, 20));
        eq(StopReason.EXPANSION_LIMIT, expansion.reason());
        eq(7L, expansion.expanded());
        eq(8, expansion.discovered());
        var discovery = Engine.search(unbounded, "", new SearchOptions(100, 3));
        eq(StopReason.DISCOVERY_LIMIT, discovery.reason());
        eq(3, discovery.discovered());
        eq(3L, discovery.expanded());
        eq(StopReason.EXHAUSTED, Engine.search(program("q0 1 accept 1 S"),
                "", new SearchOptions(1, 1)).reason());
        error(IllegalArgumentException.class, "positive", () -> new SearchOptions(0, 1));
    }

    private static void exactConfigurationEquality() {
        // Same state and symbols, but different heads, must remain distinct.
        var differentHead = program("q0 _ q0 _ R");
        eq(4, Engine.search(differentHead, "", new SearchOptions(3, 10)).discovered());
        // Same head and state, but different cell contents, must remain distinct.
        var differentSymbols = program("q0 _ branch A S", "q0 _ branch B S",
                "branch A reject A S", "branch B accept B S");
        var accepted = Engine.search(differentSymbols, "", new SearchOptions(10, 10));
        eq(Status.ACCEPTED, accepted.status());
        eq("B", accepted.witness().tape(0).contents());
        eq(List.of(1, 0), accepted.path());
        // Map hash collisions cannot merge different content.
        var collision = program("q0 _ a A R", "q0 _ b C R",
                "a _ merge C L", "b _ merge A L", "merge C accept C S", "merge A reject A S");
        eq(Status.ACCEPTED, Engine.search(collision, "", new SearchOptions(20, 20)).status());
    }

    private static void persistentTapeProperties() {
        var random = new Random(2137);
        var actual = PersistentCells.EMPTY;
        var expected = new TreeMap<Long, Character>();
        var snapshots = new ArrayList<PersistentCells>();
        var originals = new ArrayList<Map<Long, Character>>();
        for (int i = 0; i < 8_000; i++) {
            long address = switch (i % 9) {
                case 0 -> Long.MIN_VALUE;
                case 1 -> Long.MAX_VALUE;
                case 2 -> random.nextLong();
                default -> random.nextInt(401) - 200;
            };
            char symbol = "_ABC".charAt(random.nextInt(4));
            var before = actual;
            char previous = expected.getOrDefault(address, BLANK);
            actual = actual.write(address, symbol);
            if (symbol == BLANK) expected.remove(address);
            else expected.put(address, symbol);
            eq(previous, before.read(address));
            eq(symbol, actual.read(address));
            eq(expected.size(), actual.size());
            eq(expected.hashCode(), actual.hashCode());
            if (symbol == previous) check(before == actual, "No-op must share its root");
            if (i % 100 == 0) {
                snapshots.add(actual);
                originals.add(Map.copyOf(expected));
            }
        }
        for (int i = 0; i < snapshots.size(); i++) {
            var snapshot = snapshots.get(i);
            var reversed = new TreeMap<Long, Character>(Comparator.reverseOrder());
            reversed.putAll(originals.get(i));
            var rebuilt = PersistentCells.EMPTY;
            for (var entry : reversed.entrySet()) {
                eq(entry.getValue(), snapshot.read(entry.getKey()));
                rebuilt = rebuilt.write(entry.getKey(), entry.getValue());
            }
            eq(snapshot, rebuilt);
            eq(rebuilt, snapshot);
            eq(snapshot.hashCode(), rebuilt.hashCode());
        }
        var collisionA = PersistentCells.EMPTY.write(0, 'A').write(1, 'C');
        var collisionB = PersistentCells.EMPTY.write(0, 'C').write(1, 'A');
        eq(collisionA.hashCode(), collisionB.hashCode());
        check(!collisionA.equals(collisionB), "Hash equality is not tape equality");
        var ascending = PersistentCells.EMPTY;
        for (long i = -2_000; i <= 2_000; i++) ascending = ascending.write(i, '1');
        eq(4_001, ascending.size());
        for (long i = 2_000; i >= -2_000; i--) ascending = ascending.write(i, BLANK);
        check(ascending == PersistentCells.EMPTY, "Removing every cell returns empty tape");
    }

    private static void writeHeavySearchAndTransitionBudgets() {
        var growth = program("q0 _ q0 1 R");
        var report = Engine.search(growth, "", new SearchOptions(20_000, 20_001, 20_001));
        eq(Status.LIMIT, report.status());
        eq(StopReason.EXPANSION_LIMIT, report.reason());
        eq(20_000L, report.transitionsExamined());
        eq(20_001, report.discovered());

        // Every attempted alternative counts, even if it converges or is discarded.
        var duplicates = program("q0 _ reject _ S", "q0 _ reject _ S", "q0 _ reject _ S");
        var limited = Engine.search(duplicates, "", new SearchOptions(10, 10, 2));
        eq(StopReason.TRANSITION_LIMIT, limited.reason());
        eq(2L, limited.transitionsExamined());
        eq(2, limited.discovered());
        eq(1L, limited.expanded());
        eq(1, limited.peakFrontier());
        var exact = Engine.search(duplicates, "", new SearchOptions(10, 10, 3));
        eq(StopReason.EXHAUSTED, exact.reason());
        eq(3L, exact.transitionsExamined());
        var discarded = Engine.search(duplicates, "", new SearchOptions(10, 1, 2));
        eq(StopReason.TRANSITION_LIMIT, discarded.reason());
        eq(2L, discarded.transitionsExamined());
        eq(1, discarded.discovered());
        var accepting = Engine.search(program("q0 _ accept A S"), "",
                new SearchOptions(2, 2, 1));
        eq(Status.ACCEPTED, accepting.status());
        eq(List.of(0), accepting.path());
        eq(1L, accepting.transitionsExamined());
        var noRule = Engine.search(program("q0 1 accept 1 S"), "", new SearchOptions(1, 1, 1));
        eq(0L, noRule.transitionsExamined());
        eq(StopReason.EXHAUSTED, noRule.reason());
        error(IllegalArgumentException.class, "positive", () -> new SearchOptions(1, 1, 0));
        eq(Long.MAX_VALUE, new SearchOptions(10, 10).maxTransitions());

        // Two branches write identical nonblank cells in different orders;
        // exact configuration merging still works.
        var convergence = program("q0 _ a A R", "q0 _ b _ R",
                "a _ c B R", "c _ join C L", "b _ d B L",
                "d _ e A R", "e B f B R", "f _ join C L", "join B reject B S");
        var converged = Engine.search(convergence, "", new SearchOptions(20, 20, 20));
        eq(StopReason.EXHAUSTED, converged.reason());
        eq(9, converged.discovered());
        eq(9L, converged.transitionsExamined());

        // Branches have independent contents even with multiple tapes and negative heads.
        var multi = program("tapes 2", "q0 1_ left A_ LL", "q0 1_ right BB LR",
                "left __ reject __ SS", "right __ accept CD SS");
        var witness = Engine.search(multi, "1", new SearchOptions(8, 8, 8));
        eq(Status.ACCEPTED, witness.status());
        eq(List.of(1, 0), witness.path());
        eq("CB", witness.witness().tape(0).contents());
        eq("BD", witness.witness().tape(1).contents());
        eq(-1L, witness.witness().tape(0).head());
        eq(1L, witness.witness().tape(1).head());
        check(witness.witness().undo(), "The persistent-search witness is reversible");
        eq("B", witness.witness().tape(0).contents());
        eq("B", witness.witness().tape(1).contents());
    }

    private static void witnessAndRollback() throws IOException {
        var result = Engine.search(example("branching"), "", new SearchOptions(10, 10));
        eq(StopReason.ACCEPTING_PATH, result.reason());
        eq(List.of(1, 0), result.path());
        var witness = result.witness();
        eq("AB", witness.tape(0).contents());
        eq(2L, witness.steps());
        check(witness.undo(), "Witness step 2 is reversible");
        eq("A", witness.tape(0).contents());
        check(witness.undo(), "Witness step 1 is reversible");
        eq("", witness.tape(0).contents());
        eq(0L, witness.steps());
        var shorter = program("q0 _ a _ S", "q0 _ accept B S", "a _ accept A S");
        eq(List.of(1), Engine.search(shorter, "", new SearchOptions(10, 10)).path());
    }

    private static void journalAndResumption() {
        var definition = program("q0 _ q0 1 R");
        var bounded = new Machine(definition, "", 2);
        eq(Status.LIMIT, bounded.run(5));
        eq(Status.RUNNING, bounded.status());
        eq(2, bounded.undoDepth());
        check(bounded.undo(), "First retained entry");
        check(bounded.undo(), "Second retained entry");
        check(!bounded.undo(), "Old entries are evicted");
        eq(3L, bounded.steps());
        eq("111", bounded.tape(0).contents());
        eq(Status.LIMIT, bounded.run(2));
        eq("11111", bounded.tape(0).contents());
        var noJournal = new Machine(definition, "", 0);
        eq(Status.LIMIT, noJournal.run(100_000));
        eq(0, noJournal.undoDepth());
        eq(100_000, noJournal.tape(0).nonBlankCells());
        check(!noJournal.undo(), "Zero capacity disables journal");
        var undefined = new Machine(program("q0 1 accept 1 S"), "");
        eq(Status.UNDEFINED, undefined.step(0));
        eq(0L, undefined.steps());
        check(undefined.undo(), "Recover undefined state");
        eq(Status.RUNNING, undefined.status());
        var nondeterministic = new Machine(program("q0 _ accept 1 R", "q0 _ reject 0 L"), "");
        error(IllegalStateException.class, "search", () -> nondeterministic.run(1));
        eq(0L, nondeterministic.steps());
        error(IndexOutOfBoundsException.class, null, () -> nondeterministic.step(4));
        eq("", nondeterministic.tape(0).contents());
    }

    private static void boundedExecution() {
        var definition = program("q0 _ q0 1 R");
        var machine = new Machine(definition, "", 3);
        var limited = machine.runBounded(new RunOptions(10, 3));
        eq(Status.LIMIT, limited.status());
        eq(RunStopReason.CELL_LIMIT, limited.reason());
        eq(3L, limited.executed());
        eq(3L, limited.nonBlankCells());
        eq(3, machine.undoDepth());
        eq(Status.RUNNING, machine.status());
        var saved = machine.checkpoint();
        eq(0L, machine.runBounded(new RunOptions(10, 3)).executed());
        eq(saved, machine.checkpoint());
        eq(3, machine.undoDepth());
        var resumed = machine.runBounded(new RunOptions(2, 5));
        eq(RunStopReason.TRANSITION_LIMIT, resumed.reason());
        eq(2L, resumed.executed());
        eq(5L, resumed.nonBlankCells());
        eq("11111", machine.tape(0).contents());
        check(machine.undo(), "Bounded transition is reversible");
        eq(4L, machine.steps());

        var tooLarge = new Machine(definition, "11", 0);
        eq(RunStopReason.CELL_LIMIT, tooLarge.runBounded(new RunOptions(100, 1)).reason());
        eq(0L, tooLarge.steps());
        var transfer = new Machine(program("tapes 2", "q0 1_ accept _1 LS"), "1");
        eq(Status.ACCEPTED, transfer.runBounded(new RunOptions(1, 1)).status());
        eq("", transfer.tape(0).contents());
        eq("1", transfer.tape(1).contents());
        var blocked = new Machine(program("tapes 2", "q0 __ accept AB RS"), "");
        var before = blocked.checkpoint();
        eq(RunStopReason.CELL_LIMIT, blocked.runBounded(new RunOptions(1, 1)).reason());
        eq(before, blocked.checkpoint());
        eq(0, blocked.undoDepth());
        eq(Status.ACCEPTED, blocked.runBounded(new RunOptions(1, 2)).status());
        eq(0L, blocked.runBounded(new RunOptions(0, 0)).executed());
        var noRule = new Machine(program("q0 1 accept 1 S"), "");
        eq(Status.UNDEFINED, noRule.runBounded(new RunOptions(1, 0)).status());
        eq(0L, noRule.steps());
        error(IllegalArgumentException.class, "negative", () -> new RunOptions(1, -1));
    }

    private static void parsingAndAnalysis() {
        eq(2, program("\uFEFF# comment", "q0 1_ accept 11 SS", "tapes 2").tapes());
        error(IllegalArgumentException.class, "Line 2: read requires 2", () -> program("tapes 2", "q0 1 accept 11 RR"));
        error(IllegalArgumentException.class, "Line 1: Invalid movement", () -> program("q0 _ accept _ X"));
        error(IllegalArgumentException.class, "Line 2: Repeated", () -> program("tapes 1", "tapes 2"));
        error(IllegalArgumentException.class, "Line 1: Tape count", () -> program("tapes 0"));
        error(IllegalArgumentException.class, "distinct", () -> program("start accept"));
        var report = ProgramAnalysis.analyze(program("q0 _ dead _ S", "q0 _ dead _ S",
                "accept _ hidden _ S", "unused _ reject _ S"));
        eq(false, report.acceptStructurallyReachable());
        eq(List.of("dead", "hidden"), report.statesWithoutRules());
        eq(List.of("accept"), report.terminalRules());
        eq(1L, report.duplicateRules());
        eq(1, report.branchingKeys());
        check(report.unreachableStates().contains("unused"), "Unreachable state diagnosis");
    }

    private static void sparseTape() {
        var tape = new Tape();
        tape.write('A');
        tape.move(Move.L);
        tape.write('B');
        eq("_BA_", tape.window(-2, 4));
        eq("BA", tape.contents());
        var copy = tape.copy();
        copy.write(BLANK);
        eq("A", copy.contents());
        eq("BA", tape.contents());
        eq("", tape.window(Long.MAX_VALUE, 0));
        eq("_", tape.window(Long.MAX_VALUE, 1));
        error(ArithmeticException.class, null, () -> tape.window(Long.MAX_VALUE, 2));
        error(IllegalArgumentException.class, "window", () -> tape.window(0, 1_000_001));
        error(UnsupportedOperationException.class, null, () -> tape.cells().clear());
    }

    private static void cli() {
        var stdout = new ByteArrayOutputStream();
        var stderr = new ByteArrayOutputStream();
        try (var out = new PrintStream(stdout, true, StandardCharsets.UTF_8);
             var err = new PrintStream(stderr, true, StandardCharsets.UTF_8)) {
            eq(0, Main.execute(new String[]{"examples/increment.tm", "1011", "100", "trace"}, out, err));
            check(stdout.toString(StandardCharsets.UTF_8).contains("ACCEPTED steps=8 state=accept"), "CLI result");
            eq(0, Main.execute(new String[]{"examples/loop.tm", "", "10", "search", "4"}, out, err));
            check(stdout.toString(StandardCharsets.UTF_8).contains("REACHABLE_CYCLE"), "CLI search diagnostics");
            eq(0, Main.execute(new String[]{"examples/branching.tm", "", "10", "search", "10", "1"}, out, err));
            check(stdout.toString(StandardCharsets.UTF_8).contains("reason=TRANSITION_LIMIT transitions=1"),
                    "CLI transition budget");
            eq(0, Main.execute(new String[]{"examples/increment.tm", "1011", "100", "bounded", "2"}, out, err));
            check(stdout.toString(StandardCharsets.UTF_8).contains("reason=CELL_LIMIT cells=4"), "CLI cell budget");
            eq(0, Main.execute(new String[]{"analyze", "examples/increment.tm"}, out, err));
            check(stdout.toString(StandardCharsets.UTF_8).contains("acceptStructurallyReachable=true"), "CLI analysis");
            eq(2, Main.execute(new String[]{"examples/increment.tm", "1", "-1"}, out, err));
            check(stderr.toString(StandardCharsets.UTF_8).contains("Limit must not be negative"), "CLI validation");
        }
    }
}
