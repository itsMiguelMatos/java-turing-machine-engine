package turing;

import java.util.*;
import static turing.Engine.*;

/** Parser for the existing five-column .tm format. Directives may appear anywhere. */
public final class ProgramParser {
    private ProgramParser() {}
    private static final Set<String> DIRECTIVES = Set.of("tapes", "start", "accept", "reject", "sigma", "gamma");
    private record SourceLine(int number, String[] fields) {}

    public static Definition parse(List<String> lines) {
        int tapes = 1;
        Set<Character> sigma = null, gamma = null;
        String start = "q0", accept = "accept", reject = "reject";
        var seen = new HashMap<String, Integer>();
        var source = new ArrayList<SourceLine>();
        for (int i = 0; i < lines.size(); i++) {
            int number = i + 1;
            String raw = lines.get(i);
            if (i == 0 && raw.startsWith("\uFEFF")) raw = raw.substring(1);
            String line = raw.split("#", 2)[0].strip();
            if (line.isEmpty()) continue;
            String[] p = line.split("\\s+");
            if (p.length == 5 || !DIRECTIVES.contains(p[0])) {
                if (p.length != 5) throw error(number, "Expected: state read next write moves");
                source.add(new SourceLine(number, p));
                continue;
            }
            if (p.length != 2) throw error(number, "Directive '" + p[0] + "' requires one value");
            Integer previous = seen.putIfAbsent(p[0], number);
            if (previous != null) throw error(number, "Repeated directive; first declared on line " + previous);
            switch (p[0]) {
                case "tapes" -> {
                    try { tapes = Integer.parseInt(p[1]); }
                    catch (NumberFormatException e) { throw error(number, "Tape count must be an integer"); }
                    if (tapes < 1) throw error(number, "Tape count must be positive");
                }
                case "sigma" -> sigma = Set.copyOf(chars(p[1]));
                case "gamma" -> gamma = Set.copyOf(chars(p[1]));
                case "start" -> start = p[1];
                case "accept" -> accept = p[1];
                case "reject" -> reject = p[1];
                default -> throw new AssertionError(p[0]);
            }
        }
        if (new HashSet<>(List.of(start, accept, reject)).size() != 3) {
            int line = Math.max(seen.getOrDefault("start", 0),
                    Math.max(seen.getOrDefault("accept", 0), seen.getOrDefault("reject", 0)));
            throw error(line, "Start, accept and reject states must be distinct");
        }
        var rules = new HashMap<Key, List<Rule>>();
        for (var line : source) {
            String[] p = line.fields();
            for (int column : new int[]{1, 3, 4}) {
                if (p[column].length() != tapes) {
                    String field = column == 1 ? "read" : column == 3 ? "write" : "moves";
                    throw error(line.number(), field + " requires " + tapes + " symbol(s), got " + p[column].length());
                }
            }
            var movements = new ArrayList<Move>(tapes);
            for (char movement : p[4].toCharArray()) {
                switch (movement) {
                    case 'L' -> movements.add(Move.L);
                    case 'R' -> movements.add(Move.R);
                    case 'S' -> movements.add(Move.S);
                    default -> throw error(line.number(), "Invalid movement '" + movement + "'; use L, R or S");
                }
            }
            var key = new Key(p[0], chars(p[1]));
            rules.computeIfAbsent(key, ignored -> new ArrayList<>())
                    .add(new Rule(p[2], chars(p[3]), movements));
        }
        return new Definition(tapes, start, accept, reject, rules, sigma, gamma);
    }

    private static List<Character> chars(String text) {
        return text.chars().mapToObj(value -> (char) value).toList();
    }

    private static IllegalArgumentException error(int line, String message) {
        return new IllegalArgumentException("Line " + line + ": " + message);
    }
}
