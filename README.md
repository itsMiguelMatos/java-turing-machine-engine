# Java Turing Machine Engine

A configurable computational engine for studying formal machines without hardcoding their transition tables into Java. The runtime uses a sparse, bidirectional tape and supports deterministic, multi-tape and bounded nondeterministic execution.

## Build and execute

Requires JDK 21 and Maven.

```sh
mvn clean verify
java -jar target/engine.jar examples/increment.tm 1011 100
```

Expected output: ACCEPTED, tape contents 1100.

## Formal model

A deterministic machine is defined by M = (Q, Σ, Γ, δ, q₀, qₐ, qᵣ). The transition function δ(q,a) = (q',b,d) maps a state and scanned symbol to a new state, replacement symbol and head movement. For multiple tapes, the scanned symbols, writes and movements become vectors.

The runtime uses an implicit alphabet derived from the supplied rules and input; it does not independently validate a declared alphabet.

```mermaid
flowchart TD
 A[Machine definition and input] --> B[Parse transition rules]
 B --> C[Validate tape arity]
 C --> D[Initialize sparse tapes and state]
 D --> E{Terminal state?}
 E -->|Yes| Z[Return result]
 E -->|No| F{Budget exhausted?}
 F -->|Yes| Y[Return LIMIT]
 F -->|No| G[Read symbol vector]
 G --> H[Lookup state and symbol vector]
 H --> I{Rule exists?}
 I -->|No| X[Return UNDEFINED]
 I -->|Yes| J[Save previous state and symbols]
 J --> K[Write symbols on all tapes]
 K --> L[Move each head]
 L --> M[Update state and transition count]
 M --> E
```

## Binary increment: worked example

The machine first scans to the rightmost blank, then propagates a carry toward the left. An encountered zero becomes one; an encountered one becomes zero and the carry continues. If the carry reaches the left blank, a new leading one is written.

| State | Read | Next | Write | Move |
|---|---|---|---|---|
| q0 | 0 | q0 | 0 | R |
| q0 | 1 | q0 | 1 | R |
| q0 | _ | carry | _ | L |
| carry | 1 | carry | 0 | L |
| carry | 0 | accept | 1 | S |
| carry | _ | accept | 1 | S |

The example 1011 becomes 1100 in eight transitions. The underscore represents the blank symbol.

## Engineering decisions

| Component | Implementation | Rationale |
|---|---|---|
| Tape | TreeMap indexed by signed long | Sparse storage; blank cells consume no entries |
| Transition table | HashMap keyed by state and read vector | Direct rule lookup |
| Reverse execution | Stack of previous symbols, state and movements | Undo without copying the entire tape |
| Nondeterministic search | Breadth-first queue of independent configurations | Explore finite accepting paths without committing to one branch |
| Execution budget | Explicit transition or expansion limit | Bound execution without claiming to solve the halting problem |

For k tapes and n stored cells per tape, one deterministic transition costs approximately O(k log n), excluding rendering and history allocation. Nondeterministic search can grow exponentially with depth. Tape indices are bounded by Java long, so this is a practical simulator rather than physically infinite storage.

## Definition format

Each rule is written as five whitespace-separated fields:

```
state read next write moves
```

Use L, R or S for left, right or stationary. For two tapes, a rule such as `q0 1_ accept 11 SR` reads one and blank, writes one on both tapes and moves the second head right. Multiple rules with the same key enable nondeterministic search; append `search` after the CLI budget to select it.

## Verification and scope

JUnit tests cover binary increment, reverse execution, bounded loops, branching and multiple tapes. Run Maven to verify locally. No measured benchmark results are claimed.

This initial implementation provides a configurable interpreter, not a formally encoded universal Turing machine running on its own simulated tape. REST endpoints, a graphical debugger and JMH benchmarks are not included in this release.
