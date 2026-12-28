package turing;

import java.util.Arrays;
import java.util.Objects;

/**
 * Independent, educational Von Neumann-style accumulator machine. Code and data
 * share the same signed 64-bit word-addressable memory; STORE can modify code.
 * The ISA is project-specific, not a simulation of a real processor.
 */
public final class StoredProgramMachine {
    private static final long OPERAND_MASK = 0x00ff_ffff_ffff_ffffL;
    private static final long MIN_OPERAND = -(1L << 55);
    private static final long MAX_OPERAND = (1L << 55) - 1;
    public static final int MAX_WORDS = 1_000_000;

    public enum Opcode {
        HALT(0), LDI(1), LOAD(2), STORE(3), ADD(4), SUB(5), MUL(6),
        DIV(7), MOD(8), JMP(9), JZ(10), JNEG(11);
        private final int code;
        Opcode(int code) { this.code = code; }
        static Opcode decode(int code) {
            return switch (code) {
                case 0 -> HALT; case 1 -> LDI; case 2 -> LOAD; case 3 -> STORE;
                case 4 -> ADD; case 5 -> SUB; case 6 -> MUL; case 7 -> DIV;
                case 8 -> MOD; case 9 -> JMP; case 10 -> JZ; case 11 -> JNEG;
                default -> throw new IllegalArgumentException("Unknown opcode: " + code);
            };
        }
    }

    public enum Status { RUNNING, HALTED, LIMIT, FAULT }

    public record Instruction(Opcode opcode, long operand) {
        public Instruction {
            Objects.requireNonNull(opcode);
            if (operand < MIN_OPERAND || operand > MAX_OPERAND)
                throw new IllegalArgumentException("Operand does not fit signed 56 bits");
        }

        public long encode() { return ((long) opcode.code << 56) | (operand & OPERAND_MASK); }

        public static Instruction decode(long word) {
            return new Instruction(Opcode.decode((int) (word >>> 56)), (word << 8) >> 8);
        }
    }

    public record RunResult(Status status, long executed, long totalExecuted,
                            int pc, long accumulator, String fault) {}

    private final long[] memory;
    private int pc;
    private long accumulator;
    private long steps;
    private Status status = Status.RUNNING;
    private String fault;

    public StoredProgramMachine(long[] image, int memoryWords) {
        Objects.requireNonNull(image);
        if (memoryWords < 1 || memoryWords > MAX_WORDS || image.length > memoryWords)
            throw new IllegalArgumentException("Invalid memory capacity");
        memory = Arrays.copyOf(image, memoryWords);
    }

    public int pc() { return pc; }
    public long accumulator() { return accumulator; }
    public long steps() { return steps; }
    public Status status() { return status; }
    public String fault() { return fault; }
    public long word(int address) { return memory[checkedAddress(address)]; }
    public long[] memory() { return memory.clone(); }

    private int checkedAddress(long address) {
        if (address < 0 || address >= memory.length)
            throw new IllegalArgumentException("Address out of range: " + address);
        return (int) address;
    }

    /**
     * Validate the entire instruction before committing state or memory. A fault
     * leaves PC, accumulator, memory and completed-instruction count unchanged.
     */
    public Status step() {
        if (status != Status.RUNNING) return status;
        try {
            var instruction = Instruction.decode(memory[checkedAddress(pc)]);
            Opcode op = instruction.opcode();
            long operand = instruction.operand();
            long nextAccumulator = accumulator;
            int nextPc = pc;
            int writeAddress = -1;
            long nextSteps = Math.incrementExact(steps);
            if (op != Opcode.HALT) {
                // A fall-through outside memory faults on the next fetch, not this instruction.
                nextPc = pc + 1;
                switch (op) {
                    case LDI -> nextAccumulator = operand;
                    case LOAD -> nextAccumulator = memory[checkedAddress(operand)];
                    case STORE -> writeAddress = checkedAddress(operand);
                    case ADD -> nextAccumulator = Math.addExact(accumulator, memory[checkedAddress(operand)]);
                    case SUB -> nextAccumulator = Math.subtractExact(accumulator, memory[checkedAddress(operand)]);
                    case MUL -> nextAccumulator = Math.multiplyExact(accumulator, memory[checkedAddress(operand)]);
                    case DIV -> {
                        long divisor = memory[checkedAddress(operand)];
                        if (accumulator == Long.MIN_VALUE && divisor == -1)
                            throw new ArithmeticException("Division overflow");
                        nextAccumulator = accumulator / divisor;
                    }
                    case MOD -> nextAccumulator = accumulator % memory[checkedAddress(operand)];
                    case JMP -> nextPc = checkedAddress(operand);
                    case JZ -> { if (accumulator == 0) nextPc = checkedAddress(operand); }
                    case JNEG -> { if (accumulator < 0) nextPc = checkedAddress(operand); }
                    case HALT -> throw new AssertionError(op);
                }
            }
            if (writeAddress >= 0) memory[writeAddress] = accumulator;
            accumulator = nextAccumulator;
            pc = nextPc;
            steps = nextSteps;
            if (op == Opcode.HALT) status = Status.HALTED;
        } catch (ArithmeticException | IllegalArgumentException e) {
            fault = e.getMessage();
            status = Status.FAULT;
        }
        return status;
    }

    public RunResult run(long budget) {
        if (budget < 0) throw new IllegalArgumentException("Negative instruction budget");
        long before = steps;
        for (long i = 0; i < budget && status == Status.RUNNING; i++) step();
        return new RunResult(status == Status.RUNNING ? Status.LIMIT : status,
                steps - before, steps, pc, accumulator, fault);
    }
}
