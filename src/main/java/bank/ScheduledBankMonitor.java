package bank;

import java.io.PrintStream;

final class ScheduledBankMonitor implements Runnable {
    private final TransferDispatcher dispatcher;
    private final PrintStream output;

    ScheduledBankMonitor(TransferDispatcher dispatcher, PrintStream output) {
        this.dispatcher = dispatcher;
        this.output = output;
    }

    @Override
    public void run() {
        output.printf("[POOL MONITOR] received=%d completed=%d waiting=%d invariant=pending%n",
            dispatcher.received(), dispatcher.completed(), dispatcher.waiting());
    }
}
