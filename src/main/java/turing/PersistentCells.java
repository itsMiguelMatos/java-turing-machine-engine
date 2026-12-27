package turing;

import java.util.ArrayDeque;
import java.util.Objects;

/**
 * Immutable sparse tape contents backed by a path-copying AVL tree.
 * Nodes are shared between configurations; a write allocates O(log n) nodes
 * rather than copying the entire tape. Blank cells are represented by absence.
 */
final class PersistentCells {
    static final PersistentCells EMPTY = new PersistentCells(null);
    private final Node root;

    private PersistentCells(Node root) {
        this.root = root;
    }

    private static final class Node {
        final long address;
        final char symbol;
        final Node left;
        final Node right;
        final int height;
        final int size;
        final int hash;

        Node(long address, char symbol, Node left, Node right) {
            this.address = address;
            this.symbol = symbol;
            this.left = left;
            this.right = right;
            height = 1 + Math.max(height(left), height(right));
            size = 1 + size(left) + size(right);
            // Order-independent Map.Entry hash sum, deliberately modulo 2^32.
            hash = (Long.hashCode(address) ^ Character.hashCode(symbol)) + hash(left) + hash(right);
        }
    }

    private static int height(Node n) { return n == null ? 0 : n.height; }
    private static int size(Node n) { return n == null ? 0 : n.size; }
    private static int hash(Node n) { return n == null ? 0 : n.hash; }

    int size() { return size(root); }

    char read(long address) {
        Node n = root;
        while (n != null) {
            int order = Long.compare(address, n.address);
            if (order == 0) return n.symbol;
            n = order < 0 ? n.left : n.right;
        }
        return Engine.BLANK;
    }

    PersistentCells write(long address, char symbol) {
        Node changed = update(root, address, symbol);
        if (changed == root) return this;
        return changed == null ? EMPTY : new PersistentCells(changed);
    }

    private static Node update(Node n, long address, char symbol) {
        if (n == null) return symbol == Engine.BLANK ? null : new Node(address, symbol, null, null);
        int order = Long.compare(address, n.address);
        if (order < 0) {
            Node left = update(n.left, address, symbol);
            return left == n.left ? n : balance(new Node(n.address, n.symbol, left, n.right));
        }
        if (order > 0) {
            Node right = update(n.right, address, symbol);
            return right == n.right ? n : balance(new Node(n.address, n.symbol, n.left, right));
        }
        if (n.symbol == symbol) return n;
        if (symbol != Engine.BLANK) return new Node(address, symbol, n.left, n.right);
        if (n.left == null) return n.right;
        if (n.right == null) return n.left;
        Node successor = n.right;
        while (successor.left != null) successor = successor.left;
        return balance(new Node(successor.address, successor.symbol, n.left,
                update(n.right, successor.address, Engine.BLANK)));
    }

    private static Node balance(Node n) {
        int skew = height(n.left) - height(n.right);
        if (skew > 1) {
            Node left = Objects.requireNonNull(n.left);
            if (height(left.left) < height(left.right))
                n = new Node(n.address, n.symbol, rotateLeft(left), n.right);
            return rotateRight(n);
        }
        if (skew < -1) {
            Node right = Objects.requireNonNull(n.right);
            if (height(right.right) < height(right.left))
                n = new Node(n.address, n.symbol, n.left, rotateRight(right));
            return rotateLeft(n);
        }
        return n;
    }

    private static Node rotateLeft(Node n) {
        Node pivot = Objects.requireNonNull(n.right);
        return new Node(pivot.address, pivot.symbol,
                new Node(n.address, n.symbol, n.left, pivot.left), pivot.right);
    }

    private static Node rotateRight(Node n) {
        Node pivot = Objects.requireNonNull(n.left);
        return new Node(pivot.address, pivot.symbol, pivot.left,
                new Node(n.address, n.symbol, pivot.right, n.right));
    }

    @Override public int hashCode() { return hash(root); }

    @Override public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof PersistentCells cells)) return false;
        if (root == cells.root) return true;
        if (size() != cells.size() || hashCode() != cells.hashCode()) return false;
        // Different insertion orders can produce different AVL shapes. Compare
        // sorted entries exactly; hash collisions must never merge configurations.
        var a = new ArrayDeque<Node>();
        var b = new ArrayDeque<Node>();
        pushLeft(a, root);
        pushLeft(b, cells.root);
        while (!a.isEmpty()) {
            Node left = a.pop();
            Node right = b.pop();
            if (left.address != right.address || left.symbol != right.symbol) return false;
            pushLeft(a, left.right);
            pushLeft(b, right.right);
        }
        return b.isEmpty();
    }

    private static void pushLeft(ArrayDeque<Node> stack, Node n) {
        while (n != null) {
            stack.push(n);
            n = n.left;
        }
    }
}
