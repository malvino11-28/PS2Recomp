package com.ps2x.runner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Tests the file swap and recovery without Android storage or any original game files. */
public final class GameDataInstallCheck {
    private static final List<String> PATHS = Arrays.asList("SYSTEM.CNF", "MODULES/TEST.IRX", "SLUS_207.32");

    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory("disc-install-check");
        try {
            write(root, "SYSTEM.CNF", 1);
            write(root, "MODULES/TEST.IRX", 2);
            write(root, "mc0/save", 3);
            write(root, "MODULES/OTHER.IRX", 4);
            GameDataInstall install = new GameDataInstall(root, PATHS);

            write(install.begin(), "SYSTEM.CNF", 9);
            install.recover();
            requireValue(root, "SYSTEM.CNF", 1);
            requireValue(root, "MODULES/TEST.IRX", 2);
            require(!Files.exists(root.resolve(".drakengard-import")));

            Path stage = stageFiles(install);
            Path work = stage.getParent();
            Path backup = Files.createDirectory(work.resolve("backup"));
            Files.createFile(work.resolve("installing"));
            // Interruption after replacing a file, after backing up another, and after adding a new file.
            Files.move(root.resolve("SYSTEM.CNF"), backup.resolve("SYSTEM.CNF"));
            Files.move(stage.resolve("SYSTEM.CNF"), root.resolve("SYSTEM.CNF"));
            Files.createDirectory(backup.resolve("MODULES"));
            Files.move(root.resolve("MODULES/TEST.IRX"), backup.resolve("MODULES/TEST.IRX"));
            Files.move(stage.resolve("SLUS_207.32"), root.resolve("SLUS_207.32"));
            install.recover();
            install.recover();
            requireValue(root, "SYSTEM.CNF", 1);
            requireValue(root, "MODULES/TEST.IRX", 2);
            require(!Files.exists(root.resolve("SLUS_207.32")));
            require(!Files.exists(work));

            stageFiles(install);
            install.install();
            install.recover();
            requireValue(root, "SYSTEM.CNF", 5);
            requireValue(root, "MODULES/TEST.IRX", 6);
            requireValue(root, "SLUS_207.32", 7);
            requireValue(root, "mc0/save", 3);
            requireValue(root, "MODULES/OTHER.IRX", 4);
            require(!Files.exists(work));
            Files.createDirectory(root.resolve("MODULES/BLOCKED.IRX"));
            List<String> blocked = Arrays.asList("SYSTEM.CNF", "MODULES/BLOCKED.IRX");
            try {
                GameDataRemoval.remove(root, blocked);
                throw new AssertionError("Removal accepted a directory in place of a file");
            } catch (IOException expected) {
                requireValue(root, "SYSTEM.CNF", 5);
            }
            write(root, "mc1/save", 8);
            write(root, "launcher-preferences", 9);
            require(GameDataRemoval.estimateBytes(root, PATHS) == 3);
            require(GameDataRemoval.remove(root, PATHS));
            require(GameDataRemoval.estimateBytes(root, PATHS) == 0);
            require(GameDataRemoval.remove(root, PATHS));
            for (String name : PATHS) {
                require(Files.notExists(root.resolve(name)));
            }
            requireValue(root, "mc0/save", 3);
            requireValue(root, "mc1/save", 8);
            requireValue(root, "launcher-preferences", 9);
            requireValue(root, "MODULES/OTHER.IRX", 4);
            require(Files.isDirectory(root.resolve("MODULES/BLOCKED.IRX")));
            stageFiles(install);
            install.install();
            install.recover();
            requireValue(root, "SLUS_207.32", 7);
            System.out.println("Disc install, recovery, removal and reimport checks passed");
        } finally {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) {
                    Files.delete(path);
                }
            }
        }
    }

    private static Path stageFiles(GameDataInstall install) throws IOException {
        Path stage = install.begin();
        write(stage, "SYSTEM.CNF", 5);
        write(stage, "MODULES/TEST.IRX", 6);
        write(stage, "SLUS_207.32", 7);
        return stage;
    }

    private static void write(Path root, String name, int value) throws IOException {
        Path path = root.resolve(name);
        Files.createDirectories(path.getParent());
        Files.write(path, new byte[]{(byte) value});
    }

    private static void requireValue(Path root, String path, int expected) throws IOException {
        require(Arrays.equals(Files.readAllBytes(root.resolve(path)), new byte[]{(byte) expected}));
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new AssertionError("Unexpected import state");
        }
    }
}
