package com.finalstation.endregen;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Bounded NBT reader/writer for vanilla templates and read-only Anvil discovery. */
final class Nbt {
    record Sequence(int type, List<Object> values) {}

    private Nbt() {}

    static Map<String, Object> read(byte[] bytes, boolean gzip) throws IOException {
        if (bytes.length > 32_000_000) throw new IOException("NBT input too large");
        InputStream source = new ByteArrayInputStream(bytes);
        if (gzip) source = new GZIPInputStream(source);
        byte[] expanded = source.readNBytes(32_000_001);
        if (expanded.length > 32_000_000) throw new IOException("Expanded NBT too large");
        try (var in = new DataInputStream(new ByteArrayInputStream(expanded))) {
            if (in.readUnsignedByte() != 10) throw new IOException("Root must be a compound");
            in.readUTF();
            return compound(value(in, 10, 0));
        }
    }

    static byte[] write(Map<String, Object> root) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            writeValue(out, root);
        }
        return bytes.toByteArray();
    }

    private static int length(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 1_000_000) throw new IOException("Invalid NBT collection length: " + n);
        return n;
    }

    private static Object value(DataInputStream in, int type, int depth) throws IOException {
        if (depth > 64) throw new IOException("NBT too deeply nested");
        return switch (type) {
            case 1 -> in.readByte();
            case 2 -> in.readShort();
            case 3 -> in.readInt();
            case 4 -> in.readLong();
            case 5 -> in.readFloat();
            case 6 -> in.readDouble();
            case 7 -> {
                byte[] a = new byte[length(in)];
                in.readFully(a);
                yield a;
            }
            case 8 -> in.readUTF();
            case 9 -> {
                int t = in.readUnsignedByte(), n = length(in);
                var a = new ArrayList<Object>();
                if (t == 0 && n > 0) throw new IOException("Nonempty END list");
                for (int i = 0; i < n; i++) a.add(value(in, t, depth + 1));
                yield new Sequence(t, a);
            }
            case 10 -> {
                var m = new LinkedHashMap<String, Object>();
                int t;
                while ((t = in.readUnsignedByte()) != 0) {
                    if (m.size() > 1_000_000) throw new IOException("Compound too large");
                    String key = in.readUTF();
                    m.put(key, value(in, t, depth + 1));
                }
                yield m;
            }
            case 11 -> {
                int[] a = new int[length(in)];
                for (int i = 0; i < a.length; i++) a[i] = in.readInt();
                yield a;
            }
            case 12 -> {
                long[] a = new long[length(in)];
                for (int i = 0; i < a.length; i++) a[i] = in.readLong();
                yield a;
            }
            default -> throw new IOException("Unknown NBT tag " + type);
        };
    }

    private static int type(Object value) throws IOException {
        if (value instanceof Byte) return 1;
        if (value instanceof Short) return 2;
        if (value instanceof Integer) return 3;
        if (value instanceof Long) return 4;
        if (value instanceof Float) return 5;
        if (value instanceof Double) return 6;
        if (value instanceof byte[]) return 7;
        if (value instanceof String) return 8;
        if (value instanceof Sequence) return 9;
        if (value instanceof Map) return 10;
        if (value instanceof int[]) return 11;
        if (value instanceof long[]) return 12;
        throw new IOException("Unsupported NBT value");
    }

    private static void writeValue(DataOutputStream out, Object v) throws IOException {
        switch (type(v)) {
            case 1 -> out.writeByte((Byte) v);
            case 2 -> out.writeShort((Short) v);
            case 3 -> out.writeInt((Integer) v);
            case 4 -> out.writeLong((Long) v);
            case 5 -> out.writeFloat((Float) v);
            case 6 -> out.writeDouble((Double) v);
            case 7 -> {
                byte[] a = (byte[]) v;
                out.writeInt(a.length);
                out.write(a);
            }
            case 8 -> out.writeUTF((String) v);
            case 9 -> {
                var s = (Sequence) v;
                out.writeByte(s.type);
                out.writeInt(s.values.size());
                for (Object x : s.values) writeValue(out, x);
            }
            case 10 -> {
                for (var e : compound(v).entrySet()) {
                    out.writeByte(type(e.getValue()));
                    out.writeUTF(e.getKey());
                    writeValue(out, e.getValue());
                }
                out.writeByte(0);
            }
            case 11 -> {
                var a = (int[]) v;
                out.writeInt(a.length);
                for (int x : a) out.writeInt(x);
            }
            case 12 -> {
                var a = (long[]) v;
                out.writeInt(a.length);
                for (long x : a) out.writeLong(x);
            }
            default -> throw new IOException("Unsupported NBT value");
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> compound(Object v) {
        return v instanceof Map ? (Map<String, Object>) v : Map.of();
    }

    static List<Object> list(Object v) {
        return v instanceof Sequence s ? s.values : List.of();
    }

    static int number(Map<String, Object> map, String key) {
        return map.get(key) instanceof Number n ? n.intValue() : 0;
    }
}
