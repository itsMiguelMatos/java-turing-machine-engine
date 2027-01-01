package turing;

import java.util.*;
import java.util.concurrent.*;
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

    private record Configuration(int state, List<TapeState> tapes) {
        CompiledProgram.Entry choices(CompiledProgram program, char[] read) {
            for (int i = 0; i < tapes.size(); i++) read[i] = tapes.get(i).read();
            return program.lookup(state, read);
        }

        Configuration successor(CompiledProgram.Entry entry, int choice) {
            var rule = entry.rules().get(choice);
            var next = new ArrayList<TapeState>(tapes.size());
            for (int i = 0; i < tapes.size(); i++) {
                next.add(tapes.get(i).successor(rule.write().get(i), rule.moves().get(i)));
            }
            return new Configuration(entry.destination(choice), List.copyOf(next));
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
        return search(def, input, options, null, 1);
    }

    static SearchReport searchParallel(Definition def, String input, SearchOptions options, int workers) {
        if (workers < 1 || workers > 64) throw new IllegalArgumentException("Workers must be between 1 and 64");
        if (workers == 1) return search(def, input, options);
        try (var pool = Executors.newFixedThreadPool(workers)) {
            return search(def, input, options, pool, workers);
        }
    }

    private static SearchReport search(Definition def, String input, SearchOptions options,
                                       ExecutorService pool, int workers) {
        var program = CompiledProgram.compile(def);
        def.validateInput(Objects.requireNonNull(input));
        Objects.requireNonNull(options);
        var cells = PersistentCells.EMPTY;
        for (int i = 0; i < input.length(); i++) {
            cells = cells.write(i, input.charAt(i));
        }
        var tapes = new ArrayList<TapeState>(def.tapes());
        tapes.add(new TapeState(0, cells));
        for (int i = 1; i < def.tapes(); i++) tapes.add(new TapeState(0, PersistentCells.EMPTY));
        var initial = new Configuration(program.stateId(def.start()), List.copyOf(tapes));
        char[] read = new char[def.tapes()];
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
            var status = program.statusOf(current.config.state());
            if (status == Status.ACCEPTED) {
                var path = new ArrayList<Integer>();
                for (var node = current; node.parent >= 0; node = nodes.get(node.parent)) {
                    path.add(node.choice);
                }
                Collections.reverse(path);
                var witness = program.newMachine(input, Integer.MAX_VALUE);
                for (int choice : path) witness.step(choice);
                return new SearchReport(Status.ACCEPTED, StopReason.ACCEPTING_PATH, expanded,
                        nodes.size(), peakFrontier, path, witness, transitionsExamined);
            }
            if (status == Status.REJECTED) continue;
            var entry = current.config.choices(program, read);
            int ruleCount = entry.rules().size();
            for (int choice = 0; choice < ruleCount;) {
                long remaining = options.maxTransitions() - transitionsExamined;
                if (remaining == 0) {
                    return report(Status.LIMIT, StopReason.TRANSITION_LIMIT, expanded, nodes,
                            Math.max(peakFrontier, nodes.size() - expanded), transitionsExamined);
                }
                int batch = (int) Math.min(remaining, Math.min(workers, ruleCount - choice));
                // Workers construct immutable successors only. The coordinator commits
                // results in rule order, preserving BFS parents, budgets and witnesses.
                List<Configuration> nextBatch = batch == 1 ? null
                        : successors(pool, current.config, entry, choice, batch);
                for (int i = 0; i < batch; i++, choice++) {
                    transitionsExamined++;
                    var next = nextBatch == null ? current.config.successor(entry, choice) : nextBatch.get(i);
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

    private static List<Configuration> successors(ExecutorService pool, Configuration config,
                                                   CompiledProgram.Entry entry, int start, int count) {
        var tasks = new ArrayList<Callable<Configuration>>(count);
        for (int i = 0; i < count; i++) {
            int choice = start + i;
            tasks.add(() -> config.successor(entry, choice));
        }
        try {
            var futures = pool.invokeAll(tasks);
            var result = new ArrayList<Configuration>(count);
            for (var future : futures) result.add(future.get());
            return result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Parallel search interrupted", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) throw runtime;
            if (e.getCause() instanceof Error error) throw error;
            throw new IllegalStateException("Parallel search failed", e.getCause());
        }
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
