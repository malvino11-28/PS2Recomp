package com.ps2x.runner;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;

/** Stages the disc files on the destination volume and restores the previous files after a failed install. */
final class GameDataInstall {
    private final Path root;
    private final Path work;
    private final Path staged;
    private final Path backup;
    private final Path installing;
    private final Collection<String> paths;

    GameDataInstall(Path root, Collection<String> paths) {
        this.root = root;
        this.paths = paths;
        work = root.resolve(".drakengard-import");
        staged = work.resolve("staged");
        backup = work.resolve("backup");
        installing = work.resolve("installing");
    }

    Path begin() throws IOException {
        Files.createDirectory(work);
        return Files.createDirectory(staged);
    }

    Path localIso() {
        return work.resolve("image.iso");
    }

    void install() throws IOException {
        for (String name : paths) {
            Path target = root.resolve(name);
            Path directory = target.getParent();
            if (Files.exists(directory, NOFOLLOW_LINKS) && !Files.isDirectory(directory, NOFOLLOW_LINKS)) {
                throw new IOException("The game data directory is not a directory");
            }
            if (Files.exists(target, NOFOLLOW_LINKS) && !Files.isRegularFile(target, NOFOLLOW_LINKS)) {
                throw new IOException("An existing game data file is not a regular file");
            }
            if (!Files.isRegularFile(staged.resolve(name), NOFOLLOW_LINKS)) {
                throw new IOException("A staged game data file is missing");
            }
        }

        Files.createDirectory(backup);
        Files.createFile(installing);
        for (String name : paths) {
            Path target = root.resolve(name);
            Files.createDirectories(target.getParent());
            if (Files.exists(target, NOFOLLOW_LINKS)) {
                Path saved = backup.resolve(name);
                Files.createDirectories(saved.getParent());
                Files.move(target, saved, ATOMIC_MOVE);
            }
            Files.move(staged.resolve(name), target, ATOMIC_MOVE);
        }
        // Removing the marker commits the complete set. Before this point recover() can roll back.
        Files.delete(installing);
    }

    void recover() throws IOException {
        if (Files.notExists(work, NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isDirectory(work, NOFOLLOW_LINKS)) {
            throw new IOException("The import workspace is not a directory");
        }
        if (Files.exists(installing, NOFOLLOW_LINKS)) {
            for (String name : paths) {
                Path target = root.resolve(name);
                Path source = staged.resolve(name);
                Path saved = backup.resolve(name);
                if (!Files.exists(source, NOFOLLOW_LINKS)) {
                    // Put the new file back in staging, so rollback itself can resume after a restart.
                    Files.move(target, source, ATOMIC_MOVE);
                }
                if (Files.exists(saved, NOFOLLOW_LINKS)) {
                    Files.move(saved, target, ATOMIC_MOVE);
                }
            }
            Files.delete(installing);
        }
        deleteTree(work);
    }

    private static void deleteTree(Path path) throws IOException {
        if (Files.isDirectory(path, NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(path)) {
                for (Path entry : entries) {
                    deleteTree(entry);
                }
            }
        }
        Files.deleteIfExists(path);
    }
}
