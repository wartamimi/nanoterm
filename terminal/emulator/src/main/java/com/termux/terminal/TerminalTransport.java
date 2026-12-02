/*
 * NanoTerm modification (2026): introduced to decouple TerminalSession from a local
 * subprocess so the same emulator can be driven by a local PTY or a remote SSH channel.
 * Licensed under GPLv3 as part of NanoTerm; see NOTICE.md.
 */
package com.termux.terminal;

import java.io.IOException;

/**
 * The byte transport behind a {@link TerminalSession}: a local PTY subprocess or a remote SSH shell.
 * <p>
 * Implementations must never block the caller of {@link #start}: network or process work runs on
 * their own threads, and results are delivered through the {@link Sink}.
 */
public interface TerminalTransport {

    /** Receives output and lifecycle events from the transport. May be called from any thread. */
    interface Sink {
        /** Bytes produced by the process or remote shell. */
        void onOutput(byte[] buffer, int offset, int length);

        /** The transport has ended. {@code message} is shown in the terminal, e.g. "[Process completed]". */
        void onExit(int exitCode, String message);
    }

    /** Begin the session with the initial window size. Must return quickly. */
    void start(int columns, int rows, int cellWidthPixels, int cellHeightPixels, Sink sink);

    /** Write user input. Called from a dedicated writer thread; may block. */
    void write(byte[] data, int offset, int count) throws IOException;

    /** Inform the far end of a new window size (TIOCSWINSZ locally, window-change request over SSH). */
    void resize(int columns, int rows, int cellWidthPixels, int cellHeightPixels);

    /** Forcefully end the session (SIGKILL locally, channel close remotely). */
    void terminate();

    /** Local process id, or -1 if this transport has no local process. */
    int getPid();

    /** Current working directory if known, else null. */
    String getCwd();
}
