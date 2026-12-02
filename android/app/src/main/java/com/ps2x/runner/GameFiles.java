package com.ps2x.runner;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Checks the same extracted disc layout that the native runner mounts beside its boot ELF. */
final class GameFiles {
    static final String DISC_ELF = "SLUS_207.32";
    static final long ELF_SIZE = 4853316;
    // Drakengard USA 1.00, also checked by the disc preparation tool.
    private static final String ELF_SHA256 =
            "61a651dc07186bcf2c8196792702cd885b5ea6e4f69e95f8cf33035a130d48fc";

    enum State {
        READY, BOOT_MISSING, BOOT_UNSUPPORTED, FILE_INCOMPLETE, CHECK_FAILED
    }

    static final class Result {
        final State state;
        final boolean recognized;
        final String filename;

        Result(State state, boolean recognized, String filename) {
            this.state = state;
            this.recognized = recognized;
            this.filename = filename;
        }
    }

    static Result inspect(File elf, InputStream inventory) {
        try {
            return inspect(elf, readInventory(inventory));
        } catch (IOException error) {
            return new Result(State.CHECK_FAILED, false, null);
        }
    }

    static Result inspect(File elf, Map<String, Long> inventory) {
        if (!elf.isFile() || !elf.canRead()) {
            return new Result(State.BOOT_MISSING, false, elf.getName());
        }
        try {
            if (elf.length() != ELF_SIZE || !matchesElf(elf.length(), sha256(elf))) {
                return new Result(State.BOOT_UNSUPPORTED, false, elf.getName());
            }
        } catch (IOException error) {
            return new Result(State.CHECK_FAILED, false, elf.getName());
        }

        File root = elf.getAbsoluteFile().getParentFile();
        for (Map.Entry<String, Long> entry : inventory.entrySet()) {
            File file = new File(root, entry.getKey());
            if (!file.isFile() || !file.canRead() || file.length() != entry.getValue()) {
                return new Result(State.FILE_INCOMPLETE, true, entry.getKey());
            }
        }
        return new Result(State.READY, true, null);
    }

    static Map<String, Long> readInventory(InputStream inventory) throws IOException {
        Map<String, Long> files = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inventory, StandardCharsets.UTF_8))) {
            String entry;
            while ((entry = reader.readLine()) != null) {
                int separator = entry.indexOf(' ');
                files.put(entry.substring(separator + 1), Long.parseLong(entry.substring(0, separator)));
            }
        }
        return files;
    }

    static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
    }

    static boolean matchesElf(long size, byte[] sha256) {
        StringBuilder hex = new StringBuilder(64);
        for (byte value : sha256) {
            hex.append(Character.forDigit((value & 0xf0) >> 4, 16));
            hex.append(Character.forDigit(value & 0x0f, 16));
        }
        return size == ELF_SIZE && ELF_SHA256.contentEquals(hex);
    }

    private static byte[] sha256(File elf) throws IOException {
        MessageDigest digest = newSha256();
        try (InputStream input = new FileInputStream(elf)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
        }
        return digest.digest();
    }
}
