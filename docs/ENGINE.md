# Engine internals

## Responsibilities

| Component | Responsibility |
| --- | --- |
| `Engine.Definition` | Immutable transition table and arity invariants |
| `Engine.Tape` | Sparse, signed-address tape; ordered range rendering |
| `Engine.Machine` | Transition execution and reversible debugging |
| `ConfigurationSearch` | Canonical immutable configurations and BFS |
| `ProgramParser` | Two-pass .tm parsing, source-line diagnostics |
| `ProgramAnalysis` | Structural state graph and warnings |
| `Main` | Run, trace, search and analyze commands |

## Deterministic execution

A transition reads every head before selecting a rule. The engine validates the selected index,
counter and every next head before mutation. It saves previous symbols (if undo is enabled),
writes only changed symbols, moves the heads, and advances the control state.

The normal run loop performs one symbol-vector lookup per transition and skips construction of
debug trace records. The step API exposes the last transition through `lastTransition()`.
Undo restores the previous symbols, positions and control state. The journal capacity defaults
to historical unlimited behavior (up to Java's collection limits); an explicitly bounded
journal retains recent transitions only. Capacity zero disables it.

The tape is a TreeMap of nonblank cells. A window performs a range traversal and fills gaps
with underscores: O(log n + w + z), where n is occupied cells, w is window width and z is
occupied cells in that interval. Rendering is limited to 1,000,000 characters; the CLI falls
back to a small head-centered window for widely separated cells.

## Nondeterministic search

A vertex is the complete tuple of control state, every head position, and every nonblank cell
on every tape. Two configurations merge only when all these elements are equal. A cached
content hash avoids re-scanning unchanged maps for every head movement; equality still checks
the actual entries, so hash collisions cannot create false merges.

The queue is an append-only vertex list and an expansion cursor. Each new vertex stores its
first BFS parent and transition index. Unchanged tape contents are shared between successors,
while writes construct a new immutable map. The first dequeued accepting vertex yields a
shortest accepting path when the search has sufficient budgets. Replaying that path on a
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

Undefined transitions are nonaccepting dead ends in search. In single-machine execution they
remain an explicit UNDEFINED status. LIMIT does not prove rejection or solve the halting problem.

The two budgets constrain vertex counts, not total heap bytes; wide transition tables and large
tape snapshots can still use considerable memory. Graph bookkeeping is O(V + E) for V discovered
vertices and E recorded edges. Hashing and copying newly written tape contents add a cost
proportional to their size. BFS can grow exponentially with depth. These bounds do not make
exhaustive nondeterministic search tractable in general.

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
