package io.github.jack4b.lekkos.shizuku;

import android.os.ParcelFileDescriptor;

interface IRemoteShell {
    // Numer transakcji zarezerwowany przez Shizuku na zamknięcie usługi.
    void destroy() = 16777114;

    int uid() = 1;

    // Wyjście płynie potokami, bo zrzuty dumpsys przekraczają limit 1 MB jednej transakcji Bindera.
    int run(in String[] argv, in ParcelFileDescriptor stdout, in ParcelFileDescriptor stderr, long timeoutMs) = 2;
}
