package turing;

import java.util.*;
import static turing.StoredProgramMachine.*;

/** Two-pass assembler for the educational word-addressed ISA; labels are word addresses. */
public final class StoredProgramAssembler {
    private StoredProgramAssembler() {}
    private record Line(int number, String operation, String operand) {}

    public static long[] assemble(List<String> lines) {
        Objects.requireNonNull(lines);
        var labels = new HashMap<String, Integer>();
        var instructions = new ArrayList<Line>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).split("#", 2)[0].strip();
            if (line.isEmpty()) continue;
            int number = i + 1;
            int colon = line.indexOf(':');
            if (colon >= 0) {
                String label = line.substring(0, colon).strip();
                if (!label.matches("[A-Za-z_][A-Za-z0-9_]*"))
                    throw error(number, "Invalid label: " + label);
                if (labels.putIfAbsent(label, instructions.size()) != null)
                    throw error(number, "Duplicate label: " + label);
                line = line.substring(colon + 1).strip();
                if (line.isEmpty()) continue;
            }
            String[] fields = line.split("\\s+");
            if (fields.length > 2) throw error(number, "Expected opcode and optional operand");
            if (instructions.size() >= MAX_WORDS) throw error(number, "Program exceeds memory capacity");
            instructions.add(new Line(number, fields[0].toUpperCase(Locale.ROOT),
                    fields.length == 2 ? fields[1] : null));
        }
        if (instructions.isEmpty()) throw error(1, "Empty program");
        long[] image = new long[instructions.size()];
        for (int i = 0; i < image.length; i++) {
            var line = instructions.get(i);
            try {
                if (line.operation().equals(".WORD")) {
                    image[i] = operand(line, labels);
                    continue;
                }
                Opcode opcode = Opcode.valueOf(line.operation());
                if (opcode == Opcode.HALT && line.operand() != null)
                    throw new IllegalArgumentException("HALT takes no operand");
                image[i] = new Instruction(opcode, opcode == Opcode.HALT ? 0 : operand(line, labels)).encode();
            } catch (IllegalArgumentException e) {
                throw error(line.number(), e.getMessage());
            }
        }
        return image;
    }

    private static long operand(Line line, Map<String, Integer> labels) {
        if (line.operand() == null) throw new IllegalArgumentException("Missing operand");
        Integer value = labels.get(line.operand());
        if (value != null) return value;
        try { return Long.parseLong(line.operand()); }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Unknown label or integer: " + line.operand()); }
    }

    private static IllegalArgumentException error(int line, String message) {
        return new IllegalArgumentException("Line " + line + ": " + message);
    }
}
