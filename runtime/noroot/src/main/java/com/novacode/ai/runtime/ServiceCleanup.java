package com.novacode.ai.runtime;

import java.util.concurrent.Executor;

final class ServiceCleanup {
    static void start(Runnable cleanup, Runnable completion, Executor serviceThread) {
        new Thread(() -> {
            try { cleanup.run(); }
            finally { serviceThread.execute(completion); }
        }, "NovaCodeServiceCleanup").start();
    }
}
