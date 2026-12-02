/*
 * NanoTerm: local PTY transport, extracted from the original Termux TerminalSession
 * (Apache 2.0 / GPLv3, see NOTICE.md). Licensed under GPLv3 as part of NanoTerm.
 */
package com.termux.terminal;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;

/** Runs a real subprocess attached to a pseudo-terminal created with posix_openpt(3) in native code. */
public final class LocalPtyTransport implements TerminalTransport {

    private final String mShellPath;
    private final String mCwd;
    private final String[] mArgs;
    private final String[] mEnv;

    private int mFd = -1;
    private volatile int mPid = 0;
    private FileOutputStream mOut;

    public LocalPtyTransport(String shellPath, String cwd, String[] args, String[] env) {
        mShellPath = shellPath;
        mCwd = cwd;
        mArgs = args;
        mEnv = env;
    }

    @Override
    public void start(int columns, int rows, int cellWidthPixels, int cellHeightPixels, Sink sink) {
        int[] processId = new int[1];
        try {
            mFd = JNI.createSubprocess(mShellPath, mCwd, mArgs, mEnv, processId, rows, columns, cellWidthPixels, cellHeightPixels);
        } catch (RuntimeException e) {
            // JNI throws RuntimeException with the failing syscall on error; surface it in the terminal.
            mPid = -1;
            sink.onExit(-1, "\r\n[Failed to start " + mShellPath + ": " + e.getMessage() + "]");
            return;
        }
        mPid = processId[0];
        final FileDescriptor fd = wrapFileDescriptor(mFd);
        mOut = new FileOutputStream(fd);

        new Thread("NanoTermPtyReader[pid=" + mPid + "]") {
            @Override
            public void run() {
                try (InputStream in = new FileInputStream(fd)) {
                    final byte[] buffer = new byte[4096];
                    while (true) {
                        int read = in.read(buffer);
                        if (read == -1) return;
                        sink.onOutput(buffer, 0, read);
                    }
                } catch (IOException e) {
                    // EIO when the slave side closes: the process has exited. The waiter reports it.
                }
            }
        }.start();

        new Thread("NanoTermPtyWaiter[pid=" + mPid + "]") {
            @Override
            public void run() {
                int code = JNI.waitFor(mPid);
                mPid = -1;
                String description = "\r\n[Process completed";
                if (code > 0) description += " (code " + code + ")";
                else if (code < 0) description += " (signal " + (-code) + ")";
                description += " - press Enter]";
                sink.onExit(code, description);
                JNI.close(mFd);
            }
        }.start();
    }

    @Override
    public void write(byte[] data, int offset, int count) throws IOException {
        FileOutputStream out = mOut;
        if (out != null && mPid > 0) out.write(data, offset, count);
    }

    @Override
    public void resize(int columns, int rows, int cellWidthPixels, int cellHeightPixels) {
        if (mPid > 0) JNI.setPtyWindowSize(mFd, rows, columns, cellWidthPixels, cellHeightPixels);
    }

    @Override
    public void terminate() {
        if (mPid > 0) {
            try {
                Os.kill(mPid, OsConstants.SIGKILL);
            } catch (ErrnoException ignored) {
                // Already gone.
            }
        }
    }

    @Override
    public int getPid() {
        return mPid;
    }

    @Override
    public String getCwd() {
        if (mPid < 1) return null;
        try {
            return new File("/proc/" + mPid + "/cwd").getCanonicalPath();
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    private static FileDescriptor wrapFileDescriptor(int fileDescriptor) {
        FileDescriptor result = new FileDescriptor();
        try {
            Field descriptorField;
            try {
                descriptorField = FileDescriptor.class.getDeclaredField("descriptor");
            } catch (NoSuchFieldException e) {
                descriptorField = FileDescriptor.class.getDeclaredField("fd");
            }
            descriptorField.setAccessible(true);
            descriptorField.set(result, fileDescriptor);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot wrap PTY file descriptor", e);
        }
        return result;
    }
}
