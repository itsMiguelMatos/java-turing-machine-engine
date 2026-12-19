# Turing machine implemented in Java

<p align="center"><a href="README.md"><img src="docs/lang-en-en.svg" alt="English" width="160"></a> <a href="README.pt-BR.md"><img src="docs/lang-pt-en.svg" alt="Português (Brasil)" width="160"></a></p>

`Java 21` · `Maven` · `Theory of Computation`

> The program is the transition table. The Java code is the machine that executes it.

A small computational model built around a question: how much machinery is actually necessary to execute a program? Here there is no instruction set, stack pointer or arithmetic unit. There is a tape, a head and a finite set of rules.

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

These are abbreviated declarations from [Engine.java](src/main/java/turing/Engine.java). A hash map associates each key with its possible rules. A list of rules rather than a single rule makes nondeterministic execution possible without changing the representation of a machine.

![Anatomy of one transition](docs/tape-transition-en.svg)

The diagram follows step 5 to step 6 of the binary increment trace. The highlighted cell moves from address 3 to address 2 after the write.

The lookup is performed before any mutation. In `Machine.step(int choice)`, the selected rule is retrieved from the list returned by `choices()`. The previous symbols and movements are pushed onto the history stack before writing. Each tape is then written and moved; only after that loop does the machine assign the next state and increment its transition counter.

The distinction matters when extending the engine: all symbols used to select a multi-tape rule must come from the configuration before any tape changes. Otherwise the rule could depend on the order in which tapes are processed.

The formal alphabet is implicit in this version. The parser checks tape arity but does not enforce a separately declared alphabet.

## Memory is not an array

An array would impose an arbitrary tape size and require shifting or reallocating data when the head moves past its left boundary. The tape instead stores nonblank cells in a TreeMap indexed by signed long values.

```text
Logical address space

 ... -3   -2   -1    0    1    2    3 ...
      _    A    _    1    0    _    B

Physical entries

 {-2: A, 0: 1, 1: 0, 3: B}
```

Reading an absent address returns a blank. Writing a blank removes the corresponding entry. Moving the head does not allocate a cell.

For n stored cells, a tape lookup or write costs O(log n). With k tapes, the tape operations of a transition cost O(k log n), assuming comparable tape sizes. This excludes rendering, rule lookup and journal allocation. The address space is finite in practice because the head uses a Java long.

### Reversing a transition

The engine records the previous state, overwritten symbols and movement directions. To undo an operation, it reverses the movements and restores the original symbols.

For the illustrated carry transition, undo first moves the head from address 2 back to address 3, writes the saved symbol 1, restores the state carry and decrements the counter. A stationary move requires no head adjustment.

This avoids storing a full copy of the tape for every deterministic step. The tradeoff is a journal whose size grows with the number of transitions.

## When there is more than one possible rule

```text
Depth 0       initial configuration
                    /       \\
Depth 1         rule 0     rule 1
                  |         /   \\
Depth 2         reject   accept  pending
```

The queue expands configurations in increasing depth, rather than following a single branch indefinitely.

The nondeterministic executor uses breadth-first search. Each branch receives its own copy of the tapes, so a write in one branch cannot modify another. Breadth-first traversal can find an accepting configuration at finite depth, provided the expansion budget is sufficient.

The cost is memory: the frontier may grow exponentially. A budget exhaustion is reported as LIMIT, not as proof that the input is rejected or that the machine will never halt.

## Running the code

Requires JDK 21 and Maven.

```sh
mvn clean verify
java -jar target/engine.jar examples/increment.tm 1011 100
```

Expected result, derived from the trace above:

```text
ACCEPTED steps=8 state=accept
tape 0: 1100 head=1
```

The last argument is a transition budget. Append `search` to use nondeterministic exploration instead.

| File | Responsibility |
| :--- | :--- |
| [Engine.java](src/main/java/turing/Engine.java) | Tape, rules, machine state, reverse execution and branching |
| [Main.java](src/main/java/turing/Main.java) | Definition parser and command-line entry point |
| [EngineTest.java](src/test/java/turing/EngineTest.java) | Increment, undo, execution limits, branching and multiple tapes |

## Notes on the current implementation

The engine interprets configurable transition tables. It is not yet a universal Turing machine encoded as a transition table on its own tape. There is no REST service, graphical debugger or measured performance benchmark in this revision.

The JUnit suite is included; its execution has not yet been verified. The examples above are worked traces, not captured terminal output.

A general halting detector is deliberately absent. An execution budget is a resource constraint, not a solution to the halting problem.

## Interpreting termination and diagnostics

ACCEPTED and REJECTED correspond to designated terminal states. UNDEFINED means the state and scanned symbols have no matching rule; it is distinct from formal rejection. LIMIT is returned by run when the budget is exhausted without changing the internal RUNNING status, so another call can resume execution.

Nondeterministic search uses a different budget: configurations removed from the queue, rather than transitions along one branch. These two counters are not directly comparable.
