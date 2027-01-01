package turing;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static turing.Engine.*;

/** Bounded debugger session shared by the desktop and its headless tests. */
final class LabSession {
    static final int MAX_STEPS = 10_000;
    static final int MAX_TAPES = 8;
    static final int MAX_INPUT = 256;
    static final int WINDOW = 15;
    static final List<Example> EXAMPLES = List.of(
            new Example("Binary increment", "increment", "1011"),
            new Example("Binary palindrome", "palindrome", "1001"),
            new Example("Copy between tapes", "copy", "101"),
            new Example("Nondeterministic branch", "branching", ""),
            new Example("Convergent branches", "convergence", ""),
            new Example("Exact cycle", "loop", ""));
    record Example(String label, String file, String input) {
        Path path() { return Path.of("examples", file + ".tm"); }
        @Override public String toString() { return label; }
    }
    record TapeView(long start, long head, String symbols, int occupied) {}

    final Definition definition;
    final String input;
    final Machine machine;
    final int budget;
    LabSession(Definition definition, String input, int budget) {
        if (definition.tapes() > MAX_TAPES) throw new IllegalArgumentException("Lab supports at most 8 tapes.");
        if (input.length() > MAX_INPUT) throw new IllegalArgumentException("Lab input is limited to 256 symbols.");
        if (budget < 1 || budget > MAX_STEPS) throw new IllegalArgumentException("Budget must be 1–10000.");
        this.definition = definition;
        this.input = input;
        this.budget = budget;
        this.machine = new Machine(definition, input, budget);
    }
    static Definition load(Path file) throws IOException {
        if (Files.size(file) > 65_536) throw new IOException("Lab definition is limited to 64 KiB.");
        return ProgramParser.parse(Files.readAllLines(file));
    }
    boolean canStep() { return machine.status() == Status.RUNNING && machine.steps() < budget; }
    boolean canUndo() { return machine.undoDepth() > 0 || machine.status() == Status.UNDEFINED; }
    boolean step(int choice) {
        if (!canStep()) return false;
        machine.step(choice);
        return true;
    }
    String status() {
        return machine.status() == Status.RUNNING && machine.steps() >= budget
                ? "LIMIT (budget)" : machine.status().name();
    }
    TapeView tape(int index) {
        var tape = machine.tape(index);
        long start = Math.min(Math.max(Long.MIN_VALUE + WINDOW / 2, tape.head()) - WINDOW / 2,
                Long.MAX_VALUE - (WINDOW - 1));
        return new TapeView(start, tape.head(), tape.window(start, WINDOW), tape.nonBlankCells());
    }
    SearchReport search() {
        // Independent bounded search from the original configuration, not from the UI cursor.
        return Engine.search(definition, input, new SearchOptions(Math.min(budget, 1000), 2000, 8000));
    }
}
