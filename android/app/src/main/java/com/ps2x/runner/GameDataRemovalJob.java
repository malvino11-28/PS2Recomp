package com.ps2x.runner;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.IOException;

final class GameDataRemovalJob {
    enum Outcome { REMOVED, INCOMPLETE, BUSY, FAILED }

    private static volatile GameDataRemovalJob current;
    private volatile Outcome outcome;

    static GameDataRemovalJob current() {
        return current;
    }

    static boolean isRunning() {
        GameDataRemovalJob job = current;
        return job != null && job.outcome == null;
    }

    static void clearCompleted() {
        if (!isRunning()) {
            current = null;
        }
    }

    static void start(Context context) {
        if (isRunning() || IsoImportJob.isRunning()) {
            return;
        }
        IsoImportJob.clearCompleted();
        Context app = context.getApplicationContext();
        GameDataRemovalJob job = new GameDataRemovalJob();
        current = job;
        new Thread(() -> job.outcome = remove(app), "Drakengard disc data removal").start();
    }

    static long estimateBytes(Context context) throws IOException {
        File root = requireDestination(context);
        return GameDataRemoval.estimateBytes(root.toPath(), IsoImport.discInventory(context).keySet());
    }

    Outcome outcome() {
        return outcome;
    }

    private static Outcome remove(Context context) {
        try (GameDataLock lock = GameDataLock.tryAcquire(context)) {
            if (lock == null) {
                return Outcome.BUSY;
            }
            File root = requireDestination(context);
            IsoImport.recoverLocked(context);
            return GameDataRemoval.remove(root.toPath(), IsoImport.discInventory(context).keySet())
                    ? Outcome.REMOVED : Outcome.INCOMPLETE;
        } catch (IOException | RuntimeException error) {
            Log.w("GameDataRemoval", "Could not remove disc data", error);
            return Outcome.FAILED;
        }
    }

    private static File requireDestination(Context context) throws IOException {
        File root = IsoImport.destination(context);
        if (root == null) {
            throw new IOException("The configured game directory is unavailable");
        }
        return root;
    }
}
