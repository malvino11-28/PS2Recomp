package com.ps2x.runner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Removes only files from the bundled disc inventory. */
final class GameDataRemoval {
    static long estimateBytes(Path root, Collection<String> paths) throws IOException {
        long bytes = 0;
        for (String name : paths) {
            BasicFileAttributes attrs = discFile(root.resolve(name));
            if (attrs != null) {
                bytes += attrs.size();
            }
        }
        return bytes;
    }

    static boolean remove(Path root, Collection<String> paths) throws IOException {
        List<Path> existing = new ArrayList<>();
        for (String name : paths) {
            Path file = root.resolve(name);
            if (discFile(file) != null) {
                existing.add(file);
            }
        }

        // Remove the boot executable first so a partial deletion cannot look playable.
        Path boot = root.resolve(GameFiles.DISC_ELF);
        if (existing.remove(boot) && discFile(boot) != null) {
            Files.deleteIfExists(boot);
        }

        boolean complete = true;
        for (Path file : existing) {
            try {
                if (discFile(file) != null) {
                    Files.deleteIfExists(file);
                }
            } catch (IOException error) {
                complete = false;
            }
        }
        return complete;
    }

    private static BasicFileAttributes discFile(Path file) throws IOException {
        try {
            if (!Files.readAttributes(file.getParent(), BasicFileAttributes.class, NOFOLLOW_LINKS).isDirectory()) {
                throw new IOException("Unexpected disc data directory");
            }
            BasicFileAttributes attrs = Files.readAttributes(file, BasicFileAttributes.class, NOFOLLOW_LINKS);
            if (!attrs.isRegularFile()) {
                throw new IOException("Unexpected disc data file");
            }
            return attrs;
        } catch (NoSuchFileException missing) {
            return null;
        }
    }
}
