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
        adaptivePages();
        compiledDifferential();
        parallelDeterminism();
        checkpointFiles();
        storedProgramModel();
        labSession();
        bidirectionalLab();
        formalAlphabets();
    }

    private static void formalAlphabets() throws IOException {
        var def = example("increment");
        eq(Set.of('0','1'), def.sigma());
        eq(Set.of('0','1','_'), def.gamma());
        eq(Set.of("q0","carry","accept","reject"), def.states());
        error(IllegalArgumentException.class, "Input outside", () -> new Machine(def, "1_0", 0));
        error(IllegalArgumentException.class, "Input outside", () ->
                Engine.search(def, "a", new SearchOptions(10,10,20)));
        error(IllegalArgumentException.class, "Declare both", () -> program("sigma 01","q0 0 accept 0 S"));
        error(IllegalArgumentException.class, "Require Σ", () -> program("sigma 01","gamma 0_","q0 0 accept 0 S"));
        error(IllegalArgumentException.class, "Read outside", () -> program("sigma 01","gamma 01_","q0 X accept 0 S"));
        error(IllegalArgumentException.class, "Write outside", () -> program("sigma 01","gamma 01_","q0 0 accept X S"));
        error(IllegalArgumentException.class, "Require Σ", () -> program("sigma 0_","gamma 01_","q0 0 accept 0 S"));
        eq(ModelComparison.Verdict.INCONCLUSIVE, ModelComparison.increment(def, "1011", 4).verdict());
        eq(ModelComparison.Verdict.EQUIVALENT, ModelComparison.increment(def, "1011", 8).verdict());
        var wrong = program("q0 1 accept 1 S");
        eq(ModelComparison.Verdict.DIFFERENT, ModelComparison.increment(wrong,"1",20).verdict());
        String copy = WebLab.compute("trace", "10\n101\n\n" + Files.readString(Path.of("examples/copy.tm")));
        eq("{\"trace\":[[0,1,1],[0,2,2],[0,3,3],[0,3,3]],\"status\":\"ACCEPTED\"}", copy);
        check(WebLab.compute("cpu", "4\n1011\n\n"+Files.readString(Path.of("examples/increment.tm"))).contains("INCONCLUSIVE"), "incomplete comparison");
        check(WebLab.compute("trace", "100000\n\n\nq0 _ q0 1 R").contains("[0,100000]"), "extended web budget");
    }

    private static void bidirectionalLab() {
        for (String direction : List.of("L", "R")) {
            int sign = direction.equals("L") ? -1 : 1;
            String rule = "q0 _ q0 1 " + direction;
            var machine = new Machine(program(rule), "", 5000);
            for (int i = 0; i < 5000; i++) machine.step(0);
            eq(sign * 5000L, machine.tape(0).head());
            eq(5000, machine.tape(0).nonBlankCells());
            eq('_', machine.tape(0).read());
            for (int i = 0; i < 5000; i++) machine.undo();
            eq(0L, machine.tape(0).head());
            eq("", machine.tape(0).contents());
            String trace = WebLab.compute("trace", "5000\n\n\n" + rule);
            check(trace.contains("[0," + sign * 5000 + "]"), "unclamped web head");
            check(trace.contains("LIMIT"), "a budget is not rejection");
        }
        String fork = "10\n\n1\nq0 _ q0 _ S\nq0 _ accept 1 S";
        check(WebLab.compute("trace", fork).contains("ACCEPTED"), "selected alternative");
        check(WebLab.compute("search", fork).contains("ACCEPTING_PATH"), "web BFS");
        check(WebLab.compute("trace", "2\n0\n\nq0 1 accept 1 S").contains("UNDEFINED"), "missing rule");
    }

    private static void labSession() throws IOException {
        var lab = new LabSession(example("increment"), "1011", 8);
        eq("RUNNING", lab.status());
        eq(0L, lab.tape(0).head());
        eq(15, lab.tape(0).symbols().length());
        for (int i = 0; i < 8; i++) check(lab.step(0), "lab step");
        eq("ACCEPTED", lab.status());
        eq("1100", lab.machine.tape(0).contents());
        check(!lab.step(0), "no step after halt");
        check(lab.machine.undo(), "lab undo");
        eq("1000", lab.machine.tape(0).contents());
        check(lab.canStep(), "undo resumes");
        var capped = new LabSession(example("increment"), "1011", 1);
        capped.step(0);
        eq("LIMIT (budget)", capped.status());
        check(!capped.step(0), "budget stops debugger");
        var copy = new LabSession(example("copy"), "101", 10);
        copy.step(0);
        eq(1, copy.tape(1).occupied());
        var branch = new LabSession(example("branching"), "", 100);
        eq(2, branch.machine.choices().size());
        var report = branch.search();
        eq(Status.ACCEPTED, report.status());
        eq(0L, branch.machine.steps());
        branch.step(1);
        eq("work", branch.machine.state());
        var console = new ByteArrayOutputStream();
        ConsoleLab.run(new ByteArrayInputStream("1\n\n0\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(console), new PrintStream(console));
        check(console.toString(StandardCharsets.UTF_8).contains("ACCEPTED steps=8"), "console menu increment");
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

    private static void adaptivePages() {
        var cells = new PagedCells();
        for (int i = 0; i < 65; i++) cells.write(i, 'A');
        eq(65, cells.size());
        eq(1L, cells.densePages());
        var copy = cells.copy();
        for (int i = 0; i < 33; i++) cells.write(i, BLANK);
        eq(32, cells.size());
        eq(0L, cells.densePages());
        eq(65, copy.size());
        eq('A', copy.read(0));
        for (int i = 33; i < 65; i++) cells.write(i, BLANK);
        eq(0, cells.pageCount());

        var random = new Random(551);
        var reference = new TreeMap<Long, Character>();
        for (int i = 0; i < 20_000; i++) {
            long address = switch (i % 6) {
                case 0 -> Long.MIN_VALUE + random.nextInt(300);
                case 1 -> Long.MAX_VALUE - random.nextInt(300);
                case 2 -> random.nextLong();
                default -> random.nextInt(1024) - 512;
            };
            char symbol = "_AB\u0000".charAt(random.nextInt(4));
            cells.write(address, symbol);
            if (symbol == BLANK) reference.remove(address);
            else reference.put(address, symbol);
            eq(reference.size(), cells.size());
            eq(reference.getOrDefault(address, BLANK), cells.read(address));
            if (i % 1000 == 0) {
                eq(reference, cells.snapshot());
                if (!reference.isEmpty()) {
                    eq(reference.firstKey(), cells.firstAddress());
                    eq(reference.lastKey(), cells.lastAddress());
                }
                long start = i % 2000 == 0 ? Long.MIN_VALUE : -270;
                char[] rendered = new char[320];
                Arrays.fill(rendered, BLANK);
                cells.render(start, start + 319, rendered);
                for (int j = 0; j < rendered.length; j++)
                    eq(reference.getOrDefault(start + j, BLANK), rendered[j]);
            }
        }
        eq(reference, cells.snapshot());
        var extreme = new Checkpoint(program("q0 _ accept _ S"), "q0", 0, Status.RUNNING,
                List.of(new TapeSnapshot(Long.MAX_VALUE, Map.of(Long.MIN_VALUE, 'L', Long.MAX_VALUE, 'R'))));
        var tape = Machine.resume(extreme, 0).tape(0);
        eq("L_", tape.window(Long.MIN_VALUE, 2));
        eq("_R", tape.window(Long.MAX_VALUE - 1, 2));
        error(IllegalStateException.class, "rendering", tape::contents);
        var two = program("tapes 2", "q0 __ accept AB RR");
        var original = new Checkpoint(two, "q0", 0, Status.RUNNING,
                List.of(new TapeSnapshot(0, Map.of()), new TapeSnapshot(Long.MAX_VALUE, Map.of())));
        var blocked = Machine.resume(original, 5);
        error(ArithmeticException.class, null, () -> blocked.step(0));
        eq(original, blocked.checkpoint());
        eq(0, blocked.undoDepth());
    }

    private static void compiledDifferential() {
        var collision = program("tapes 2", "q0 AZ accept XY SS", "q0 B; reject XY SS");
        var compiled = CompiledProgram.compile(collision);
        eq(Arrays.hashCode(new char[]{'A', 'Z'}), Arrays.hashCode(new char[]{'B', ';'}));
        eq("accept", compiled.lookup(compiled.stateId("q0"), new char[]{'A','Z'}).rules().getFirst().next());
        eq("reject", compiled.lookup(compiled.stateId("q0"), new char[]{'B',';'}).rules().getFirst().next());
        eq(List.of(), compiled.lookup(compiled.stateId("q0"), new char[]{'A','A'}).rules());

        var random = new Random(7718);
        String[] states = {"q0", "q1", "q2", "accept", "reject"};
        char[] alphabet = {'_', 'A', 'B'};
        for (int trial = 0; trial < 100; trial++) {
            var rules = new HashMap<Key, List<Rule>>();
            for (int state = 0; state < 3; state++) {
                for (char x : alphabet) for (char y : alphabet) {
                    if (random.nextInt(10) == 0) continue;
                    int target = random.nextInt(12);
                    String next = states[target < 9 ? target % 3 : (target == 11 ? 4 : 3)];
                    rules.put(new Key(states[state], List.of(x, y)), List.of(new Rule(next,
                            List.of(alphabet[random.nextInt(3)], alphabet[random.nextInt(3)]),
                            List.of(Move.values()[random.nextInt(3)], Move.values()[random.nextInt(3)]))));
                }
            }
            var definition = new Definition(2, "q0", "accept", "reject", rules);
            var program = CompiledProgram.compile(definition);
            var machine = program.newMachine("ABBA", 100);
            var other = program.newMachine("B", 0);
            var reference = List.of(new HashMap<Long, Character>(), new HashMap<Long, Character>());
            for (int i = 0; i < 4; i++) reference.getFirst().put((long) i, "ABBA".charAt(i));
            long[] heads = new long[2];
            String state = "q0";
            Status status = Status.RUNNING;
            long executed = 0;
            for (int iteration = 0; iteration < 80 && status == Status.RUNNING; iteration++) {
                var read = List.of(reference.get(0).getOrDefault(heads[0], BLANK),
                        reference.get(1).getOrDefault(heads[1], BLANK));
                var choices = definition.rules().getOrDefault(new Key(state, read), List.of());
                eq(choices, machine.choices());
                if (choices.isEmpty()) status = Status.UNDEFINED;
                else {
                    var rule = choices.getFirst();
                    for (int i = 0; i < 2; i++) {
                        char symbol = rule.write().get(i);
                        if (symbol == BLANK) reference.get(i).remove(heads[i]);
                        else reference.get(i).put(heads[i], symbol);
                        heads[i] += switch (rule.moves().get(i)) { case L -> -1; case R -> 1; case S -> 0; };
                    }
                    state = rule.next();
                    status = definition.statusOf(state);
                    executed++;
                }
                eq(status, machine.step(0));
                eq(executed, machine.steps());
                eq(state, machine.state());
                for (int i = 0; i < 2; i++) {
                    eq(heads[i], machine.tape(i).head());
                    eq(reference.get(i), machine.tape(i).cells());
                }
            }
            eq("B", other.tape(0).contents());
            while (machine.undo()) {}
            eq("ABBA", machine.tape(0).contents());
            eq(0L, machine.steps());
        }
    }

    private static void parallelDeterminism() {
        var random = new Random(848);
        for (int trial = 0; trial < 40; trial++) {
            var lines = new ArrayList<String>();
            for (int i = 0; i < 5; i++) {
                for (int edge = 0; edge < 8; edge++) {
                    int destination = random.nextInt(7);
                    String target = destination == 5 ? "reject" : destination == 6 ? "accept" : "q" + destination;
                    lines.add("q" + i + " _ " + target + " _ S");
                }
            }
            var definition = Main.parse(lines);
            var options = new SearchOptions(1 + random.nextInt(10), 1 + random.nextInt(10), 1 + random.nextInt(50));
            var sequential = Engine.search(definition, "", options);
            var parallel = Engine.searchParallel(definition, "", options, 4);
            eq(sequential.status(), parallel.status());
            eq(sequential.reason(), parallel.reason());
            eq(sequential.expanded(), parallel.expanded());
            eq(sequential.discovered(), parallel.discovered());
            eq(sequential.peakFrontier(), parallel.peakFrontier());
            eq(sequential.transitionsExamined(), parallel.transitionsExamined());
            eq(sequential.path(), parallel.path());
            eq(sequential.witness() == null ? null : sequential.witness().checkpoint(),
                    parallel.witness() == null ? null : parallel.witness().checkpoint());
        }
        var two = program("tapes 2", "q0 1_ a AB LR", "q0 1_ b CD RL",
                "a __ reject __ SS", "b __ accept EF SS");
        var p = Engine.searchParallel(two, "1", new SearchOptions(10, 10, 10), 2);
        eq(Status.ACCEPTED, p.status());
        eq(List.of(1, 0), p.path());
        eq("CE", p.witness().tape(0).contents());
        eq("FD", p.witness().tape(1).contents());
        error(IllegalArgumentException.class, "Workers", () -> Engine.searchParallel(two, "1", new SearchOptions(10, 10), 0));
    }

    @FunctionalInterface private interface IOAction { void run() throws IOException; }
    private static void ioError(String message, IOAction action) {
        checks++;
        try { action.run(); }
        catch (IOException e) {
            if (e.getMessage() != null && e.getMessage().contains(message)) return;
            throw new AssertionError("Unexpected IO error", e);
        }
        throw new AssertionError("Expected IO error: " + message);
    }

    private static void checkpointFiles() throws IOException {
        var directory = Files.createTempDirectory("turing-test-");
        var path = directory.resolve("saved.tmcp");
        var damaged = directory.resolve("damaged.tmcp");
        try {
            var definition = example("copy");
            var machine = new Machine(definition, "1011", 8);
            machine.run(2);
            var checkpoint = machine.checkpoint();
            CheckpointIO.save(path, checkpoint);
            eq(checkpoint, CheckpointIO.load(path, definition));
            var resumed = Machine.resume(CheckpointIO.load(path, definition), 0);
            eq(Status.ACCEPTED, resumed.run(100));
            eq(Status.ACCEPTED, machine.run(100));
            eq(machine.checkpoint(), resumed.checkpoint());
            eq(0, resumed.undoDepth());
            CheckpointIO.save(path, resumed.checkpoint());
            eq(Status.ACCEPTED, CheckpointIO.load(path, definition).status());
            byte[] bytes = Files.readAllBytes(path);
            byte[] changed = bytes.clone();
            changed[20] ^= 1;
            Files.write(damaged, changed);
            ioError("checksum", () -> CheckpointIO.load(damaged, definition));
            Files.write(damaged, Arrays.copyOf(bytes, 10));
            ioError("Truncated", () -> CheckpointIO.load(damaged, definition));
            ioError("different machine", () -> CheckpointIO.load(path, program("q0 _ accept _ S")));
            ioError("cell count", () -> CheckpointIO.load(path, definition, new CheckpointIO.Limits(100_000, 1)));
            ioError("byte limit", () -> CheckpointIO.load(path, definition, new CheckpointIO.Limits(128, 100)));
            // Rule map insertion order must not change the definition fingerprint.
            var original = program("q0 1 accept 1 S", "q0 _ reject _ S");
            var reordered = program("q0 _ reject _ S", "q0 1 accept 1 S");
            check(Arrays.equals(CheckpointIO.fingerprint(original), CheckpointIO.fingerprint(reordered)), "Stable fingerprint");
            var branchA = program("q0 _ reject _ S", "q0 _ accept 1 S");
            var branchB = program("q0 _ accept 1 S", "q0 _ reject _ S");
            check(!Arrays.equals(CheckpointIO.fingerprint(branchA), CheckpointIO.fingerprint(branchB)), "Alternative order is significant");
            var extreme = new Checkpoint(original, "q0", 3, Status.RUNNING,
                    List.of(new TapeSnapshot(Long.MIN_VALUE, Map.of(Long.MIN_VALUE, '\u0000', Long.MAX_VALUE, 'Z'))));
            CheckpointIO.save(path, extreme);
            eq(extreme, CheckpointIO.load(path, original));
            // Invalid version with a valid checksum exercises format validation.
            byte[] invalid = Files.readAllBytes(path);
            invalid[7] = 2;
            try {
                var digest = java.security.MessageDigest.getInstance("SHA-256");
                digest.update(invalid, 0, invalid.length - 32);
                System.arraycopy(digest.digest(), 0, invalid, invalid.length - 32, 32);
            } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
            Files.write(damaged, invalid);
            ioError("version", () -> CheckpointIO.load(damaged, original));
        } finally {
            Files.deleteIfExists(path);
            Files.deleteIfExists(damaged);
            Files.deleteIfExists(directory);
        }
    }

    private static void storedProgramModel() throws IOException {
        var vm = new StoredProgramMachine(StoredProgramAssembler.assemble(
                Files.readAllLines(Path.of("examples/increment.vm"))), 8);
        eq(StoredProgramMachine.Status.LIMIT, vm.run(2).status());
        eq(42L, vm.accumulator());
        eq(StoredProgramMachine.Status.HALTED, vm.run(2).status());
        eq(42L, vm.word(4));
        eq(4L, vm.steps());
        var loop = new StoredProgramMachine(StoredProgramAssembler.assemble(List.of("loop: JMP loop")), 1);
        eq(StoredProgramMachine.Status.LIMIT, loop.run(5).status());
        eq(5L, loop.steps());
        eq(0, loop.pc());
        var modify = new StoredProgramMachine(StoredProgramAssembler.assemble(
                List.of("LOAD haltWord", "STORE patch", "JMP patch", "patch: LDI 42", "haltWord: .word 0")), 5);
        eq(StoredProgramMachine.Status.HALTED, modify.run(10).status());
        eq(0L, modify.word(3));
        eq(4L, modify.steps());
        var divide = new StoredProgramMachine(StoredProgramAssembler.assemble(
                List.of("LDI 7", "DIV zero", "HALT", "zero: .word 0")), 4);
        divide.step();
        var before = divide.memory();
        eq(StoredProgramMachine.Status.FAULT, divide.step());
        eq(7L, divide.accumulator());
        eq(1, divide.pc());
        eq(1L, divide.steps());
        check(Arrays.equals(before, divide.memory()), "Fault is atomic");
        var overflow = new StoredProgramMachine(StoredProgramAssembler.assemble(
                List.of("LOAD max", "ADD one", "HALT", "max: .word 9223372036854775807", "one: .word 1")), 5);
        eq(StoredProgramMachine.Status.FAULT, overflow.run(10).status());
        eq(Long.MAX_VALUE, overflow.accumulator());
        eq(1L, overflow.steps());
        var jump = new StoredProgramMachine(StoredProgramAssembler.assemble(List.of("JMP 99")), 1);
        eq(StoredProgramMachine.Status.FAULT, jump.step());
        eq(0L, jump.steps());
        error(IllegalArgumentException.class, "Duplicate", () -> StoredProgramAssembler.assemble(List.of("a: HALT", "a: HALT")));
        error(IllegalArgumentException.class, "Unknown label", () -> StoredProgramAssembler.assemble(List.of("JMP nowhere")));
        var arithmetic = new StoredProgramMachine(StoredProgramAssembler.assemble(List.of(
                "LDI 2", "MUL three", "SUB one", "MOD three", "SUB two", "JZ zero",
                "LDI -1", "JNEG fail", "zero: LDI 7", "HALT", "fail: LDI -9", "HALT",
                "three: .word 3", "one: .word 1", "two: .word 2")), 15);
        eq(StoredProgramMachine.Status.HALTED, arithmetic.run(30).status());
        eq(7L, arithmetic.accumulator());
        var negative = new StoredProgramMachine(StoredProgramAssembler.assemble(
                List.of("LDI -1", "JNEG target", "LDI 9", "target: HALT")), 4);
        eq(StoredProgramMachine.Status.HALTED, negative.run(10).status());
        eq(-1L, negative.accumulator());
        eq(3L, negative.steps());
        var illegal = new StoredProgramMachine(new long[]{-1L}, 1);
        eq(StoredProgramMachine.Status.FAULT, illegal.step());
        eq(0L, illegal.steps());
        var fallthrough = new StoredProgramMachine(StoredProgramAssembler.assemble(List.of("LDI 1")), 1);
        eq(StoredProgramMachine.Status.RUNNING, fallthrough.step());
        eq(StoredProgramMachine.Status.FAULT, fallthrough.step());
        eq(1L, fallthrough.steps());
        long min = -(1L << 55), max = (1L << 55) - 1;
        for (var opcode : StoredProgramMachine.Opcode.values()) {
            for (long operand : new long[]{min, -1, 0, 1, max}) {
                var instruction = new StoredProgramMachine.Instruction(opcode, operand);
                eq(instruction, StoredProgramMachine.Instruction.decode(instruction.encode()));
            }
        }
        error(IllegalArgumentException.class, "56 bits", () ->
                new StoredProgramMachine.Instruction(StoredProgramMachine.Opcode.LDI, max + 1));
        var increment = example("increment");
        for (int n = 0; n < 256; n++) {
            var comparison = ModelComparison.increment(increment, Integer.toBinaryString(n), 100);
            check(comparison.equivalent(), "Equivalent increment: " + n);
            eq(n + 1L, comparison.storedOutput());
            eq(4L, comparison.instructions());
        }
        check(!ModelComparison.increment(increment, "111", 1).equivalent(), "Incomplete computation is not equivalence");
        error(IllegalArgumentException.class, "binary", () -> ModelComparison.increment(increment, "ABC", 100));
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
