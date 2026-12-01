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

/** Checks the same extracted disc layout that the native runner mounts beside its boot ELF. */
final class GameFiles {
    private static final long ELF_SIZE = 4853316;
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
        if (!elf.isFile() || !elf.canRead()) {
            return new Result(State.BOOT_MISSING, false, elf.getName());
        }
        try {
            if (elf.length() != ELF_SIZE || !ELF_SHA256.equals(sha256(elf))) {
                return new Result(State.BOOT_UNSUPPORTED, false, elf.getName());
            }
        } catch (IOException error) {
            return new Result(State.CHECK_FAILED, false, elf.getName());
        }

        File root = elf.getAbsoluteFile().getParentFile();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inventory, StandardCharsets.UTF_8))) {
            String entry;
            while ((entry = reader.readLine()) != null) {
                int separator = entry.indexOf(' ');
                long expectedSize = Long.parseLong(entry.substring(0, separator));
                String path = entry.substring(separator + 1);
                File file = new File(root, path);
                if (!file.isFile() || !file.canRead() || file.length() != expectedSize) {
                    return new Result(State.FILE_INCOMPLETE, true, path);
                }
            }
        } catch (IOException error) {
            return new Result(State.CHECK_FAILED, true, null);
        }
        return new Result(State.READY, true, null);
    }

    private static String sha256(File elf) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
        try (InputStream input = new FileInputStream(elf)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) {
                digest.update(buffer, 0, count);
            }
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte value : digest.digest()) {
            hex.append(Character.forDigit((value & 0xf0) >> 4, 16));
            hex.append(Character.forDigit(value & 0x0f, 16));
        }
        return hex.toString();
    }
}
