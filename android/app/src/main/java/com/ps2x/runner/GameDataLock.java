package com.ps2x.runner;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;

/** Serializes game sessions and data changes across the launcher and :game processes. */
final class GameDataLock implements AutoCloseable {
    private static boolean held;
    private final RandomAccessFile file;
    private boolean closed;

    private GameDataLock(RandomAccessFile file) {
        this.file = file;
    }

    static synchronized GameDataLock tryAcquire(Context context) throws IOException {
        // Avoid opening a second descriptor in this process while its file lock is held.
        if (held) {
            return null;
        }
        RandomAccessFile file = new RandomAccessFile(new File(context.getFilesDir(), "game-data.lock"), "rw");
        boolean acquired = false;
        try {
            FileLock lock = file.getChannel().tryLock();
            if (lock == null) {
                return null;
            }
            GameDataLock lease = new GameDataLock(file);
            held = true;
            acquired = true;
            return lease;
        } finally {
            if (!acquired) {
                file.close();
            }
        }
    }

    @Override
    public void close() throws IOException {
        synchronized (GameDataLock.class) {
            if (!closed) {
                closed = true;
                try {
                    file.close();
                } finally {
                    held = false;
                }
            }
        }
    }
}
