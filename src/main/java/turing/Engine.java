package turing;

import java.util.*;

/** Public simulation API. Definitions are immutable; machine instances are not thread-safe. */
public final class Engine {
    private Engine() {}

    public static final char BLANK = '_';
    public enum Move {
        L(-1), R(1), S(0);
        private final int delta;
        Move(int delta) { this.delta = delta; }
        long apply(long position) { return Math.addExact(position, delta); }
        Move reverse() { return this == L ? R : this == R ? L : S; }
    }
    public enum Status { RUNNING, ACCEPTED, REJECTED, UNDEFINED, LIMIT }

    public record Key(String state, List<Character> read) {
        public Key {
            requireState(state);
            read = List.copyOf(read);
        }
    }

    public record Rule(String next, List<Character> write, List<Move> moves) {
        public Rule {
            requireState(next);
            write = List.copyOf(write);
            moves = List.copyOf(moves);
        }
    }

    static void requireState(String state) {
        if (state == null || state.isBlank()) {
            throw new IllegalArgumentException("State names must not be blank");
        }
    }

    public record Definition(int tapes, String start, String accept, String reject,
                             Map<Key, List<Rule>> rules, Set<Character> sigma, Set<Character> gamma) {
        public Definition(int tapes, String start, String accept, String reject, Map<Key, List<Rule>> rules) {
            this(tapes, start, accept, reject, rules, null, null);
        }

        /** Q is the union of the distinguished states and all rule endpoints. */
        public Set<String> states() {
            var states = new TreeSet<>(List.of(start, accept, reject));
            rules.forEach((key, alternatives) -> {
                states.add(key.state());
                alternatives.forEach(rule -> states.add(rule.next()));
            });
            return Collections.unmodifiableSet(states);
        }

        public void validateInput(String input) {
            if (sigma != null) for (int i = 0; i < input.length(); i++) {
                if (!sigma.contains(input.charAt(i)))
                    throw new IllegalArgumentException("Input outside Σ at index " + i);
            }
        }

        public Definition {
            if ((sigma == null) != (gamma == null)) throw new IllegalArgumentException("Declare both sigma and gamma");
            if (sigma != null) {
                sigma = Set.copyOf(sigma);
                gamma = Set.copyOf(gamma);
                if (sigma.contains(BLANK) || !gamma.contains(BLANK) || !gamma.containsAll(sigma))
                    throw new IllegalArgumentException("Require Σ ⊆ Γ, _ in Γ and _ outside Σ");
                for (var entry : rules.entrySet()) {
                    if (!gamma.containsAll(entry.getKey().read())) throw new IllegalArgumentException("Read outside Γ");
                    for (var rule : entry.getValue())
                        if (!gamma.containsAll(rule.write())) throw new IllegalArgumentException("Write outside Γ");
                }
            }
            if (tapes < 1) throw new IllegalArgumentException("At least one tape is required");
            requireState(start);
            requireState(accept);
            requireState(reject);
            if (new HashSet<>(List.of(start, accept, reject)).size() != 3) {
                throw new IllegalArgumentException("Start, accept and reject must be distinct");
            }
            var copy = new HashMap<Key, List<Rule>>();
            rules.forEach((key, alternatives) -> {
                if (key.read().size() != tapes) throw new IllegalArgumentException("Read arity");
                if (alternatives.isEmpty()) throw new IllegalArgumentException("Empty rule list");
                for (var rule : alternatives) {
                    if (rule.write().size() != tapes || rule.moves().size() != tapes) {
                        throw new IllegalArgumentException("Rule arity");
                    }
                }
                copy.put(key, List.copyOf(alternatives));
            });
            rules = Map.copyOf(copy);
        }

        public boolean deterministic() {
            return rules.values().stream().allMatch(r -> r.size() == 1);
        }

        Status statusOf(String state) {
            return state.equals(accept) ? Status.ACCEPTED
                    : state.equals(reject) ? Status.REJECTED : Status.RUNNING;
        }
    }

    /** Sparse, bidirectional tape. Blank cells do not occupy storage. */
    public static final class Tape {
        private static final int MAX_RENDER = 1_000_000;
        private PagedCells cells = new PagedCells();
        private long head;

        public char read() { return cells.read(head); }
        public long head() { return head; }
        public int nonBlankCells() { return cells.size(); }

        public void write(char symbol) {
            cells.write(head, symbol);
        }

        public void move(Move move) { head = move.apply(head); }

        /** Render using a single ordered traversal instead of a tree lookup per cell. */
        public String window(long start, int length) {
            if (length < 0 || length > MAX_RENDER) {
                throw new IllegalArgumentException("Invalid window length");
            }
            if (length == 0) return "";
            long last = Math.addExact(start, length - 1L);
            char[] result = new char[length];
            Arrays.fill(result, BLANK);
            cells.render(start, last, result);
            return new String(result);
        }

        public Tape copy() {
            var copy = new Tape();
            copy.cells = cells.copy();
            copy.head = head;
            return copy;
        }

        public Map<Long, Character> cells() { return cells.snapshot(); }

        public String contents() {
            if (cells.size() == 0) return "";
            long span;
            try {
                span = Math.subtractExact(cells.lastAddress(), cells.firstAddress());
            } catch (ArithmeticException e) {
                throw new IllegalStateException("Tape span exceeds rendering limit", e);
            }
            if (span >= MAX_RENDER) throw new IllegalStateException("Tape span exceeds rendering limit");
            return window(cells.firstAddress(), (int) span + 1);
        }
    }

    /** Immutable view of a single completed transition. */
    public record Transition(long step, String from, String to, int choice,
                             List<Character> read, List<Character> write, List<Move> moves,
                             List<Long> headsBefore, List<Long> headsAfter, Status status) {
        public Transition {
            read = List.copyOf(read);
            write = List.copyOf(write);
            moves = List.copyOf(moves);
            headsBefore = List.copyOf(headsBefore);
            headsAfter = List.copyOf(headsAfter);
        }
    }

    public static final class Machine {
        private final Definition def;
        private final CompiledProgram program;
        private final char[] readBuffer;
        private int stateId;
        private final List<Tape> tapes;
        private final int historyCapacity;
        private String state;
        private long steps;
        private Status status = Status.RUNNING;
        private Transition lastTransition;
        private record Undo(String state, int stateId, char[] old, List<Move> moves) {}
        private final Deque<Undo> history = new ArrayDeque<>();

        /** Legacy behavior: retain all reversible transitions. */
        public Machine(Definition definition, String input) {
            this(definition, input, Integer.MAX_VALUE);
        }

        /** A capacity of zero disables the undo journal; oldest entries are evicted first. */
        public Machine(Definition definition, String input, int historyCapacity) {
            this(CompiledProgram.compile(definition), input, historyCapacity);
        }

        static Machine fromCompiled(CompiledProgram program, String input, int historyCapacity) {
            return new Machine(program, input, historyCapacity);
        }

        private Machine(CompiledProgram program, String input, int historyCapacity) {
            this.program = Objects.requireNonNull(program);
            def = program.definition();
            readBuffer = new char[def.tapes()];
            def.validateInput(Objects.requireNonNull(input));
            if (historyCapacity < 0) throw new IllegalArgumentException("Negative history capacity");
            this.historyCapacity = historyCapacity;
            state = def.start();
            stateId = program.stateId(state);
            tapes = new ArrayList<>(def.tapes());
            for (int i = 0; i < def.tapes(); i++) tapes.add(new Tape());
            Tape first = tapes.getFirst();
            for (int i = 0; i < input.length(); i++) {
                first.write(input.charAt(i));
                first.move(Move.R);
            }
            first.head = 0;
        }

        public String state() { return state; }
        public long steps() { return steps; }
        public Status status() { return status; }
        public Tape tape(int index) { return tapes.get(index).copy(); }
        public int undoDepth() { return history.size(); }

        /** Immutable checkpoint, independent of subsequent machine mutations. */
        public Checkpoint checkpoint() {
            return new Checkpoint(def, state, steps, status,
                    tapes.stream().map(t -> new TapeSnapshot(t.head(), t.cells())).toList());
        }

        /** Resume from a checkpoint with a fresh undo journal. */
        public static Machine resume(Checkpoint checkpoint, int historyCapacity) {
            Objects.requireNonNull(checkpoint);
            var machine = new Machine(checkpoint.definition(), "", historyCapacity);
            machine.state = checkpoint.state();
            machine.stateId = machine.program.stateId(machine.state);
            machine.steps = checkpoint.steps();
            machine.status = checkpoint.status();
            for (int i = 0; i < machine.tapes.size(); i++) {
                var snapshot = checkpoint.tapes().get(i);
                var tape = machine.tapes.get(i);
                tape.head = snapshot.head();
                snapshot.cells().forEach(tape.cells::write);
            }
            return machine;
        }
        public Optional<Transition> lastTransition() { return Optional.ofNullable(lastTransition); }

        private CompiledProgram.Entry select() {
            for (int i = 0; i < tapes.size(); i++) readBuffer[i] = tapes.get(i).read();
            return program.lookup(stateId, readBuffer);
        }

        public List<Rule> choices() {
            return status == Status.RUNNING ? select().rules() : List.of();
        }

        public Status step(int choice) {
            if (status != Status.RUNNING) return status;
            return apply(select(), choice, true);
        }

        private List<Character> readSnapshot() {
            var symbols = new ArrayList<Character>(readBuffer.length);
            for (char symbol : readBuffer) symbols.add(symbol);
            return symbols;
        }

        private Status apply(CompiledProgram.Entry entry, int choice, boolean trace) {
            var choices = entry.rules();
            if (choices.isEmpty()) {
                status = Status.UNDEFINED;
                lastTransition = null;
                return status;
            }
            // Validate every movement and the counter before mutating any tape or the journal.
            var rule = choices.get(choice);
            long nextStep = Math.incrementExact(steps);
            for (int i = 0; i < tapes.size(); i++) rule.moves().get(i).apply(tapes.get(i).head);
            String previousState = state;
            List<Long> before = trace ? heads() : List.of();
            if (historyCapacity > 0) {
                if (history.size() == historyCapacity) history.removeFirst();
                history.addLast(new Undo(state, stateId, readBuffer.clone(), rule.moves()));
            }
            for (int i = 0; i < tapes.size(); i++) {
                var tape = tapes.get(i);
                if (readBuffer[i] != rule.write().get(i)) tape.write(rule.write().get(i));
                tape.move(rule.moves().get(i));
            }
            state = rule.next();
            stateId = entry.destination(choice);
            steps = nextStep;
            status = program.statusOf(stateId);
            lastTransition = trace ? new Transition(steps, previousState, state, choice, readSnapshot(),
                    rule.write(), rule.moves(), before, heads(), status) : null;
            return status;
        }

        private List<Long> heads() {
            return tapes.stream().map(Tape::head).toList();
        }

        public boolean undo() {
            if (status == Status.UNDEFINED) {
                status = Status.RUNNING;
                lastTransition = null;
                return true;
            }
            if (history.isEmpty()) return false;
            var previous = history.removeLast();
            for (int i = 0; i < tapes.size(); i++) {
                var tape = tapes.get(i);
                tape.move(previous.moves().get(i).reverse());
                tape.write(previous.old()[i]);
            }
            state = previous.state();
            stateId = previous.stateId();
            status = Status.RUNNING;
            steps--;
            lastTransition = null;
            return true;
        }

        /** LIMIT is a resumable outcome, never a permanent machine state. */
        public Status run(long limit) {
            if (limit < 0) throw new IllegalArgumentException("Negative transition limit");
            for (long i = 0; i < limit && status == Status.RUNNING; i++) {
                var entry = select();
                if (entry.rules().size() > 1) throw new IllegalStateException("Use search for nondeterminism");
                // Skip per-step debug records in continuous execution.
                apply(entry, 0, false);
            }
            return status == Status.RUNNING ? Status.LIMIT : status;
        }

        /**
         * Run with both a transition budget and an exact occupied-cell ceiling.
         * A rejected write never changes state, tape, step count or undo history.
         * The ceiling covers all tapes, including the initial input; it is not a heap byte limit.
         */
        public RunReport runBounded(RunOptions options) {
            Objects.requireNonNull(options);
            long occupied = 0;
            for (var tape : tapes) occupied += tape.nonBlankCells();
            long executed = 0;
            while (status == Status.RUNNING) {
                if (occupied > options.maxNonBlankCells())
                    return new RunReport(Status.LIMIT, RunStopReason.CELL_LIMIT, executed, occupied);
                if (executed >= options.maxTransitions())
                    return new RunReport(Status.LIMIT, RunStopReason.TRANSITION_LIMIT, executed, occupied);
                var entry = select();
                var alternatives = entry.rules();
                if (alternatives.size() > 1) throw new IllegalStateException("Use search for nondeterminism");
                if (alternatives.isEmpty()) {
                    apply(entry, 0, false);
                    break;
                }
                long nextOccupied = occupied;
                var rule = alternatives.getFirst();
                for (int i = 0; i < tapes.size(); i++) {
                    if (readBuffer[i] == BLANK && rule.write().get(i) != BLANK) nextOccupied++;
                    else if (readBuffer[i] != BLANK && rule.write().get(i) == BLANK) nextOccupied--;
                }
                if (nextOccupied > options.maxNonBlankCells())
                    return new RunReport(Status.LIMIT, RunStopReason.CELL_LIMIT, executed, occupied);
                apply(entry, 0, false);
                occupied = nextOccupied;
                executed++;
            }
            return new RunReport(status, RunStopReason.HALTED, executed, occupied);
        }
    }

    public record TapeSnapshot(long head, Map<Long, Character> cells) {
        public TapeSnapshot {
            cells = Map.copyOf(cells);
            if (cells.containsValue(BLANK)) throw new IllegalArgumentException("Blank stored cell");
        }
    }

    /** In-memory checkpoint; history and debug records are deliberately excluded. */
    public record Checkpoint(Definition definition, String state, long steps,
                             Status status, List<TapeSnapshot> tapes) {
        public Checkpoint {
            Objects.requireNonNull(definition);
            requireState(state);
            Objects.requireNonNull(status);
            tapes = List.copyOf(tapes);
            if (steps < 0 || tapes.size() != definition.tapes() || status == Status.LIMIT)
                throw new IllegalArgumentException("Invalid checkpoint");
            if (definition.gamma() != null) for (var tape : tapes)
                if (!definition.gamma().containsAll(tape.cells().values())) throw new IllegalArgumentException("Checkpoint outside Γ");
            var expected = definition.statusOf(state);
            if (status != expected && !(status == Status.UNDEFINED && expected == Status.RUNNING))
                throw new IllegalArgumentException("State/status mismatch");
            if (status == Status.UNDEFINED) {
                var read = tapes.stream().map(t -> t.cells().getOrDefault(t.head(), BLANK)).toList();
                if (definition.rules().containsKey(new Key(state, read)))
                    throw new IllegalArgumentException("Undefined checkpoint has a matching rule");
            }
        }
    }

    public record RunOptions(long maxTransitions, long maxNonBlankCells) {
        public RunOptions {
            if (maxTransitions < 0 || maxNonBlankCells < 0)
                throw new IllegalArgumentException("Run budgets must not be negative");
        }
    }

    public enum RunStopReason { HALTED, TRANSITION_LIMIT, CELL_LIMIT }

    /** Transitions executed in this call, and occupied cells across all tapes. */
    public record RunReport(Status status, RunStopReason reason, long executed, long nonBlankCells) {}

    public record SearchResult(Status status, long expanded, Machine witness) {}

    /** Bounds dequeued configurations, unique configurations and attempted rule applications. */
    public record SearchOptions(int maxExpanded, int maxDiscovered, long maxTransitions) {
        public SearchOptions(int maxExpanded, int maxDiscovered) {
            this(maxExpanded, maxDiscovered, Long.MAX_VALUE);
        }

        public SearchOptions {
            if (maxExpanded < 1 || maxDiscovered < 1 || maxTransitions < 1) {
                throw new IllegalArgumentException("Search limits must be positive");
            }
        }
    }

    public enum StopReason { ACCEPTING_PATH, EXHAUSTED, REACHABLE_CYCLE, EXPANSION_LIMIT, DISCOVERY_LIMIT, TRANSITION_LIMIT }

    public record SearchReport(Status status, StopReason reason, long expanded, int discovered,
                               int peakFrontier, List<Integer> path, Machine witness, long transitionsExamined) {
        /** Source-compatible constructor for clients creating reports themselves. */
        public SearchReport(Status status, StopReason reason, long expanded, int discovered,
                            int peakFrontier, List<Integer> path, Machine witness) {
            this(status, reason, expanded, discovered, peakFrontier, path, witness, 0);
        }

        public SearchReport { path = List.copyOf(path); }
    }

    /** Compatibility entry point; the budget counts configurations dequeued. */
    public static SearchResult search(Definition definition, String input, int budget) {
        var report = search(definition, input, new SearchOptions(budget, Integer.MAX_VALUE));
        return new SearchResult(report.status(), report.expanded(), report.witness());
    }

    /** Bounded exact-configuration breadth-first exploration. */
    public static SearchReport search(Definition definition, String input, SearchOptions options) {
        return ConfigurationSearch.search(definition, input, options);
    }

    /**
     * Compute sibling successors concurrently, committing them in the original BFS order.
     * One worker is identical to sequential search; no more than 64 workers are allowed.
     */
    public static SearchReport searchParallel(Definition definition, String input,
                                              SearchOptions options, int workers) {
        return ConfigurationSearch.searchParallel(definition, input, options, workers);
    }

}
