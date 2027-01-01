package turing;

import java.util.Objects;
import static turing.Engine.*;
import static turing.StoredProgramMachine.Opcode.*;
import static turing.StoredProgramMachine.Instruction;

/** Compare the same explicitly restricted binary increment workload in two models. */
public final class ModelComparison {
    private ModelComparison() {}

    public enum Verdict { EQUIVALENT, DIFFERENT, INCONCLUSIVE }

    public record Report(Status turingStatus, long turingSteps, String turingOutput,
                         StoredProgramMachine.Status storedStatus, long instructions,
                         long storedOutput, long expected, Verdict verdict) {
        public boolean equivalent() { return verdict == Verdict.EQUIVALENT; }
    }

    public static Report increment(Definition definition, String input, long budget) {
        Objects.requireNonNull(definition);
        Objects.requireNonNull(input);
        if (input.isEmpty() || !input.chars().allMatch(c -> c == '0' || c == '1'))
            throw new IllegalArgumentException("Comparison requires nonempty binary input");
        long value;
        try { value = Long.parseLong(input, 2); }
        catch (NumberFormatException e) {
            throw new IllegalArgumentException("Comparison input exceeds signed 63-bit positive range", e);
        }
        if (value == Long.MAX_VALUE) throw new IllegalArgumentException("Comparison increment would overflow");
        var turing = new Machine(definition, input, 0);
        var turingStatus = turing.run(budget);
        String tape = turing.tape(0).contents();
        var cpu = new StoredProgramMachine(new long[]{
                new Instruction(LOAD, 4).encode(),
                new Instruction(ADD, 5).encode(),
                new Instruction(STORE, 4).encode(),
                new Instruction(HALT, 0).encode(),
                value, 1
        }, 6);
        var stored = cpu.run(budget);
        long expected = value + 1;
        boolean same = turingStatus == Status.ACCEPTED && stored.status() == StoredProgramMachine.Status.HALTED
                && cpu.word(4) == expected && tape.chars().allMatch(c -> c == '0' || c == '1');
        if (same) {
            try { same = Long.parseLong(tape, 2) == expected; }
            catch (NumberFormatException e) { same = false; }
        }
        return new Report(turingStatus, turing.steps(), tape, stored.status(), stored.totalExecuted(),
                cpu.word(4), expected,
                turingStatus == Status.LIMIT || turingStatus == Status.UNDEFINED
                    || stored.status() != StoredProgramMachine.Status.HALTED ? Verdict.INCONCLUSIVE
                    : same ? Verdict.EQUIVALENT : Verdict.DIFFERENT);
    }
}
