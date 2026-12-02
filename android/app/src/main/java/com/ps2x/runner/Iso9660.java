package com.ps2x.runner;

import java.io.EOFException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/** Reads single-volume, non-interleaved ISO 9660 images with 2048-byte sectors. */
final class Iso9660 {
    private static final int SECTOR_SIZE = 2048;
    private static final int FIRST_DESCRIPTOR = 16;
    private static final int MAX_DESCRIPTORS = 64;
    private static final int MAX_DEPTH = 32;
    private static final int MAX_ENTRIES = 16_384;
    private static final int MAX_PATH_LENGTH = 1024;
    private static final long MAX_DIRECTORY_BYTES = 64L * 1024 * 1024;

    static final class Entry {
        final long offset;
        final long size;

        Entry(long offset, long size) {
            this.offset = offset;
            this.size = size;
        }
    }

    private static final class Record {
        final Entry extent;
        final String name;
        final boolean directory;

        Record(Entry extent, String name, boolean directory) {
            this.extent = extent;
            this.name = name;
            this.directory = directory;
        }
    }

    private final FileChannel channel;
    private final long volumeLength;
    private final BooleanSupplier cancelled;
    private final Map<String, Entry> files = new LinkedHashMap<>();
    private final Set<String> paths = new HashSet<>();
    private final Set<Long> directoryOffsets = new HashSet<>();
    private long directoryBytes;

    private Iso9660(FileChannel channel, long volumeLength, BooleanSupplier cancelled) {
        this.channel = channel;
        this.volumeLength = volumeLength;
        this.cancelled = cancelled;
    }

    static Map<String, Entry> readFiles(FileChannel channel, long imageLength,
            BooleanSupplier cancelled) throws IOException {
        byte[] descriptor = new byte[SECTOR_SIZE];
        byte[] primaryDescriptor = null;
        Iso9660 reader = null;
        Record root = null;
        long descriptorLimit = imageLength;
        for (int sector = FIRST_DESCRIPTOR; sector < FIRST_DESCRIPTOR + MAX_DESCRIPTORS;
                sector++) {
            checkCancelled(cancelled);
            long offset = (long) sector * SECTOR_SIZE;
            require(offset + SECTOR_SIZE <= descriptorLimit, "Truncated volume descriptors");
            readFully(channel, offset, ByteBuffer.wrap(descriptor));
            int type = unsigned(descriptor[0]);
            int version = unsigned(descriptor[6]);
            require(descriptor[1] == 'C' && descriptor[2] == 'D' && descriptor[3] == '0'
                    && descriptor[4] == '0' && descriptor[5] == '1'
                    && (version == 1 || type == 2 && version == 2),
                    "Invalid volume descriptor");
            if (type == 255) {
                require(reader != null && root != null, "Missing primary volume descriptor");
                reader.walk(root.extent, root.extent, "", 0);
                return reader.files;
            }
            if (type == 1) {
                if (reader != null) {
                    require(Arrays.equals(primaryDescriptor, descriptor),
                            "Conflicting primary volume descriptors");
                    continue;
                }
                primaryDescriptor = descriptor.clone();
                require(bothEndian(descriptor, 128, 2) == SECTOR_SIZE
                        && bothEndian(descriptor, 120, 2) == 1
                        && bothEndian(descriptor, 124, 2) == 1, "Unsupported volume layout");
                long volumeLength = bothEndian(descriptor, 80, 4) * SECTOR_SIZE;
                require(volumeLength >= offset + SECTOR_SIZE && volumeLength <= imageLength,
                        "Truncated volume");
                descriptorLimit = volumeLength;
                reader = new Iso9660(channel, volumeLength, cancelled);
                root = reader.parseRecord(descriptor, 156, SECTOR_SIZE);
                require(root.directory && "\u0000".equals(root.name), "Invalid root directory");
            } else {
                require(type <= 3, "Invalid volume descriptor type");
            }
        }
        throw new IOException("Missing volume descriptor terminator");
    }

    static void readFully(FileChannel channel, long offset, ByteBuffer target) throws IOException {
        while (target.hasRemaining()) {
            int count = channel.read(target, offset);
            if (count <= 0) {
                throw new EOFException("Incomplete image read");
            }
            offset += count;
        }
    }

    private void walk(Entry directory, Entry parent, String prefix, int depth)
            throws IOException {
        require(depth <= MAX_DEPTH && directoryOffsets.add(directory.offset)
                && directory.size > 0, "Invalid or repeated directory extent");
        directoryBytes += directory.size;
        require(directoryBytes <= MAX_DIRECTORY_BYTES, "Directory data is too large");
        byte[] block = new byte[SECTOR_SIZE];
        boolean hasSelf = false;
        boolean hasParent = false;
        for (long offset = 0; offset < directory.size; offset += SECTOR_SIZE) {
            checkCancelled(cancelled);
            int size = (int) Math.min(SECTOR_SIZE, directory.size - offset);
            readFully(channel, directory.offset + offset, ByteBuffer.wrap(block, 0, size));
            for (int pos = 0; pos < size;) {
                int recordSize = unsigned(block[pos]);
                if (recordSize == 0) {
                    for (int padding = pos + 1; padding < size; padding++) {
                        require(block[padding] == 0, "Invalid directory padding");
                    }
                    break;
                }
                Record record = parseRecord(block, pos, size);
                pos += recordSize;
                if ("\u0000".equals(record.name)) {
                    require(record.directory && !hasSelf && sameExtent(directory, record.extent),
                            "Invalid directory self reference");
                    hasSelf = true;
                } else if ("\u0001".equals(record.name)) {
                    require(record.directory && !hasParent && sameExtent(parent, record.extent),
                            "Invalid parent directory reference");
                    hasParent = true;
                } else {
                    String path = prefix + record.name;
                    require(path.length() <= MAX_PATH_LENGTH && paths.size() < MAX_ENTRIES
                            && paths.add(path.toUpperCase(Locale.ROOT)),
                            "Invalid or duplicate path");
                    if (record.directory) {
                        walk(record.extent, directory, path + "/", depth + 1);
                    } else {
                        files.put(path, record.extent);
                    }
                }
            }
        }
        require(hasSelf && hasParent, "Missing directory references");
    }

    private Record parseRecord(byte[] data, int pos, int limit) throws IOException {
        int recordSize = unsigned(data[pos]);
        require(recordSize >= 34 && recordSize <= limit - pos && (recordSize & 1) == 0,
                "Invalid directory record length");
        int nameLength = unsigned(data[pos + 32]);
        require(nameLength > 0 && 33 + nameLength + (nameLength % 2 == 0 ? 1 : 0) <= recordSize,
                "Invalid file identifier length");
        int flags = unsigned(data[pos + 25]);
        require((flags & 128) == 0 && data[pos + 26] == 0 && data[pos + 27] == 0
                && bothEndian(data, pos + 28, 2) == 1, "Unsupported file extent");
        long sector = bothEndian(data, pos + 2, 4);
        long offset = (sector + unsigned(data[pos + 1])) * SECTOR_SIZE;
        long size = bothEndian(data, pos + 10, 4);
        require(offset <= volumeLength && size <= volumeLength - offset,
                "File extent is outside the volume");
        boolean directory = (flags & 2) != 0;
        int first = unsigned(data[pos + 33]);
        String name;
        if (nameLength == 1 && (first == 0 || first == 1)) {
            name = String.valueOf((char) first);
        } else {
            name = identifier(data, pos + 33, nameLength);
        }
        return new Record(new Entry(offset, size), name, directory);
    }

    private static String identifier(byte[] data, int offset, int size) throws IOException {
        int end = offset + size;
        int nameEnd = end;
        for (int pos = offset; pos < end; pos++) {
            int ch = unsigned(data[pos]);
            if (ch == ';') {
                nameEnd = pos;
                require(pos + 1 < end, "Missing file version");
                for (int version = pos + 1; version < end; version++) {
                    require(data[version] >= '0' && data[version] <= '9', "Invalid file version");
                }
                break;
            }
            require(ch >= 'A' && ch <= 'Z' || ch >= 'a' && ch <= 'z' || ch >= '0' && ch <= '9'
                    || ch == '_' || ch == '.' || ch == '-', "Unsafe file identifier");
        }
        String name = new String(data, offset, nameEnd - offset, StandardCharsets.US_ASCII);
        require(!name.isEmpty() && !name.equals(".") && !name.equals(".."),
                "Unsafe file identifier");
        return name;
    }

    private static long bothEndian(byte[] data, int offset, int length) throws IOException {
        long little = 0;
        long big = 0;
        for (int index = 0; index < length; index++) {
            little |= (long) unsigned(data[offset + index]) << (8 * index);
            big = (big << 8) | unsigned(data[offset + length + index]);
        }
        require(little == big, "Inconsistent byte order fields");
        return little;
    }

    private static int unsigned(byte value) {
        return value & 0xff;
    }

    private static boolean sameExtent(Entry left, Entry right) {
        return left.offset == right.offset && left.size == right.size;
    }

    private static void require(boolean condition, String message) throws IOException {
        if (!condition) {
            throw new IOException(message);
        }
    }

    private static void checkCancelled(BooleanSupplier cancelled) throws InterruptedIOException {
        if (cancelled.getAsBoolean()) {
            throw new InterruptedIOException("ISO validation canceled");
        }
    }
}
