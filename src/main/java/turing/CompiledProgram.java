package turing;

import java.util.*;
import static turing.Engine.*;

/**
 * Immutable, reusable transition program. Control states are dense integer IDs;
 * per-state open-addressed tables match primitive read vectors without allocating keys.
 */
public final class CompiledProgram {
    private final Definition definition;
    private final Map<String, Integer> ids;
    private final Table[] tables;
    private final int acceptId;
    private final int rejectId;

    private CompiledProgram(Definition definition) {
        this.definition = Objects.requireNonNull(definition);
        var names = new TreeSet<>(List.of(definition.start(), definition.accept(), definition.reject()));
        definition.rules().forEach((key, rules) -> {
            names.add(key.state());
            for (var rule : rules) names.add(rule.next());
        });
        var index = new HashMap<String, Integer>();
        for (String name : names) index.put(name, index.size());
        ids = Map.copyOf(index);
        acceptId = stateId(definition.accept());
        rejectId = stateId(definition.reject());

        int[] counts = new int[ids.size()];
        for (var key : definition.rules().keySet()) counts[stateId(key.state())]++;
        tables = new Table[ids.size()];
        for (int i = 0; i < tables.length; i++) {
            if (counts[i] != 0) tables[i] = new Table(counts[i]);
        }
        definition.rules().forEach((key, rules) -> {
            var read = new char[definition.tapes()];
            for (int i = 0; i < read.length; i++) read[i] = key.read().get(i);
            var destinations = new int[rules.size()];
            for (int i = 0; i < destinations.length; i++) destinations[i] = stateId(rules.get(i).next());
            tables[stateId(key.state())].insert(new Entry(read, rules, destinations));
        });
    }

    public static CompiledProgram compile(Definition definition) {
        return new CompiledProgram(definition);
    }

    public Definition definition() { return definition; }
    public int states() { return ids.size(); }
    public Machine newMachine(String input, int historyCapacity) {
        return Machine.fromCompiled(this, input, historyCapacity);
    }

    int stateId(String state) { return ids.getOrDefault(state, -1); }
    Status statusOf(int id) {
        return id == acceptId ? Status.ACCEPTED : id == rejectId ? Status.REJECTED : Status.RUNNING;
    }

    Entry lookup(int state, char[] read) {
        if (state < 0 || state >= tables.length || tables[state] == null) return Entry.EMPTY;
        return tables[state].find(read);
    }

    static final class Entry {
        static final Entry EMPTY = new Entry(new char[0], List.of(), new int[0]);
        private final char[] read;
        private final List<Rule> rules;
        private final int[] destinations;

        private Entry(char[] read, List<Rule> rules, int[] destinations) {
            this.read = read;
            this.rules = rules;
            this.destinations = destinations;
        }

        List<Rule> rules() { return rules; }
        int destination(int choice) { return destinations[choice]; }
    }

    private static final class Table {
        private final Entry[] slots;
        private final int mask;

        Table(int entries) {
            // Keep load <= 1/2; a failed lookup always encounters an empty slot.
            int size = 2;
            while (size / 2 < entries) size = Math.multiplyExact(size, 2);
            slots = new Entry[size];
            mask = size - 1;
        }

        private int slot(char[] read) {
            int hash = Arrays.hashCode(read);
            return (hash ^ (hash >>> 16)) & mask;
        }

        void insert(Entry entry) {
            int i = slot(entry.read);
            while (slots[i] != null) i = (i + 1) & mask;
            slots[i] = entry;
        }

        Entry find(char[] read) {
            int i = slot(read);
            while (slots[i] != null) {
                if (Arrays.equals(slots[i].read, read)) return slots[i];
                i = (i + 1) & mask;
            }
            return Entry.EMPTY;
        }
    }
}
