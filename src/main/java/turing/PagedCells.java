package turing;

import java.util.*;
import static turing.Engine.BLANK;

/**
 * Mutable sparse pages over signed 64-bit addresses. Lightly occupied pages use
 * sorted short offsets; crowded pages promote to a flat char array and demote
 * with hysteresis. Empty pages are immediately reclaimed.
 */
final class PagedCells {
    static final int PAGE_BITS = 8;
    static final int PAGE_SIZE = 1 << PAGE_BITS;
    private static final int MASK = PAGE_SIZE - 1;
    private static final int PROMOTE = 64;
    private static final int DEMOTE = 32;
    private final NavigableMap<Long, Page> pages = new TreeMap<>();
    private int occupied;

    private static final class Page {
        private short[] offsets = new short[4];
        private char[] symbols = new char[4];
        private char[] dense;
        private int size;

        char read(int offset) {
            if (dense != null) return dense[offset];
            int i = Arrays.binarySearch(offsets, 0, size, (short) offset);
            return i < 0 ? BLANK : symbols[i];
        }

        void write(int offset, char symbol) {
            if (dense != null) {
                char old = dense[offset];
                if (old == symbol) return;
                if (old == BLANK) size++;
                else if (symbol == BLANK) size--;
                dense[offset] = symbol;
                if (size <= DEMOTE) {
                    offsets = new short[Math.max(4, size)];
                    symbols = new char[offsets.length];
                    int i = 0;
                    for (int j = 0; j < PAGE_SIZE; j++) {
                        if (dense[j] != BLANK) {
                            offsets[i] = (short) j;
                            symbols[i++] = dense[j];
                        }
                    }
                    dense = null;
                }
                return;
            }
            int i = Arrays.binarySearch(offsets, 0, size, (short) offset);
            if (i >= 0) {
                if (symbol != BLANK) symbols[i] = symbol;
                else {
                    System.arraycopy(offsets, i + 1, offsets, i, size - i - 1);
                    System.arraycopy(symbols, i + 1, symbols, i, size - i - 1);
                    size--;
                }
                return;
            }
            if (symbol == BLANK) return;
            i = -i - 1;
            if (size == offsets.length) {
                offsets = Arrays.copyOf(offsets, Math.min(PROMOTE, size * 2));
                symbols = Arrays.copyOf(symbols, offsets.length);
            }
            System.arraycopy(offsets, i, offsets, i + 1, size - i);
            System.arraycopy(symbols, i, symbols, i + 1, size - i);
            offsets[i] = (short) offset;
            symbols[i] = symbol;
            if (++size == PROMOTE) {
                dense = new char[PAGE_SIZE];
                Arrays.fill(dense, BLANK);
                for (int j = 0; j < size; j++) dense[offsets[j]] = symbols[j];
                offsets = null;
                symbols = null;
            }
        }

        Page copy() {
            var result = new Page();
            result.offsets = offsets == null ? null : offsets.clone();
            result.symbols = symbols == null ? null : symbols.clone();
            result.dense = dense == null ? null : dense.clone();
            result.size = size;
            return result;
        }

        int firstOffset() {
            if (dense == null) return offsets[0];
            for (int i = 0; i < PAGE_SIZE; i++) if (dense[i] != BLANK) return i;
            throw new IllegalStateException("Empty page");
        }

        int lastOffset() {
            if (dense == null) return offsets[size - 1];
            for (int i = PAGE_SIZE - 1; i >= 0; i--) if (dense[i] != BLANK) return i;
            throw new IllegalStateException("Empty page");
        }

        void forEach(long base, CellConsumer consumer) {
            if (dense != null) {
                for (int i = 0; i < PAGE_SIZE; i++)
                    if (dense[i] != BLANK) consumer.accept(base | i, dense[i]);
            } else {
                for (int i = 0; i < size; i++) consumer.accept(base | offsets[i], symbols[i]);
            }
        }
    }

    @FunctionalInterface private interface CellConsumer {
        void accept(long address, char symbol);
    }

    int size() { return occupied; }
    int pageCount() { return pages.size(); }
    long densePages() { return pages.values().stream().filter(p -> p.dense != null).count(); }

    char read(long address) {
        var page = pages.get(address >> PAGE_BITS);
        return page == null ? BLANK : page.read((int) address & MASK);
    }

    void write(long address, char symbol) {
        long key = address >> PAGE_BITS;
        Page page = pages.get(key);
        if (page == null) {
            if (symbol == BLANK) return;
            page = new Page();
            pages.put(key, page);
        }
        int before = page.size;
        page.write((int) address & MASK, symbol);
        occupied += page.size - before;
        if (page.size == 0) pages.remove(key);
    }

    long firstAddress() {
        var e = pages.firstEntry();
        return (e.getKey() << PAGE_BITS) | e.getValue().firstOffset();
    }
    long lastAddress() {
        var e = pages.lastEntry();
        return (e.getKey() << PAGE_BITS) | e.getValue().lastOffset();
    }

    void render(long start, long last, char[] buffer) {
        pages.subMap(start >> PAGE_BITS, true, last >> PAGE_BITS, true).forEach((key, page) ->
                page.forEach(key << PAGE_BITS, (address, symbol) -> {
                    if (address >= start && address <= last) buffer[(int) (address - start)] = symbol;
                }));
    }

    Map<Long, Character> snapshot() {
        var result = new HashMap<Long, Character>();
        pages.forEach((key, page) -> page.forEach(key << PAGE_BITS, result::put));
        return Map.copyOf(result);
    }

    PagedCells copy() {
        var result = new PagedCells();
        pages.forEach((key, page) -> result.pages.put(key, page.copy()));
        result.occupied = occupied;
        return result;
    }
}
