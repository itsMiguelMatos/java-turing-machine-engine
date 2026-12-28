# Architecture laboratory — v0.3

The existing Turing definition, tape, trace, undo, checkpoint and BFS contracts remain
available. New representations are internal implementation details unless explicitly
exposed as library APIs. The original .tm format is unchanged.

## Compiled transition program

`CompiledProgram.compile(definition)` assigns stable dense integer state IDs using
sorted names and builds a separate open-addressed table for each outgoing state.
Keys contain primitive UTF-16 read vectors. Each lookup compares the exact vector;
hash collisions do not change transition selection. Tables have load at most one
half, so a miss encounters an empty slot. Each entry retains the original ordered
rule alternatives and precomputed destination IDs.

Machine instances have a reusable read buffer, mutable tapes and a private undo
journal. Compiled programs are immutable and can be reused across independent
machines and threads; machine instances themselves are not thread-safe.
The BFS also uses compiled state IDs. On a normal deterministic transition without
trace or undo, lookup creates neither a Key nor a boxed symbol list. Debugging
takes an independent symbol snapshot when needed.

Expected lookup complexity is O(k) for k tapes with a well-distributed hash;
adversarial collisions can require scanning the table. Compilation has a one-time
cost and may make very small, one-off runs slower. Call `compiled.newMachine`
to amortize it over repeated executions.

## Adaptive page memory

| Property | Representation |
| --- | --- |
| Address | Signed 64-bit cell index |
| Page index | Arithmetic shift right by 8 |
| Offset | Low 8 bits, 0 through 255 |
| Sparse page | Sorted short offsets and char symbol arrays |
| Promote | At 64 occupied cells |
| Demote | At 32 or fewer occupied cells |
| Empty page | Removed immediately |

The hysteresis avoids converting representation repeatedly around one threshold.
A page's dense array stores blanks internally; a logical snapshot includes only
nonblank cells. Signed shifts and bitwise reconstruction preserve negative
addresses, including Long.MIN_VALUE and Long.MAX_VALUE. The ordered page map
costs O(log(p + 1)) for p occupied pages, plus work inside a fixed-size page.
Dense reads and writes are O(1) inside a page. Sparse insertion and deletion may
shift entries, but this is bounded by the promotion threshold. A tape with very
widely scattered single cells may have more overhead per cell than a simple map.

The nondeterministic search still uses immutable path-copying AVL trees. Mutable
pages must not be shared between configurations because branch writes would
then contaminate siblings. Checkpoints and public tape copies are independent.

## Ordered parallel search

The coordinator dequeues a configuration and looks up its ordered rule list.
It submits at most `workers` immutable successor constructions at a time and
does not schedule more than the remaining attempted-transition budget.
Each worker computes a complete successor independently. Only the coordinator
mutates the visited map, graph edges, frontier, counters and parent links; futures
are consumed in original rule order.

Therefore the sequential and parallel APIs produce the same ordering, exact
deduplication, shortest accepting witness (when found), stopping reason,
expansion/discovery counts and transition count. A fixed pool is closed on return.
Worker count must be 1–64; one is sequential. This is sibling-level parallelism,
not a distributed or frontier-wide scheduler. Small rule lists and cheap
successors may lose performance from thread synchronization. There is no claim
that parallelism solves exponential search growth.

## Checkpoint format TMCP v1

The caller must provide the original `Definition` when loading. The definition
is fingerprinted by a canonical SHA-256 serialization of tape count, states,
sorted read keys and the **ordered** rule alternatives. A reordering of unrelated
map entries does not affect the fingerprint, but changing the order of alternatives does.

All integers are big-endian. Strings are a signed 32-bit length followed by
that many unsigned 16-bit Java character code units.

| Field | Encoding |
| --- | --- |
| Magic | 4 bytes: ASCII TMCP |
| Version | 4 bytes: 1 |
| Definition fingerprint | 32 bytes |
| State | Length-prefixed UTF-16 code units |
| Step count | 8-byte signed long |
| Internal status | 1 byte: 0 running, 1 accepted, 2 rejected, 3 undefined |
| Tape count | 4-byte signed int |
| Per tape | 8-byte signed head, 4-byte cell count, sorted cells |
| Per cell | 8-byte signed address, 2-byte symbol |
| Trailer | 32-byte SHA-256 of all preceding bytes |

Loading validates the checksum, supplied definition, version, state/status,
lengths, tape/cell counts, duplicate addresses, absence of blank stored cells,
and no trailing data. Default load limits are 64 MiB of file bytes and 1,000,000
nonblank cells; callers may override them with `CheckpointIO.Limits`.
The loader reads the bounded file into memory and builds independent maps;
the file limit is not a JVM heap-byte guarantee. SHA-256 detects corruption,
not malicious modification by someone able to recompute the checksum.
There is no Java object deserialization, encryption, signature or trust claim.

Saving streams to a sibling temporary file before replacing the destination.
An atomic move is requested when supported; otherwise replacement is non-atomic.
The operation is not a filesystem crash-durability guarantee. Undo history and
debug records are intentionally excluded, and checkpoints do not preserve an
in-progress BFS frontier. The CLI will not replace the original machine definition.

## Stored-program VM

This educational VM is a separate computational model, not a different mode
that silently changes Turing semantics. Its memory contains up to 1,000,000
signed 64-bit words, with one program counter and one accumulator.
The high 8 bits identify the opcode; the remaining 56 bits form a signed operand.
Data words are full signed 64-bit integers. All memory is shared, including code:
a STORE may rewrite an instruction.

| Opcode | Meaning |
| --- | --- |
| HALT | Stop normally |
| LDI n | AC = immediate n |
| LOAD a | AC = memory[a] |
| STORE a | memory[a] = AC |
| ADD/SUB/MUL/DIV/MOD a | Arithmetic using memory[a] |
| JMP a | Set PC to address a |
| JZ a / JNEG a | Branch if AC is zero / negative |

The assembler supports labels, .word, comments prefixed with #, and decimal
signed operands. Labels are zero-based word addresses. A faulty instruction (invalid opcode, invalid address, overflow or division by zero) leaves PC, AC,
memory and completed-instruction count unchanged; status becomes FAULT.
The instruction budget is resumable and counts completed instructions including HALT.
A fall-through past memory faults on the next fetch. Untaken conditional
branches do not validate their target, because that target is not accessed.

`compare-increment` verifies one equivalent workload using the classical
binary increment table and a four-instruction stored-program implementation.
The supplied binary input must represent a nonnegative signed 64-bit integer
below Long.MAX_VALUE. Both sides must halt successfully and their numeric
results must equal input + 1. There is no general compiler between models;
step and instruction counts are descriptive, not a hardware speed comparison.

## Verification

The dependency-free suite executes randomized differential transitions against
an independent map-based oracle, tests sparse/dense page conversion and full
signed addresses, compares serial/parallel BFS metrics and witness checkpoints,
validates disk checkpoint round trips and malformed formats, tests VM faults
and self-modifying code, and checks numeric equivalence for 256 inputs.
These are executable invariants and regression tests, not a mathematical proof
of correctness or a formal model checker.

## Local smoke timings

The existing EngineBenchmark was run unchanged against the merged base
(6c9314e) and the candidate. Java 21.0.13.1, amd64, -Xms128m -Xmx512m,
100,000 transitions/expansions, two warmups and five timed samples per workload,
separate JVM processes. Each median includes machine/search construction.

| Workload | Base | Candidate | Base / candidate |
| --- | ---: | ---: | ---: |
| Blank scan, no undo | 4.114 ms | 2.544 ms | 1.62x |
| Blank scan, undo | 5.605 ms | 5.526 ms | 1.01x |
| Write scan, no undo | 15.942 ms | 6.460 ms | 2.47x |
| BFS, moving blank head | 46.075 ms | 36.278 ms | 1.27x |

These are single-environment smoke medians, not statistical confidence
intervals, universal speed promises or measured peak heap reductions.
The optional JMH suite supplies fork-based workloads and can report
allocation via `-prof gc`; Maven and JMH were not available locally.
The CI workflow includes a Linux JMH packaging and short execution check.
