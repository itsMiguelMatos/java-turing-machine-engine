package turing;

import java.util.*;
import static turing.Engine.*;

/** Structural analysis, not a decision procedure for language acceptance or halting. */
public final class ProgramAnalysis {
    private ProgramAnalysis() {}

    public record Report(int states, int transitionKeys, long rules, int branchingKeys,
                         List<Character> alphabet, List<String> unreachableStates,
                         List<String> statesWithoutRules, List<String> terminalRules,
                         long duplicateRules, boolean acceptStructurallyReachable) {
        public Report {
            alphabet = List.copyOf(alphabet);
            unreachableStates = List.copyOf(unreachableStates);
            statesWithoutRules = List.copyOf(statesWithoutRules);
            terminalRules = List.copyOf(terminalRules);
        }
    }

    public static Report analyze(Definition def) {
        var states = new TreeSet<>(List.of(def.start(), def.accept(), def.reject()));
        var alphabet = new TreeSet<Character>();
        alphabet.add(BLANK);
        var graph = new HashMap<String, Set<String>>();
        var terminalRules = new TreeSet<String>();
        long ruleCount = 0, duplicateCount = 0;
        int branchingCount = 0;
        for (var entry : def.rules().entrySet()) {
            var key = entry.getKey();
            var rules = entry.getValue();
            states.add(key.state());
            alphabet.addAll(key.read());
            ruleCount += rules.size();
            var distinct = new HashSet<>(rules);
            duplicateCount += rules.size() - distinct.size();
            if (rules.size() > 1) branchingCount++;
            boolean terminal = def.statusOf(key.state()) != Status.RUNNING;
            if (terminal) terminalRules.add(key.state());
            for (var rule : rules) {
                states.add(rule.next());
                alphabet.addAll(rule.write());
                if (!terminal) graph.computeIfAbsent(key.state(), ignored -> new HashSet<>()).add(rule.next());
            }
        }

        var reachable = new HashSet<String>();
        var queue = new ArrayDeque<String>();
        reachable.add(def.start());
        queue.add(def.start());
        while (!queue.isEmpty()) {
            for (String next : graph.getOrDefault(queue.removeFirst(), Set.of())) {
                if (reachable.add(next)) queue.addLast(next);
            }
        }
        var unreachable = states.stream().filter(s -> !reachable.contains(s)).toList();
        var missing = states.stream().filter(s -> def.statusOf(s) == Status.RUNNING)
                .filter(s -> !graph.containsKey(s)).toList();
        return new Report(states.size(), def.rules().size(), ruleCount, branchingCount,
                List.copyOf(alphabet), unreachable, missing, List.copyOf(terminalRules),
                duplicateCount, reachable.contains(def.accept()));
    }
}
