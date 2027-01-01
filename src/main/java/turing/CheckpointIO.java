package turing;

import java.io.*;
import java.nio.file.*;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import static turing.Engine.*;

/**
 * Versioned, checksummed checkpoint files bound to an exact machine definition.
 * No Java object deserialization or executable content. Undo history is excluded.
 */
public final class CheckpointIO {
    private static final int MAGIC = 0x544d4350; // TMCP
    private static final int VERSION = 1;
    private static final int DIGEST_BYTES = 32;
    private static final int MAX_STATE_CHARS = 1_000_000;
    public static final Limits DEFAULT_LIMITS = new Limits(64 * 1024 * 1024, 1_000_000);

    private CheckpointIO() {}

    public record Limits(int maxBytes, int maxCells) {
        public Limits {
            if (maxBytes < 128 || maxBytes == Integer.MAX_VALUE || maxCells < 0)
                throw new IllegalArgumentException("Invalid checkpoint limits");
        }
    }

    /** Stable across map iteration order, but sensitive to alternative order. */
    public static byte[] fingerprint(Definition definition) {
        Objects.requireNonNull(definition);
        var digest = sha256();
        try (var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
            out.writeInt(definition.tapes());
            writeString(out, definition.start());
            writeString(out, definition.accept());
            writeString(out, definition.reject());
            if (definition.sigma() != null) {
                out.writeInt(-1);
                writeString(out, symbols(definition.sigma().stream().sorted().toList()));
                writeString(out, symbols(definition.gamma().stream().sorted().toList()));
            }
            var keys = new ArrayList<>(definition.rules().keySet());
            keys.sort(Comparator.comparing(Key::state).thenComparing(key -> symbols(key.read())));
            out.writeInt(keys.size());
            for (var key : keys) {
                writeString(out, key.state());
                writeString(out, symbols(key.read()));
                var alternatives = definition.rules().get(key);
                out.writeInt(alternatives.size());
                for (var rule : alternatives) {
                    writeString(out, rule.next());
                    writeString(out, symbols(rule.write()));
                    for (var move : rule.moves()) out.writeChar(move.name().charAt(0));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return digest.digest();
    }

    /** Write to a sibling temporary file first; replace the destination only on success. */
    public static void save(Path destination, Checkpoint checkpoint) throws IOException {
        Objects.requireNonNull(destination);
        Objects.requireNonNull(checkpoint);
        if (checkpoint.state().length() > MAX_STATE_CHARS)
            throw new IOException("Checkpoint state name exceeds format limit");
        Path target = destination.toAbsolutePath();
        Path temp = Files.createTempFile(target.getParent(), ".tmcp-", ".tmp");
        try {
            var digest = sha256();
            try (var raw = new BufferedOutputStream(Files.newOutputStream(temp));
                 var out = new DataOutputStream(new DigestOutputStream(raw, digest))) {
                out.writeInt(MAGIC);
                out.writeInt(VERSION);
                out.write(fingerprint(checkpoint.definition()));
                writeString(out, checkpoint.state());
                out.writeLong(checkpoint.steps());
                out.writeByte(statusCode(checkpoint.status()));
                out.writeInt(checkpoint.tapes().size());
                for (var tape : checkpoint.tapes()) {
                    out.writeLong(tape.head());
                    out.writeInt(tape.cells().size());
                    for (var cell : new TreeMap<>(tape.cells()).entrySet()) {
                        out.writeLong(cell.getKey());
                        out.writeChar(cell.getValue());
                    }
                }
                out.flush();
                raw.write(digest.digest()); // trailer is not part of the digest
            }
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public static Checkpoint load(Path source, Definition definition) throws IOException {
        return load(source, definition, DEFAULT_LIMITS);
    }

    public static Checkpoint load(Path source, Definition definition, Limits limits) throws IOException {
        Objects.requireNonNull(source);
        Objects.requireNonNull(definition);
        Objects.requireNonNull(limits);
        byte[] file;
        if (Files.size(source) > limits.maxBytes()) throw new IOException("Checkpoint byte limit exceeded");
        try (var stream = Files.newInputStream(source)) {
            file = stream.readNBytes(limits.maxBytes() + 1);
        }
        if (file.length > limits.maxBytes()) throw new IOException("Checkpoint byte limit exceeded");
        if (file.length < 8 + 2 * DIGEST_BYTES) throw new IOException("Truncated checkpoint");
        int payloadLength = file.length - DIGEST_BYTES;
        var digest = sha256();
        digest.update(file, 0, payloadLength);
        if (!MessageDigest.isEqual(digest.digest(), Arrays.copyOfRange(file, payloadLength, file.length)))
            throw new IOException("Checkpoint checksum mismatch");
        try (var in = new DataInputStream(new ByteArrayInputStream(file, 0, payloadLength))) {
            if (in.readInt() != MAGIC) throw new IOException("Invalid checkpoint magic");
            if (in.readInt() != VERSION) throw new IOException("Unsupported checkpoint version");
            if (!MessageDigest.isEqual(in.readNBytes(DIGEST_BYTES), fingerprint(definition)))
                throw new IOException("Checkpoint belongs to a different machine definition");
            String state = readString(in);
            long steps = in.readLong();
            Status status = decodeStatus(in.readUnsignedByte());
            int tapes = in.readInt();
            if (tapes != definition.tapes() || tapes > in.available() / 12)
                throw new IOException("Invalid checkpoint tape count");
            var snapshots = new ArrayList<TapeSnapshot>();
            long total = 0;
            for (int i = 0; i < tapes; i++) {
                long head = in.readLong();
                int count = in.readInt();
                if (count < 0 || count > in.available() / 10 || (total += count) > limits.maxCells())
                    throw new IOException("Invalid checkpoint cell count or cell limit exceeded");
                var cells = new HashMap<Long, Character>();
                for (int j = 0; j < count; j++) {
                    long address = in.readLong();
                    char symbol = in.readChar();
                    if (symbol == BLANK || cells.putIfAbsent(address, symbol) != null)
                        throw new IOException("Invalid or duplicate stored cell");
                }
                snapshots.add(new TapeSnapshot(head, cells));
            }
            if (in.available() != 0) throw new IOException("Trailing checkpoint data");
            return new Checkpoint(definition, state, steps, status, snapshots);
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid checkpoint: " + e.getMessage(), e);
        }
    }

    private static int statusCode(Status status) {
        return switch (status) {
            case RUNNING -> 0;
            case ACCEPTED -> 1;
            case REJECTED -> 2;
            case UNDEFINED -> 3;
            case LIMIT -> throw new IllegalArgumentException("LIMIT is not a checkpoint state");
        };
    }

    private static Status decodeStatus(int code) throws IOException {
        return switch (code) {
            case 0 -> Status.RUNNING;
            case 1 -> Status.ACCEPTED;
            case 2 -> Status.REJECTED;
            case 3 -> Status.UNDEFINED;
            default -> throw new IOException("Invalid checkpoint status");
        };
    }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }

    private static String symbols(List<Character> chars) {
        var builder = new StringBuilder(chars.size());
        for (char c : chars) builder.append(c);
        return builder.toString();
    }

    // UTF-16 code units preserve exactly the symbol model used by the engine.
    private static void writeString(DataOutput out, String text) throws IOException {
        out.writeInt(text.length());
        for (int i = 0; i < text.length(); i++) out.writeChar(text.charAt(i));
    }

    private static String readString(DataInputStream in) throws IOException {
        int length = in.readInt();
        if (length < 0 || length > MAX_STATE_CHARS || length > in.available() / 2)
            throw new IOException("Invalid checkpoint string length");
        var chars = new char[length];
        for (int i = 0; i < length; i++) chars[i] = in.readChar();
        return new String(chars);
    }
}
