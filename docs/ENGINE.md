# Engine internals

## Responsibilities

| Component | Responsibility |
| --- | --- |
| `Engine.Definition` | Immutable transition table and arity invariants |
| `Engine.Tape` | Adaptive paged, signed-address tape; ordered range rendering |
| `CompiledProgram` | Immutable state IDs and primitive read-vector lookup |
| `PagedCells` | Mutable sparse/dense page storage |
| `CheckpointIO` | Versioned disk checkpoint codec |
| `StoredProgramMachine` | Independent stored-program accumulator ISA |
| `Engine.Machine` | Transition execution and reversible debugging |
| `PersistentCells` | Immutable sparse AVL tree with structural sharing |
| `ConfigurationSearch` | Canonical immutable configurations and BFS |
| `ProgramParser` | Two-pass .tm parsing, source-line diagnostics |
| `ProgramAnalysis` | Structural state graph and warnings |
| `Main` | Run, trace, search and analyze commands |

## Deterministic execution

A transition reads every head before selecting a rule. The engine validates the selected index,
counter and every next head before mutation. It saves previous symbols (if undo is enabled),
writes only changed symbols, moves the heads, and advances the control state.

The normal run loop performs one primitive symbol-vector lookup per transition using a reusable read buffer, and skips construction of debug trace records. The compiled program resolves state names once and stores exact read keys in per-state open-addressed tables. The step API exposes the last transition through `lastTransition()`.
Undo restores the previous symbols, positions and control state. The journal capacity defaults
to historical unlimited behavior (up to Java's collection limits); an explicitly bounded
journal retains recent transitions only. Capacity zero disables it.

The mutable tape uses a TreeMap of adaptive 256-cell pages. A window traverses the relevant page range and fills gaps with underscores: O(log(p + 1) + w + 256r) for p allocated pages, window width w and r allocated pages intersecting the window. Rendering is limited to 1,000,000 characters; the CLI falls
back to a small head-centered window for widely separated cells.

`Machine.runBounded(RunOptions)` adds a per-call transition budget and a nonblank-cell
ceiling across all tapes. It computes the net occupancy change from the read and write
vectors before applying the transition; when the ceiling would be exceeded, it returns
`LIMIT / CELL_LIMIT` without changing the state, tapes, steps, debug record or journal.
The report includes the transitions completed by this call and current occupancy.
A running machine already above the ceiling stops immediately. An already halted machine
returns HALTED, and a zero transition budget does not execute or probe a rule.
These bounds do not cap actual JVM memory, the initial input allocation, or undo history.

## Nondeterministic search

A vertex is the complete tuple of control state, every head position, and every nonblank cell
on every tape. Two configurations merge only when all these elements are equal. Each tape uses
a persistent AVL tree. Reads and writes cost O(log(n + 1)) for n occupied cells;
writes allocate O(log n) new nodes and share all untouched subtrees. Each node caches its
height, size and order-independent entry hash. Equality first checks size and hash, then
compares sorted entries exactly if needed, irrespective of tree shape. Hash collisions
cannot create false merges. Exact equality may cost O(n) in the worst case and uses
O(log n) iterator stacks. Head movement without a changed symbol reuses the same tree.

The queue is an append-only vertex list and an expansion cursor. Each new vertex stores its
first BFS parent and transition index. Unchanged tape contents are shared between successors,
while writes copy only the modified search path and any rotated nodes. The first dequeued
accepting vertex yields a shortest accepting path when the search has sufficient budgets. Replaying that path on a
regular machine reconstructs its result and full reversible journal.

The original engine marked every revisited vertex as evidence of a cycle. That is incorrect
for convergent branches. The current implementation records edges and, only after complete
graph exploration, runs Kahn's topological elimination. A residual vertex proves the
explored directed graph contains a reachable cycle. No cycle proof is made after a truncated search.

| Outcome | Meaning |
| --- | --- |
| ACCEPTED / ACCEPTING_PATH | An accepting computation exists; witness and path returned |
| REJECTED / EXHAUSTED | Complete reachable graph is acyclic with no accepting vertex |
| LIMIT / REACHABLE_CYCLE | Complete reachable graph contains a cycle and no acceptance |
| LIMIT / EXPANSION_LIMIT | Discovered vertices remain beyond the expansion budget |
| LIMIT / DISCOVERY_LIMIT | Newly discovered configurations were omitted due to the bound |
| LIMIT / TRANSITION_LIMIT | Another rule attempt would exceed the transition budget |

Undefined transitions are nonaccepting dead ends in search. In single-machine execution they
remain an explicit UNDEFINED status. LIMIT does not prove rejection or solve the halting problem.

The third budget counts attempted rule applications, including duplicate, convergent and
discarded successors. It is checked before constructing the next configuration and reported
as `transitionsExamined`. At equality with the budget, a node with no rules can still be processed;
an accepting configuration can still be returned if dequeued before the next forbidden attempt.
When the attempt budget cuts off an expansion, the search returns LIMIT immediately; it
does not claim a cycle, rejection or the absence of an accepting path. As before, expanded
counts dequeued vertices, including the last partially expanded one.

Graph bookkeeping is O(V + E) for V discovered vertices and E recorded edges, with
E at most the attempted-transition count. For k tapes with at most n occupied cells each,
constructing a successor generally costs O(k log(n + 1)) excluding rule-key/hash-table
lookup and exact equality checks. With w changed cells, path copying allocates O(w log(n + 1))
new AVL nodes rather than copying full tape maps. Persistent snapshots retain nodes as long
as a discovered configuration references them. BFS can still grow exponentially with depth;
the budgets are not heap-byte limits and do not make exhaustive search tractable in general.

The existing two-argument `SearchOptions` constructor and legacy search overload preserve
their unlimited rule-attempt budget. The `SearchReport` constructor with seven arguments
is kept for source compatibility; reports built by the engine include the actual count.
The record shapes changed (recompile clients and review exhaustive enum switches).
The CLI defaults to a finite rule-attempt budget; supply the optional sixth argument to override it. Version 0.3 also supports a bounded pool computing sibling successors in parallel without changing the coordinator’s ordering. See [architecture details](ARCHITECTURE.md).

## Write-heavy search benchmark

The dedicated `SearchWriteBenchmark` executes `q0 _ q0 1 R`, a growing-tape
configuration graph, checking the same result, counts and stopping reason. It uses the
two-argument search API so the exact same benchmark source compiles against the base
and candidate code. Its two warmups and five timed runs report the median.

Local run: Java 21.0.13.1, amd64, fixed JVM heap options `-Xms128m -Xmx512m`.
Both versions were compiled with Java 21 and strict warnings. Each version ran in a
separate JVM; measurements include search setup and execution, not compilation.

| Workload | Base 078c334 | Persistent AVL |
| --- | ---: | ---: |
| 1,500 expansions | 255.168 ms | 6.470 ms |
| 20,000 expansions | Not measured | 28.893 ms |

The 1,500-expansion median in this particular local run was about 39 times faster.
These are smoke timings, not JMH measurements or proof of a general speedup;
GC, warmup, machine, and branching patterns can affect them. The memory improvement
is structural (path copying); peak heap bytes were not measured.

## File format

Whitespace-separated fields, with comments beginning with `#`. Optional directives
`tapes`, `start`, `accept`, `reject` default to 1, q0, accept, reject. Each rule has
five fields: source state, read vector, target state, write vector, movement vector.
Every vector has exactly one element per tape. Symbols are Java UTF-16 code units;
a supplementary Unicode code point is therefore not a single tape symbol. Only
`L`, `R`, `S` are valid movements. The blank symbol is `_`.

Analysis reports unreachable states according to the **state graph**, ignoring symbol and
tape constraints. Structural reachability of accept is necessary but not sufficient for
acceptance. Rules originating from terminal states are reported but never executed.
