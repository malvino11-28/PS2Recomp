package com.ps2x.runner;

import android.content.Context;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.OperationCanceledException;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.concurrent.CountDownLatch;

/** Keeps a single import alive while the launcher UI is recreated or navigates. */
final class IsoImportJob implements IsoImport.Listener {
    enum Outcome { READY, CANCELLED, FAILED }

    static final class Progress {
        final IsoImport.Phase phase;
        final long done;
        final long total;

        Progress(IsoImport.Phase phase, long done, long total) {
            this.phase = phase;
            this.done = done;
            this.total = total;
        }
    }

    private static volatile IsoImportJob current;

    private static final class CopyRequest {
        final long bytes;
        final CountDownLatch answer = new CountDownLatch(1);
        boolean accepted;

        CopyRequest(long bytes) {
            this.bytes = bytes;
        }

        synchronized void answer(boolean accepted) {
            if (answer.getCount() != 0) {
                this.accepted = accepted;
                answer.countDown();
            }
        }
    }

    private final Thread worker;
    private final CancellationSignal cancellation = new CancellationSignal();
    private volatile Progress progress = new Progress(IsoImport.Phase.VALIDATING, 0, 0);
    private volatile CopyRequest copy;
    private volatile boolean cancelled;
    private volatile Outcome outcome;
    private IsoImport.Reason reason;

    private IsoImportJob(Context context, Uri uri) {
        worker = new Thread(() -> run(context, uri), "Drakengard ISO import");
    }

    static synchronized void start(Context context, Uri uri) {
        if (isRunning() || GameDataRemovalJob.isRunning()) {
            return;
        }
        GameDataRemovalJob.clearCompleted();
        IsoImportJob job = new IsoImportJob(context.getApplicationContext(), uri);
        current = job;
        job.worker.start();
    }

    static IsoImportJob current() {
        return current;
    }

    static boolean isRunning() {
        IsoImportJob job = current;
        return job != null && job.outcome == null;
    }

    static void clearCompleted() {
        if (!isRunning()) {
            current = null;
        }
    }

    Progress progress() {
        return progress;
    }

    Outcome outcome() {
        return outcome;
    }

    IsoImport.Reason reason() {
        return reason;
    }

    long copySize() {
        CopyRequest request = copy;
        return request == null || request.answer.getCount() == 0 ? -1 : request.bytes;
    }

    void acceptCopy() {
        CopyRequest request = copy;
        if (request != null) {
            request.answer(true);
        }
    }

    void cancel() {
        synchronized (this) {
            if (outcome != null || progress.phase == IsoImport.Phase.INSTALLING || cancelled) {
                return;
            }
            cancelled = true;
        }
        CopyRequest request = copy;
        if (request != null) {
            request.answer(false);
        }
        worker.interrupt();
        cancellation.cancel();
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public synchronized void onProgress(IsoImport.Phase phase, long done, long total) {
        progress = new Progress(phase, done, total);
    }

    @Override
    public CancellationSignal cancellationSignal() {
        return cancellation;
    }

    @Override
    public boolean confirmLocalCopy(long bytes) throws InterruptedException {
        CopyRequest request = new CopyRequest(bytes);
        copy = request;
        try {
            request.answer.await();
            return request.accepted && !cancelled;
        } finally {
            copy = null;
        }
    }

    private void run(Context context, Uri uri) {
        try {
            IsoImport.run(context, uri, this);
            outcome = Outcome.READY;
        } catch (InterruptedException | InterruptedIOException | OperationCanceledException error) {
            outcome = Outcome.CANCELLED;
        } catch (IsoImport.Failure error) {
            reason = error.reason;
            outcome = cancelled ? Outcome.CANCELLED : Outcome.FAILED;
        } catch (IOException | RuntimeException error) {
            reason = IsoImport.Reason.IO;
            outcome = cancelled ? Outcome.CANCELLED : Outcome.FAILED;
        }
    }
}
