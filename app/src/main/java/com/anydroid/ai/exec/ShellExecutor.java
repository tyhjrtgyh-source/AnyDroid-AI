package com.anydroid.ai.exec;

import java.util.concurrent.atomic.AtomicBoolean;

public interface ShellExecutor {
    String getModeName();
    boolean isAvailable();
    ExecResult exec(String command, int timeoutSec, AtomicBoolean cancelFlag);
}
