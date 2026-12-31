package com.newtube.mobile.ui.common;

import android.util.SparseIntArray;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * MEETUBE(themes): writes the smallest resource table (resources.arsc) that gives some of the app's
 * colours other values, for a ResourcesLoader ({@link Look}). Material's own writer for its dynamic
 * colours gives its table no qualifiers, so values-night would win over it; this one is for one side
 * (night or notnight) and Android 11+, which beats values, values-night and values-v27.
 */
final class ColorTable {
    private static final int CONFIG_SIZE = 64;

    private ColorTable() {
    }

    /**
     * @param colors colour resource id to value; every id of one type, as R.color's are
     * @param names  each one's entry name, in the order of {@code colors}
     */
    static byte[] build(String packageName, SparseIntArray colors, String[] names, boolean night) {
        int count = colors.size();
        int typeId = colors.keyAt(0) >> 16 & 0xFF;
        int entries = (colors.keyAt(count - 1) & 0xFFFF) + 1; // the array is sorted by id

        String[] types = new String[typeId]; // only the colour type is in the table; the rest hold its place
        for (int i = 0; i < typeId; i++) {
            types[i] = i == typeId - 1 ? "color" : "?" + (i + 1);
        }
        byte[] values = strings();
        byte[] typeNames = strings(types);
        byte[] keys = strings(names);
        int specSize = 16 + 4 * entries;
        int typeSize = 20 + CONFIG_SIZE + 4 * entries + 16 * count;
        int packageSize = 288 + typeNames.length + keys.length + specSize + typeSize;
        int size = 12 + values.length + packageSize;
        ByteBuffer out = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);

        chunk(out, 0x0002, 12, size).putInt(1); // the table: one package
        out.put(values);

        chunk(out, 0x0200, 288, packageSize).putInt(colors.keyAt(0) >>> 24);
        for (int i = 0; i < 128; i++) {
            out.putChar(i < packageName.length() && i < 127 ? packageName.charAt(i) : 0);
        }
        out.putInt(288).putInt(0).putInt(288 + typeNames.length).putInt(0).putInt(0);
        out.put(typeNames).put(keys);

        int[] offsets = new int[entries];
        java.util.Arrays.fill(offsets, -1); // not in this table
        for (int i = 0; i < count; i++) {
            offsets[colors.keyAt(i) & 0xFFFF] = 16 * i;
        }
        chunk(out, 0x0202, 16, specSize).putInt(typeId).putInt(entries);
        for (int offset : offsets) {
            out.putInt(offset < 0 ? 0 : 0x40000000);
        }
        chunk(out, 0x0201, 20 + CONFIG_SIZE, typeSize).putInt(typeId).putInt(entries)
                .putInt(20 + CONFIG_SIZE + 4 * entries);
        byte[] config = new byte[CONFIG_SIZE];
        config[0] = CONFIG_SIZE;
        config[24] = 30; // sdkVersion
        config[29] = (byte) (night ? 0x20 : 0x10); // uiMode
        out.put(config);
        for (int offset : offsets) {
            out.putInt(offset);
        }
        for (int i = 0; i < count; i++) {
            out.putShort((short) 8).putShort((short) 2).putInt(i); // public, and its name
            out.putShort((short) 8).put((byte) 0).put((byte) 0x1c).putInt(colors.valueAt(i)); // #AARRGGBB
        }
        return out.array();
    }

    private static ByteBuffer chunk(ByteBuffer out, int type, int headerSize, int size) {
        return out.putShort((short) type).putShort((short) headerSize).putInt(size);
    }

    /** A string pool, UTF-8; the names are short and plain ASCII. */
    private static byte[] strings(String... texts) {
        int length = 0;
        for (String text : texts) {
            length += text.length() + 3;
        }
        int start = 28 + 4 * texts.length;
        int size = start + (length + 3 & ~3);
        ByteBuffer out = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        chunk(out, 0x0001, 28, size).putInt(texts.length).putInt(0).putInt(0x100).putInt(start).putInt(0);
        int offset = 0;
        for (String text : texts) {
            out.putInt(offset);
            offset += text.length() + 3;
        }
        for (String text : texts) {
            out.put((byte) text.length()).put((byte) text.length())
                    .put(text.getBytes(StandardCharsets.US_ASCII)).put((byte) 0);
        }
        return out.array();
    }
}
