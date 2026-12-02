package com.ps2x.runner;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Map;

/** Standalone host-side checks using only fabricated disc bytes. */
public final class Iso9660Check {
    private static final int SECTOR = 2048;
    private static final int ROOT = 20 * SECTOR;
    private static final int MODULES = 21 * SECTOR;
    private static final int ELF_RECORD = ROOT + 68;
    private static final int MODULES_RECORD = ELF_RECORD + 46;
    private static final long LARGE_SECTOR = 2_200_000;

    private static void checkDisc(Path image, Path inventory) throws IOException {
        Map<String, Long> expected = GameFiles.readInventory(Files.newInputStream(inventory));
        expected.put(GameFiles.DISC_ELF, GameFiles.ELF_SIZE);
        try (FileChannel input = FileChannel.open(image, StandardOpenOption.READ)) {
            Map<String, Iso9660.Entry> files = Iso9660.readFiles(input, input.size(), () -> false);
            for (Map.Entry<String, Long> wanted : expected.entrySet()) {
                Iso9660.Entry entry = files.get(wanted.getKey());
                check(entry != null && entry.size == wanted.getValue(), "Incorrect disc entry " + wanted.getKey());
            }
            Iso9660.Entry elf = files.get(GameFiles.DISC_ELF);
            MessageDigest digest = GameFiles.newSha256();
            ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
            for (long copied = 0; copied < elf.size;) {
                int count = (int) Math.min(buffer.capacity(), elf.size - copied);
                buffer.clear();
                buffer.limit(count);
                Iso9660.readFully(input, elf.offset + copied, buffer);
                digest.update(buffer.array(), 0, count);
                copied += count;
            }
            check(GameFiles.matchesElf(elf.size, digest.digest()), "Unsupported game executable");
            System.out.println("Local ISO inventory and boot SHA-256 verified");
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 2) {
            checkDisc(Paths.get(args[0]), Paths.get(args[1]));
        }
        Path image = Files.createTempFile("iso9660-check-", ".iso");
        try {
            byte[] baseline = fixture();
            Files.write(image, baseline);
            try (FileChannel input = FileChannel.open(image, StandardOpenOption.READ)) {
                Map<String, Iso9660.Entry> files = Iso9660.readFiles(input, input.size(),
                        () -> false);
                check(files.size() == 2, "Expected exactly two files");
                Iso9660.Entry elf = files.get("SLUS_207.32");
                check(elf != null && elf.offset == 22L * SECTOR && elf.size == 6,
                        "Boot file name or extent");
                Iso9660.Entry module = files.get("MODULES/PADMAN.IRX");
                check(module != null && module.offset == 23L * SECTOR && module.size == 3,
                        "Nested file name or extent");
                ByteBuffer data = ByteBuffer.allocate(3);
                Iso9660.readFully(input, module.offset, data);
                check(Arrays.equals(data.array(), new byte[]{1, 2, 3}), "Read extent bytes");
                try {
                    Iso9660.readFiles(input, input.size(), () -> true);
                    throw new AssertionError("Cancellation was ignored");
                } catch (InterruptedIOException expected) {
                    // A normal IOException would be shown as an invalid image by the launcher.
                }
            }

            byte[] outside = baseline.clone();
            both(outside, ELF_RECORD + 2, 25, 4);
            reject(image, outside, outside.length, "Out-of-volume file");
            byte[] outOfBoundsDirectory = baseline.clone();
            both(outOfBoundsDirectory, MODULES_RECORD + 2, 25, 4);
            reject(image, outOfBoundsDirectory, outOfBoundsDirectory.length,
                    "Out-of-volume directory");
            byte[] extended = baseline.clone();
            extended[ELF_RECORD + 25] = (byte) 128;
            reject(image, extended, extended.length, "Multi-extent file");
            byte[] traversal = baseline.clone();
            traversal[ELF_RECORD + 33] = '/';
            reject(image, traversal, traversal.length, "Unsafe name");
            byte[] endian = baseline.clone();
            endian[ELF_RECORD + 6] = 1;
            reject(image, endian, endian.length, "Mismatched extent byte order");
            byte[] brokenRecord = baseline.clone();
            brokenRecord[ELF_RECORD] = (byte) 32;
            reject(image, brokenRecord, brokenRecord.length, "Short directory record");
            byte[] cycle = baseline.clone();
            both(cycle, MODULES_RECORD + 2, 20, 4);
            reject(image, cycle, cycle.length, "Directory cycle");
            byte[] duplicate = baseline.clone();
            record(duplicate, MODULES_RECORD + 40, "slus_207.32;1", 22, 6, false);
            reject(image, duplicate, duplicate.length, "Case-insensitive collision");
            reject(image, Arrays.copyOf(baseline, 23 * SECTOR), 23L * SECTOR,
                    "Truncated declared volume");
            reject(image, Arrays.copyOf(baseline, 21 * SECTOR), baseline.length,
                    "Premature end of directory read");

            byte[] wideOffset = baseline.clone();
            both(wideOffset, 16 * SECTOR + 80, LARGE_SECTOR + 1, 4);
            both(wideOffset, ELF_RECORD + 2, LARGE_SECTOR, 4);
            Files.write(image, wideOffset);
            try (FileChannel input = FileChannel.open(image, StandardOpenOption.READ)) {
                // Only the metadata is read here, so no multi-gigabyte fixture is needed.
                Iso9660.Entry wideEntry = Iso9660.readFiles(input,
                        (LARGE_SECTOR + 1) * SECTOR, () -> false).get("SLUS_207.32");
                check(wideEntry.offset == LARGE_SECTOR * SECTOR && wideEntry.offset > 0xffffffffL,
                        "Large extent offset must stay 64-bit");
            }
            System.out.println("ISO 9660 checks passed");
        } finally {
            Files.deleteIfExists(image);
        }
    }

    private static void reject(Path image, byte[] data, long length, String name)
            throws IOException {
        Files.write(image, data);
        try (FileChannel input = FileChannel.open(image, StandardOpenOption.READ)) {
            try {
                Iso9660.readFiles(input, length, () -> false);
                throw new AssertionError("Accepted " + name);
            } catch (IOException expected) {
                // This fixture must fail validation before extraction.
            }
        }
    }

    private static byte[] fixture() {
        byte[] bytes = new byte[24 * SECTOR];
        descriptor(bytes, 16, 1);
        descriptor(bytes, 17, 255);
        both(bytes, 16 * SECTOR + 80, 24, 4);
        both(bytes, 16 * SECTOR + 120, 1, 2);
        both(bytes, 16 * SECTOR + 124, 1, 2);
        both(bytes, 16 * SECTOR + 128, SECTOR, 2);
        record(bytes, 16 * SECTOR + 156, "\u0000", 20, SECTOR, true);
        record(bytes, ROOT, "\u0000", 20, SECTOR, true);
        record(bytes, ROOT + 34, "\u0001", 20, SECTOR, true);
        record(bytes, ELF_RECORD, "SLUS_207.32;1", 22, 6, false);
        record(bytes, MODULES_RECORD, "MODULES", 21, SECTOR, true);
        record(bytes, MODULES, "\u0000", 21, SECTOR, true);
        record(bytes, MODULES + 34, "\u0001", 20, SECTOR, true);
        record(bytes, MODULES + 68, "PADMAN.IRX;1", 23, 3, false);
        bytes[23 * SECTOR] = 1;
        bytes[23 * SECTOR + 1] = 2;
        bytes[23 * SECTOR + 2] = 3;
        return bytes;
    }

    private static void descriptor(byte[] data, int sector, int type) {
        int offset = sector * SECTOR;
        data[offset] = (byte) type;
        byte[] signature = "CD001".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(signature, 0, data, offset + 1, signature.length);
        data[offset + 6] = 1;
    }

    private static void record(byte[] data, int offset, String name, long sector,
            long size, boolean directory) {
        byte[] identifier = name.getBytes(StandardCharsets.US_ASCII);
        int end = 33 + identifier.length;
        data[offset] = (byte) (end + (end & 1));
        both(data, offset + 2, sector, 4);
        both(data, offset + 10, size, 4);
        data[offset + 25] = (byte) (directory ? 2 : 0);
        both(data, offset + 28, 1, 2);
        data[offset + 32] = (byte) identifier.length;
        System.arraycopy(identifier, 0, data, offset + 33, identifier.length);
    }

    private static void both(byte[] data, int offset, long value, int width) {
        for (int i = 0; i < width; i++) {
            byte digit = (byte) (value >> (8 * i));
            data[offset + i] = digit;
            data[offset + 2 * width - 1 - i] = digit;
        }
    }

    private static void check(boolean condition, String description) {
        if (!condition) {
            throw new AssertionError(description);
        }
    }
}
