package turing;

import java.util.*;
import static turing.Engine.*;

/**
 * Search over immutable configurations, storing one canonical vertex per state of the tape.
 * Unchanged tape subtrees are shared across successors; the winning path is replayed only once.
 */
final class ConfigurationSearch {
    private ConfigurationSearch() {}

    private record TapeState(long head, PersistentCells cells) {
        char read() { return cells.read(head); }

        TapeState successor(char symbol, Move move) {
            long nextHead = move.apply(head);
            var next = cells.write(head, symbol);
            return nextHead == head && next == cells ? this : new TapeState(nextHead, next);
        }
    }

    private record Configuration(String state, List<TapeState> tapes) {
        List<Rule> choices(Definition def) {
            var key = new Key(state, tapes.stream().map(TapeState::read).toList());
            return def.rules().getOrDefault(key, List.of());
        }

        Configuration successor(Rule rule) {
            var next = new ArrayList<TapeState>(tapes.size());
            for (int i = 0; i < tapes.size(); i++) {
                next.add(tapes.get(i).successor(rule.write().get(i), rule.moves().get(i)));
            }
            return new Configuration(rule.next(), List.copyOf(next));
        }
    }

    private static final class Node {
        final Configuration config;
        final int parent;
        final int choice;
        final List<Integer> successors = new ArrayList<>();
        long incoming;

        Node(Configuration config, int parent, int choice) {
            this.config = config;
            this.parent = parent;
            this.choice = choice;
        }
    }

    static SearchReport search(Definition def, String input, SearchOptions options) {
        Objects.requireNonNull(def);
        Objects.requireNonNull(input);
        Objects.requireNonNull(options);
        var cells = PersistentCells.EMPTY;
        for (int i = 0; i < input.length(); i++) {
            cells = cells.write(i, input.charAt(i));
        }
        var tapes = new ArrayList<TapeState>(def.tapes());
        tapes.add(new TapeState(0, cells));
        for (int i = 1; i < def.tapes(); i++) tapes.add(new TapeState(0, PersistentCells.EMPTY));
        var initial = new Configuration(def.start(), List.copyOf(tapes));
        var ids = new HashMap<Configuration, Integer>();
        var nodes = new ArrayList<Node>();
        ids.put(initial, 0);
        nodes.add(new Node(initial, -1, -1));

        // Nodes are appended in BFS order. The index doubles as the queue cursor.
        int expanded = 0;
        int peakFrontier = 1;
        long transitionsExamined = 0;
        boolean discoveryLimited = false;
        while (expanded < nodes.size() && expanded < options.maxExpanded()) {
            int currentId = expanded++;
            var current = nodes.get(currentId);
            var status = def.statusOf(current.config.state());
            if (status == Status.ACCEPTED) {
                var path = new ArrayList<Integer>();
                for (var node = current; node.parent >= 0; node = nodes.get(node.parent)) {
                    path.add(node.choice);
                }
                Collections.reverse(path);
                var witness = new Machine(def, input);
                for (int choice : path) witness.step(choice);
                return new SearchReport(Status.ACCEPTED, StopReason.ACCEPTING_PATH, expanded,
                        nodes.size(), peakFrontier, path, witness, transitionsExamined);
            }
            if (status == Status.REJECTED) continue;
            var rules = current.config.choices(def);
            for (int choice = 0; choice < rules.size(); choice++) {
                if (transitionsExamined >= options.maxTransitions()) {
                    return report(Status.LIMIT, StopReason.TRANSITION_LIMIT, expanded, nodes,
                            Math.max(peakFrontier, nodes.size() - expanded), transitionsExamined);
                }
                transitionsExamined++;
                var next = current.config.successor(rules.get(choice));
                Integer target = ids.get(next);
                if (target == null) {
                    if (nodes.size() >= options.maxDiscovered()) {
                        discoveryLimited = true;
                        continue;
                    }
                    target = nodes.size();
                    ids.put(next, target);
                    nodes.add(new Node(next, currentId, choice));
                }
                current.successors.add(target);
                nodes.get(target).incoming++;
            }
            peakFrontier = Math.max(peakFrontier, nodes.size() - expanded);
        }
        if (expanded < nodes.size()) {
            return report(Status.LIMIT, StopReason.EXPANSION_LIMIT, expanded, nodes, peakFrontier, transitionsExamined);
        }
        if (discoveryLimited) {
            return report(Status.LIMIT, StopReason.DISCOVERY_LIMIT, expanded, nodes, peakFrontier, transitionsExamined);
        }
        // A repeated configuration may be a join, not a cycle. Kahn's algorithm
        // detects a real directed cycle on the fully explored reachable graph.
        if (containsCycle(nodes)) {
            return report(Status.LIMIT, StopReason.REACHABLE_CYCLE, expanded, nodes, peakFrontier, transitionsExamined);
        }
        return report(Status.REJECTED, StopReason.EXHAUSTED, expanded, nodes, peakFrontier, transitionsExamined);
    }

    private static boolean containsCycle(List<Node> nodes) {
        var ready = new ArrayDeque<Integer>();
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).incoming == 0) ready.add(i);
        }
        int removed = 0;
        while (!ready.isEmpty()) {
            var node = nodes.get(ready.removeFirst());
            removed++;
            for (int target : node.successors) {
                if (--nodes.get(target).incoming == 0) ready.addLast(target);
            }
        }
        return removed != nodes.size();
    }

    private static SearchReport report(Status status, StopReason reason, int expanded,
                                       List<Node> nodes, int peakFrontier, long transitionsExamined) {
        return new SearchReport(status, reason, expanded, nodes.size(), peakFrontier, List.of(), null, transitionsExamined);
    }
}
