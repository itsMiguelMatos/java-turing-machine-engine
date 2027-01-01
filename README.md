# Turing machine implemented in Java

<p align="center"><a href="README.md"><img src="docs/lang-en-en.svg" alt="English" width="160"></a> <a href="README.pt-BR.md"><img src="docs/lang-pt-en.svg" alt="Português (Brasil)" width="160"></a></p>

`Java 21` · `Web Lab + Swing` · `Theory of Computation` · `v0.6.0`

[![Java engine CI](https://github.com/itsMiguelMatos/java-turing-machine-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/itsMiguelMatos/java-turing-machine-engine/actions/workflows/ci.yml)

> The program is the transition table. The Java code is the machine that executes it.

A small computational model built around a question: how much machinery is actually necessary to execute a program? The classical model has no instruction set, stack pointer or arithmetic unit: only a tape, a head and finite rules. Version 0.3 adds a separate stored-program accumulator machine to compare the two models without changing Turing semantics.

## Interactive laboratory

[Windows x64 portable release with Java](https://github.com/itsMiguelMatos/java-turing-machine-engine/releases/latest). Extract everything, open **INICIAR.bat** and keep the console open. The browser connects to 127.0.0.1 with no internet requirement. Copy the printed URL if needed. Stop with Ctrl+C.

Increment `111` to see the carry write at address −1. Increment `1011` to obtain `1100` in eight transitions. The viewport follows the head in either direction. The mathematical tape is unbounded, while Java uses signed long addresses and finite memory.

Java computes a trace and the browser replays and reverses changes. The web view supports up to eight tapes, 256 input symbols and 100,000 transitions per session. The + 5 000 button extends the budget without resetting the current configuration. Mechanical audio is synthesized per transition with adjustable volume. The journal displays the latest 300 filtered events. Select a rule and step at a branch. BFS searches for a shortest accepting path from the original input within independent resource limits. CPU comparison is restricted to binary increment. A budget cannot prove nontermination.

## Formal definition and comparison

Q is derived from the distinguished states and transition endpoints. The paired directives `sigma` and `gamma` declare the input and tape alphabets. The engine validates Σ ⊆ Γ, requires the blank in Γ but not Σ, and validates input, reads and writes. Alphabet metadata participates in checkpoint fingerprints.

```text
tapes 1
sigma 01
gamma 01_
start q0
accept accept
reject reject
q0 0 accept 1 S
q0 1 accept 0 S
```

S keeps the head stationary. Transition tables may be partial and nondeterministic. Multi-tape transitions read and write vectors of symbols. Comparison reports EQUIVALENT, DIFFERENT or INCONCLUSIVE for the particular input. A bounded run provides no general proof of equivalence or termination. Transition and instruction counts are not speed measurements.

## Run it in seconds

[**Download the latest release**](https://github.com/itsMiguelMatos/java-turing-machine-engine/releases) · [Source ZIP](https://github.com/itsMiguelMatos/java-turing-machine-engine/archive/refs/heads/main.zip)

| Distribution | How to start | Requirements |
| --- | --- | --- |
| Windows x64 portable | Extract the ZIP, double-click `INICIAR.bat` | None beyond Windows x64; Java runtime included |
| Java 21 archive | Extract the ZIP, double-click `INICIAR.bat` or use the command below | Java 21 |
| Source ZIP | Extract, double-click `INICIAR.bat` (builds if necessary) | JDK 21; Maven optional |

On Linux/macOS, from the extracted Java archive: `java -jar engine.jar lab`. Use `menu` instead of `lab` for the interactive terminal. On Windows double-click `TERMINAL.bat` for the same menu. Keep the `examples/` folder beside the JAR and run from that directory.

The release workflow packages and smoke-tests both archives on Windows and publishes a versioned GitHub Release after a successful build. The Windows archive includes an unsigned launcher and a reduced Temurin Java runtime; it is not a Windows installer. Releases contain SHA-256 checksums.

### Swing debugger · `java -jar engine.jar gui`

The desktop debugger drives the **actual Java engine**, not a separate animation:

- Pick an example or open a local `.tm` definition.
- Set input and transition budget, then Reset / load.
- Run, pause, step, undo; change playback speed.
- Inspect the active head, signed tape addresses, state, transitions and occupied cells.
- Select individual rules at branch points; run a bounded BFS from the initial configuration without changing the debug cursor.
- Compare binary increment against the separate stored-program CPU. Counts are model-specific, not timing benchmarks.

The lab limits inputs to 256 symbols, definitions to 64 KiB, tapes to 8, and interactive execution to 10,000 transitions. BFS uses independent bounded exploration. The CLI and library remain available for larger experiments.

For developers on Windows, `COMPILAR.bat` builds `target/engine.jar` using JDK 21; `VALIDAR.bat` additionally runs the dependency-free regression suite. Maven remains supported for the full build.

## A computation on paper

Consider adding one to the binary number 1011. Java could do this with a single arithmetic expression, but that would defeat the purpose of this project. Instead, the machine must discover the end of the number and propagate the carry by reading and replacing individual symbols.

```text
                     direction of scan
                  ─────────────────────►

 address     -1     0     1     2     3     4
           ┌─────┬─────┬─────┬─────┬─────┬─────┐
 tape      │  _  │  1  │  0  │  1  │  1  │  _  │
           └─────┴─────┴─────┴─────┴─────┴─────┘
                    ▲
                 head = 0
                 state = q0
```

The entire program lives in [increment.tm](examples/increment.tm):

```text
q0      0    q0      0    R
q0      1    q0      1    R
q0      _    carry   _    L
carry   1    carry   0    L
carry   0    accept  1    S
carry   _    accept  1    S
```

Read each line from left to right: current state, scanned symbol, next state, replacement symbol and head movement.

The following trace is derived manually from those six rules.

| Step | State | Head | Tape (addresses 0–3) |
| ---: | :--- | ---: | :---: |
| 0 | q0 | 0 | 1011 |
| 1 | q0 | 1 | 1011 |
| 2 | q0 | 2 | 1011 |
| 3 | q0 | 3 | 1011 |
| 4 | q0 | 4 | 1011 |
| 5 | carry | 3 | 1011 |
| 6 | carry | 2 | 1010 |
| 7 | carry | 1 | 1000 |
| 8 | accept | 1 | 1100 |

Notice that the machine never converts the input to an integer. It does not even need to know that the symbols represent a number.

## From a mathematical rule to a Java operation

The conventional definition is a seven-tuple:

$$
M=(Q,\Sigma,\Gamma,\delta,q_0,q_a,q_r)
$$

The interesting part for this implementation is the transition function:

$$
\delta(q,a)=(q',b,d)
$$

For multiple tapes, the single symbol and movement become vectors. The implementation uses two Java records to express that relationship directly.

```java
record Key(String state, List<Character> read) {}
record Rule(String next, List<Character> write, List<Move> moves) {}
```

These are abbreviated declarations from [Engine.java](src/main/java/turing/Engine.java). The immutable definition maps each key to its possible rules. At execution time a compiled program resolves control states to integer IDs and uses primitive read-vector hash tables. A list of rules rather than a single rule makes nondeterministic execution possible without changing the representation of a machine.

![Anatomy of one transition](docs/tape-transition-en.svg)

The diagram follows step 5 to step 6 of the binary increment trace. The highlighted cell moves from address 3 to address 2 after the write.

The lookup is performed before any mutation. In `Machine.step(int choice)`, the selected rule is retrieved from the list returned by `choices()`. When undo is enabled, the previous symbols and movements are pushed onto the history journal before writing. Each tape is then written and moved; only after that loop does the machine assign the next state and increment its transition counter.

The distinction matters when extending the engine: all symbols used to select a multi-tape rule must come from the configuration before any tape changes. Otherwise the rule could depend on the order in which tapes are processed.

The optional paired directives `sigma` and `gamma` declare the formal alphabets and enable input and transition validation. Legacy definitions without these directives remain supported.

## Memory is not an array

An array would impose an arbitrary tape size and require shifting or reallocating data when the head moves past its left boundary. The mutable tape instead indexes allocated 256-cell pages by signed long addresses. Sparse pages use sorted offsets; crowded pages promote to dense arrays, then demote when occupancy falls. The search engine retains its separate persistent AVL representation.

```text
Logical address space

 ... -3   -2   -1    0    1    2    3 ...
      _    A    _    1    0    _    B

Physical entries

 {-2: A, 0: 1, 1: 0, 3: B}
```

Reading an absent address returns a blank. Writing a blank removes the corresponding entry. Moving the head does not allocate a cell.

For p allocated pages, tape lookup uses O(log(p + 1)) page indexing plus bounded work inside a 256-cell page. With k comparable tapes, transition memory operations cost O(k log(p + 1)) plus bounded per-page work. This excludes rendering, rule lookup and journal allocation. The address space is finite in practice because the head uses a Java long.

### Reversing a transition

The engine records the previous state, overwritten symbols and movement directions. To undo an operation, it reverses the movements and restores the original symbols.

For the illustrated carry transition, undo first moves the head from address 2 back to address 3, writes the saved symbol 1, restores the state carry and decrements the counter. A stationary move requires no head adjustment.

This avoids storing a full copy of the tape for every deterministic step. The journal can be bounded to the latest N transitions, or disabled for long continuous runs. The default Java constructor retains the historical unlimited journal.

## When there is more than one possible rule

```text
Depth 0       initial configuration
                    /       \\
Depth 1         rule 0     rule 1
                  |         /   \\
Depth 2         reject   accept  pending
```

The queue expands configurations in increasing depth, rather than following a single branch indefinitely.

The nondeterministic executor uses breadth-first search. Each branch uses immutable snapshots. Tape contents use a persistent AVL tree: unchanged subtrees are shared, and each write creates only O(log n) new nodes for n occupied cells. Exact configuration deduplication and cached content hashes avoid repeated expansion without confusing convergent branches with cycles. Breadth-first traversal returns a shortest accepting path if the budgets suffice.

The cost is memory: the frontier may grow exponentially. Separate expansion, discovery and attempted-transition budgets constrain dequeued configurations, stored configurations and rule applications respectively. A complete graph is checked for real directed cycles using Kahn’s algorithm. The accepted witness is replayable and reversible, not just a final tape snapshot.

## Running the code

Requires JDK 21 and Maven.

```sh
mvn clean verify
java -jar target/engine.jar examples/increment.tm 1011 100
```

Verified result:

```text
ACCEPTED steps=8 state=accept
tape 0: 1100 head=1
```

The last argument is a transition budget. Additional commands are available:

```sh
# Inspect every executed transition.
java -jar target/engine.jar examples/increment.tm 1011 100 trace

# Explore branches: up to 100 expansions, 500 discoveries and 2,000 rule attempts.
java -jar target/engine.jar examples/branching.tm "" 100 search 500 2000

# Run with an occupied-cell ceiling across all tapes.
java -jar target/engine.jar examples/copy.tm 1011 100 bounded 8

# Static diagnostics, without executing a machine.
java -jar target/engine.jar analyze examples/palindrome.tm
```

| Example | Purpose | Input |
| :--- | :--- | :--- |
| [increment.tm](examples/increment.tm) | Binary increment | `1011` → `1100` |
| [copy.tm](examples/copy.tm) | Copy to a second tape | `101` |
| [palindrome.tm](examples/palindrome.tm) | Recognize binary palindromes | `1001` |
| [branching.tm](examples/branching.tm) | An accepting path alongside a cycle | empty |
| [convergence.tm](examples/convergence.tm) | Branch convergence without a cycle | empty |
| [loop.tm](examples/loop.tm) | A genuine exact-configuration cycle | empty |

### Library API

```java
var definition = ProgramParser.parse(Files.readAllLines(Path.of("examples/increment.tm")));
var machine = new Engine.Machine(definition, "1011", 32); // retain 32 undo entries
machine.step(0);
machine.lastTransition().ifPresent(System.out::println);
machine.undo();
machine.run(100);
System.out.println(machine.tape(0).contents());

var report = Engine.search(definition, "1011", new Engine.SearchOptions(100, 500, 2000));
System.out.println(report.reason());
System.out.println(report.path());
System.out.println(report.transitionsExamined());

var bounded = new Engine.Machine(definition, "1011", 32);
var run = bounded.runBounded(new Engine.RunOptions(100, 8));
System.out.println(run.reason());
```

### Checkpoints and independent execution

```java
var machine = new Engine.Machine(definition, "1011", 32);
machine.step(0);
var checkpoint = machine.checkpoint();
var fork = Engine.Machine.resume(checkpoint, 32);
fork.run(100);
```

A checkpoint captures the definition, state, transition count, status, tape heads and nonblank cells. Its maps and lists are immutable. Resuming copies the tape contents into an independent machine with a fresh undo journal; transitions before the checkpoint cannot be undone in that machine. A versioned binary checkpoint can also be saved or loaded with CheckpointIO; the file is checksummed and bound to the supplied definition by its canonical SHA-256 fingerprint. Capturing and restoring them requires storage proportional to the number of nonblank cells; they are not constant-time copy-on-write snapshots.

### Architecture lab

```mermaid
flowchart LR
  A[.tm definition] --> B[CompiledProgram]
  B --> C[Deterministic execution]
  B --> D[Exact configuration BFS]
  C --> E[Adaptive paged tape]
  D --> F[Persistent AVL tape]
  D --> G[Ordered parallel successors]
  C --> H[.tmcp checkpoint]
  I[.vm assembly] --> J[Stored-program CPU]
  C --> K[Model comparison]
  J --> K
```

```sh
# Parallel sibling construction, preserving sequential BFS order and limits
java -jar target/engine.jar examples/branching.tm "" 100 parallel-search 500 2000 4

# Save after three transitions, then continue in another process
java -jar target/engine.jar checkpoint examples/increment.tm 1011 3 saved.tmcp
java -jar target/engine.jar resume examples/increment.tm saved.tmcp 100

# Run the teaching ISA and compare a binary-increment workload
java -jar target/engine.jar vm examples/increment.vm
java -jar target/engine.jar compare-increment examples/increment.tm 1011 100
```

The stored-program CPU uses a project-specific signed 64-bit word ISA, a program counter,
an accumulator and unified code/data memory. The example compares numeric results
under a limited signed range, not arbitrary programs or equivalent machine-level operation costs.
The parallel option builds siblings in bounded batches; narrow searches may be slower due
to worker overhead. See [architecture and format details](docs/ARCHITECTURE.md).

```java
var compiled = CompiledProgram.compile(definition);
var independent = compiled.newMachine("1011", 0);
independent.run(100);
CheckpointIO.save(Path.of("saved.tmcp"), independent.checkpoint());
var restored = Engine.Machine.resume(CheckpointIO.load(Path.of("saved.tmcp"), definition), 0);
var parallel = Engine.searchParallel(definition, "1011",
        new Engine.SearchOptions(100, 500, 2000), 4);
```

### Verification and performance

Run `mvn clean verify` for the JUnit suite, including the expanded regression harness. On a JDK 21 installation without Maven, run `bash scripts/verify.sh` (Linux, macOS or Git Bash). It compiles the engine with strict warnings and executes deterministic, randomized and exhaustive regressions. The standalone suite passed 142,382 checks in the development environment; Maven/JUnit execution is delegated to the CI workflow.

For a reproducible local smoke benchmark after Maven compilation:

```sh
java -cp "target/classes:target/test-classes" turing.EngineBenchmark 100000
```

On Windows use a semicolon rather than a colon in the classpath. The harness warms up each workload and reports the median of five timed samples; it is not a JMH benchmark or a cross-machine speed guarantee.

The write-heavy search benchmark isolates a machine that writes one new cell per configuration:

```sh
java -Xms128m -Xmx512m -cp "target/classes:target/test-classes" turing.SearchWriteBenchmark 1500
```

See [benchmark method and measured comparison](docs/ENGINE.md#write-heavy-search-benchmark) for the earlier persistent-tree improvement and [0.3 benchmark results](docs/ARCHITECTURE.md#local-smoke-timings) for compiled transitions and page memory.

The optional JMH profile provides forked throughput tests and GC allocation profiling:

```sh
mvn -Pjmh -DskipTests package
java -jar target/engine-benchmarks.jar -prof gc
```

JMH measures batches per second (each batch runs the parameterized number of transitions).
The regular engine does not require JMH dependencies.

| File | Responsibility |
| :--- | :--- |
| [Engine.java](src/main/java/turing/Engine.java) | Tape, rules, machine state, reverse execution and branching |
| [CompiledProgram.java](src/main/java/turing/CompiledProgram.java) | Numeric states and allocation-free read-vector matching |
| [PagedCells.java](src/main/java/turing/PagedCells.java) | Adaptive mutable memory pages |
| [CheckpointIO.java](src/main/java/turing/CheckpointIO.java) | Versioned, bounded disk checkpoint loading |
| [StoredProgramMachine.java](src/main/java/turing/StoredProgramMachine.java) | Independent stored-program CPU |
| [PersistentCells.java](src/main/java/turing/PersistentCells.java) | Immutable sparse AVL tree with structural sharing |
| [ConfigurationSearch.java](src/main/java/turing/ConfigurationSearch.java) | Canonical configuration graph, BFS, exact cycle check, witness replay |
| [ProgramParser.java](src/main/java/turing/ProgramParser.java) | Source-aware .tm parser |
| [ProgramAnalysis.java](src/main/java/turing/ProgramAnalysis.java) | Structural state-graph diagnostics |
| [Main.java](src/main/java/turing/Main.java) | Command-line entry point |
| [RegressionSuite.java](src/test/java/turing/RegressionSuite.java) | Dependency-free regression checks |
| [EngineBenchmark.java](src/test/java/turing/EngineBenchmark.java) | Reproducible smoke benchmark |

See [engine internals](docs/ENGINE.md) for implementation details, complexity, guarantees and limitations.

## Notes on the current implementation

The engine interprets configurable transition tables. It is not yet a universal Turing machine encoded as a transition table on its own tape. There is no REST service. The desktop debugger and trace command inspect the same engine; the desktop is intentionally bounded for teaching and demonstrations. The included benchmark reports local timings without claiming universal performance gains.

A general halting detector is deliberately absent. An execution budget is a resource constraint, not a solution to the halting problem.

## Interpreting termination and diagnostics

ACCEPTED and REJECTED correspond to designated terminal states. UNDEFINED means the state and scanned symbols have no matching rule; it is distinct from formal rejection. LIMIT is returned by run when the budget is exhausted without changing the internal RUNNING status, so another call can resume execution.

Nondeterministic search counts configurations removed from the queue and reports separately how many configurations were discovered and the peak frontier. The legacy Java search overload retains the expansion-only budget; the detailed overload accepts up to three bounds. The two-argument SearchOptions constructor keeps the original unlimited rule-attempt budget. The CLI defaults discovery to max(1024, 4 × expansion limit), capped at Integer.MAX_VALUE, and attempted transitions to max(1024, 64 × expansion limit). A transition budget counts each examined alternative, even if it leads to an already known or discarded configuration. A truncated search may return TRANSITION_LIMIT before dequeuing an accepting vertex.

Deterministic `runBounded` adds a separate occupied-cell ceiling across all tapes (including input), alongside a per-call transition budget. CELL_LIMIT returns before any blocked transition is applied; the machine remains resumable. A cell transfer between tapes is checked by its net occupancy change. Neither the cell ceiling nor the search budgets are a guarantee about heap bytes; input allocation and undo history are separate costs.

A repeated configuration is not itself a proof of a cycle. Fully explored acyclic graphs without acceptance return REJECTED / EXHAUSTED; fully explored graphs with a cycle return LIMIT / REACHABLE_CYCLE. A truncated search returns a resource-limit reason instead. Undefined branches count as nonaccepting dead ends. The discovery limit bounds configurations, **not bytes of heap**.
