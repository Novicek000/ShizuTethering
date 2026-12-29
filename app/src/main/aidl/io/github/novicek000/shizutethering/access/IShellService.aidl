package io.github.novicek000.shizutethering.access;

import android.os.ParcelFileDescriptor;

interface IShellService {
    // Transaction code reserved by Shizuku for shutting the service down.
    void destroy() = 16777114;

    /** Runs a shell command. Returns the exit code, a newline, then the combined output. */
    String exec(String command, in @nullable ParcelFileDescriptor stdin, long timeoutMs) = 1;
}
