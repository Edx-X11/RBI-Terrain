// RBI Terrain, by Maddie/Matta (E_DX). MIT licence.
package xyz.etworks.rbiterrain;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Writes Minecraft's NBT format from plain Java values: Map is a compound, List a list (all one kind), and Byte,
 * Short, Integer, Long, Float, Double, String, byte[], int[] and long[] are themselves. Boolean is a byte.
 */
final class Nbt {
    private Nbt() {}

    static void write(DataOutputStream out, String name, Map<String, ?> root) throws IOException {
        out.writeByte(10);
        out.writeUTF(name);
        value(out, root);
    }

    private static int type(Object v) {
        if (v instanceof Byte || v instanceof Boolean) return 1;
        if (v instanceof Short) return 2;
        if (v instanceof Integer) return 3;
        if (v instanceof Long) return 4;
        if (v instanceof Float) return 5;
        if (v instanceof Double) return 6;
        if (v instanceof byte[]) return 7;
        if (v instanceof String) return 8;
        if (v instanceof List) return 9;
        if (v instanceof Map) return 10;
        if (v instanceof int[]) return 11;
        if (v instanceof long[]) return 12;
        throw new IllegalArgumentException("can't be written as NBT: " + v);
    }

    private static void value(DataOutputStream out, Object v) throws IOException {
        switch (type(v)) {
            case 1: out.writeByte(v instanceof Boolean ? ((Boolean) v ? 1 : 0) : (Byte) v); break;
            case 2: out.writeShort((Short) v); break;
            case 3: out.writeInt((Integer) v); break;
            case 4: out.writeLong((Long) v); break;
            case 5: out.writeFloat((Float) v); break;
            case 6: out.writeDouble((Double) v); break;
            case 7: out.writeInt(((byte[]) v).length); out.write((byte[]) v); break;
            case 8: out.writeUTF((String) v); break;
            case 9: {
                List<?> l = (List<?>) v;
                out.writeByte(l.isEmpty() ? 0 : type(l.get(0)));
                out.writeInt(l.size());
                for (Object o : l) value(out, o);
                break;
            }
            case 10:
                for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                    out.writeByte(type(e.getValue()));
                    out.writeUTF((String) e.getKey());
                    value(out, e.getValue());
                }
                out.writeByte(0);
                break;
            case 11: out.writeInt(((int[]) v).length); for (int i : (int[]) v) out.writeInt(i); break;
            default: out.writeInt(((long[]) v).length); for (long i : (long[]) v) out.writeLong(i);
        }
    }
}
