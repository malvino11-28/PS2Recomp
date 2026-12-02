package com.ps2x.runner;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.util.Log;

import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

final class IsoImport {
    private static final int BUFFER_SIZE = 1024 * 1024;
    private static final long STORAGE_RESERVE = 8L * BUFFER_SIZE;
    private static final ReentrantLock STORAGE = new ReentrantLock();

    enum Phase { VALIDATING, COPYING, EXTRACTING, INSTALLING }

    enum Reason { UNSUPPORTED_DISC, INVALID_ISO, NO_SPACE, BUSY, IO, SIZE_UNKNOWN, STORAGE_UNAVAILABLE }

    static final class Failure extends IOException {
        final Reason reason;

        Failure(Reason reason) {
            this(reason, null);
        }

        Failure(Reason reason, Throwable cause) {
            super(reason.name(), cause);
            this.reason = reason;
        }
    }

    interface Listener {
        boolean isCancelled();
        void onProgress(Phase phase, long done, long total);
        boolean confirmLocalCopy(long bytes) throws InterruptedException;

        default CancellationSignal cancellationSignal() {
            return null;
        }
    }

    static boolean recover(Context context) throws IOException {
        if (!STORAGE.tryLock()) {
            return false;
        }
        try {
            File root = destination(context);
            if (root != null) {
                new GameDataInstall(root.toPath(), discInventory(context).keySet()).recover();
            }
            return true;
        } finally {
            STORAGE.unlock();
        }
    }

    static void run(Context context, Uri uri, Listener listener) throws IOException, InterruptedException {
        if (!STORAGE.tryLock()) {
            throw new Failure(Reason.BUSY);
        }
        try {
            File root = destination(context);
            if (root == null) {
                throw new Failure(Reason.STORAGE_UNAVAILABLE);
            }
            Map<String, Long> expected = discInventory(context);
            GameDataInstall install = new GameDataInstall(root.toPath(), expected.keySet());
            install.recover();
            checkCancelled(listener);
            listener.onProgress(Phase.VALIDATING, 0, 0);
            long total = expected.values().stream().mapToLong(Long::longValue).sum();
            try {
                Path staged = install.begin();
                prepare(context.getContentResolver(), uri, root, install.localIso(), staged,
                        expected, total, listener);
                checkCancelled(listener);
                listener.onProgress(Phase.INSTALLING, 0, 0);
                checkCancelled(listener);
                install.install();
            } catch (IOException | InterruptedException | RuntimeException error) {
                try {
                    install.recover();
                } catch (IOException recoveryError) {
                    error.addSuppressed(recoveryError);
                }
                if (error instanceof SecurityException) {
                    throw new Failure(Reason.IO, error);
                }
                if (error instanceof IOException && !(error instanceof Failure)
                        && !(error instanceof InterruptedIOException) && root.getUsableSpace() < STORAGE_RESERVE) {
                    throw new Failure(Reason.NO_SPACE, error);
                }
                throw error;
            }
            try {
                install.recover();
            } catch (IOException error) {
                // The install is committed. Retry removing the backup during the next readiness check.
                Log.w("IsoImport", "Could not clean the completed import workspace", error);
            }
        } finally {
            STORAGE.unlock();
        }
    }

    private static File destination(Context context) throws IOException {
        File external = context.getExternalFilesDir(null);
        File boot = new File(context.getString(R.string.ps2x_boot_elf));
        if (external == null || !external.isDirectory() || !GameFiles.DISC_ELF.equals(boot.getName())) {
            return null;
        }
        File configuredRoot = boot.getAbsoluteFile().getParentFile();
        File appRoot = external.getCanonicalFile();
        return configuredRoot != null && appRoot.equals(configuredRoot.getCanonicalFile()) ? appRoot : null;
    }

    private static Map<String, Long> discInventory(Context context) throws IOException {
        Map<String, Long> expected = GameFiles.readInventory(
                context.getResources().openRawResource(R.raw.drakengard_usa_files));
        expected.put(GameFiles.DISC_ELF, GameFiles.ELF_SIZE);
        return expected;
    }

    private static void prepare(ContentResolver resolver, Uri uri, File root, Path localIso,
                                Path staged, Map<String, Long> expected, long total, Listener listener)
            throws IOException, InterruptedException {
        if (!ContentResolver.SCHEME_CONTENT.equals(uri.getScheme())) {
            throw new Failure(Reason.IO);
        }
        ParcelFileDescriptor descriptor = resolver.openFileDescriptor(uri, "r", listener.cancellationSignal());
        if (descriptor == null) {
            throw new Failure(Reason.IO);
        }
        try (ParcelFileDescriptor.AutoCloseInputStream input =
                     new ParcelFileDescriptor.AutoCloseInputStream(descriptor)) {
            long size = seekLength(descriptor);
            if (size >= 0) {
                extract(input.getChannel(), size, root, staged, expected, total, listener);
                return;
            }
            size = descriptor.getStatSize();
            if (size <= 0) {
                size = reportedLength(resolver, uri, listener.cancellationSignal());
            }
            if (size <= 0) {
                throw new Failure(Reason.SIZE_UNKNOWN);
            }
            requireSpace(root, total, size);
            if (!listener.confirmLocalCopy(size)) {
                throw new InterruptedIOException();
            }
            checkCancelled(listener);
            requireSpace(root, total, size);
            copyIso(input, descriptor, localIso, size, listener);
            try (FileInputStream local = new FileInputStream(localIso.toFile())) {
                extract(local.getChannel(), size, root, staged, expected, total, listener);
            }
            Files.delete(localIso);
        }
    }

    private static long seekLength(ParcelFileDescriptor descriptor) {
        try {
            return Os.lseek(descriptor.getFileDescriptor(), 0, OsConstants.SEEK_END);
        } catch (ErrnoException error) {
            return -1;
        }
    }

    private static long reportedLength(ContentResolver resolver, Uri uri, CancellationSignal signal) {
        try (Cursor cursor = resolver.query(uri, new String[]{OpenableColumns.SIZE}, null, null, null, signal)) {
            if (cursor == null || !cursor.moveToFirst()) {
                return -1;
            }
            int column = cursor.getColumnIndex(OpenableColumns.SIZE);
            return column >= 0 && !cursor.isNull(column) ? cursor.getLong(column) : -1;
        }
    }

    private static void copyIso(FileInputStream input, ParcelFileDescriptor descriptor, Path target,
                                long size, Listener listener) throws IOException {
        StructPollfd pollFd = new StructPollfd();
        pollFd.fd = descriptor.getFileDescriptor();
        pollFd.events = (short) (OsConstants.POLLIN | OsConstants.POLLHUP);
        StructPollfd[] polls = {pollFd};

        byte[] buffer = new byte[BUFFER_SIZE];
        long done = 0;
        listener.onProgress(Phase.COPYING, done, size);
        try (OutputStream output = Files.newOutputStream(target)) {
            for (;;) {
                checkCancelled(listener);
                try {
                    if (Os.poll(polls, 250) == 0) {
                        continue;
                    }
                } catch (ErrnoException error) {
                    if (error.errno == OsConstants.EINTR) {
                        continue;
                    }
                    throw error.rethrowAsIOException();
                }
                int count = input.read(buffer, 0, done == size ? 1 : (int) Math.min(buffer.length, size - done));
                if (count < 0) {
                    break;
                }
                if (count == 0 || count > size - done) {
                    throw new Failure(Reason.INVALID_ISO);
                }
                output.write(buffer, 0, count);
                done += count;
                listener.onProgress(Phase.COPYING, done, size);
            }
        }
        if (done != size) {
            throw new Failure(Reason.INVALID_ISO);
        }
    }

    private static void extract(FileChannel image, long size, File root, Path staged,
                                Map<String, Long> expected, long total, Listener listener)
            throws IOException {
        listener.onProgress(Phase.VALIDATING, 0, 0);
        Map<String, Iso9660.Entry> files;
        try {
            files = Iso9660.readFiles(image, size, listener::isCancelled);
        } catch (InterruptedIOException error) {
            throw error;
        } catch (IOException error) {
            throw new Failure(Reason.INVALID_ISO, error);
        }
        Iso9660.Entry elf = files.get(GameFiles.DISC_ELF);
        if (elf == null || elf.size != GameFiles.ELF_SIZE) {
            throw new Failure(Reason.UNSUPPORTED_DISC);
        }

        ByteBuffer buffer = ByteBuffer.allocate(BUFFER_SIZE);
        MessageDigest digest = GameFiles.newSha256();
        long offset = 0;
        while (offset < elf.size) {
            checkCancelled(listener);
            int count = read(image, elf, offset, buffer);
            digest.update(buffer.array(), 0, count);
            offset += count;
        }
        if (!GameFiles.matchesElf(elf.size, digest.digest())) {
            throw new Failure(Reason.UNSUPPORTED_DISC);
        }

        // Retain only the checked entries, in installation order. No other ISO path is writable.
        Map<String, Iso9660.Entry> disc = new LinkedHashMap<>();
        for (Map.Entry<String, Long> required : expected.entrySet()) {
            Iso9660.Entry entry = files.get(required.getKey());
            if (entry == null || entry.size != required.getValue()) {
                throw new Failure(Reason.INVALID_ISO);
            }
            disc.put(required.getKey(), entry);
        }
        requireSpace(root, total, 0);

        long done = 0;
        listener.onProgress(Phase.EXTRACTING, done, total);
        for (Map.Entry<String, Iso9660.Entry> file : disc.entrySet()) {
            Iso9660.Entry entry = file.getValue();
            Path target = staged.resolve(file.getKey());
            Files.createDirectories(target.getParent());
            try (OutputStream output = Files.newOutputStream(target)) {
                long copied = 0;
                while (copied < entry.size) {
                    checkCancelled(listener);
                    int count = read(image, entry, copied, buffer);
                    output.write(buffer.array(), 0, count);
                    copied += count;
                    done += count;
                    listener.onProgress(Phase.EXTRACTING, done, total);
                }
            }
        }
        GameFiles.Result result = GameFiles.inspect(staged.resolve(GameFiles.DISC_ELF).toFile(), expected);
        if (result.state != GameFiles.State.READY) {
            throw new Failure(Reason.INVALID_ISO);
        }
    }

    private static int read(FileChannel image, Iso9660.Entry entry, long offset, ByteBuffer buffer)
            throws IOException {
        int count = (int) Math.min(buffer.capacity(), entry.size - offset);
        buffer.clear();
        buffer.limit(count);
        try {
            Iso9660.readFully(image, entry.offset + offset, buffer);
        } catch (EOFException error) {
            throw new Failure(Reason.INVALID_ISO, error);
        }
        return count;
    }

    private static void requireSpace(File root, long extractionSize, long copySize) throws Failure {
        if (root.getUsableSpace() - STORAGE_RESERVE - extractionSize < copySize) {
            throw new Failure(Reason.NO_SPACE);
        }
    }

    private static void checkCancelled(Listener listener) throws InterruptedIOException {
        if (listener.isCancelled() || Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException();
        }
    }
}
