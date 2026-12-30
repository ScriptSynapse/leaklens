package com.leaklens.cli;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.leaklens.project.CleanFileStore;

/** Starts the command line. */
public final class LeakLensCli {

    private static final long STOP_SECONDS = 10;

    private LeakLensCli() {
    }

    public static void main(String[] arguments) {
        CountDownLatch finished = new CountDownLatch(1);
        Thread stopper = stopper(Thread.currentThread(), finished);
        Runtime.getRuntime().addShutdownHook(stopper);
        ExitCode code;
        try {
            // Without PrintStream, which would hide that a report could not be written.
            code = new CommandLine(new FileOutputStream(FileDescriptor.out), System.out.charset(),
                    System.err, System.console() != null, CleanFileStore.usual(System.getenv()))
                    .run(List.of(arguments));
        } finally {
            finished.countDown();
        }
        try {
            Runtime.getRuntime().removeShutdownHook(stopper);
        } catch (IllegalStateException e) {
            return; // The user has just cancelled, and the other thread ends the program.
        }
        System.exit(code.number());
    }

    /**
     * Java runs this when the user presses Ctrl+C. Java would then end with a number of its own,
     * so this waits until the work has stopped and ends the program with the documented one.
     */
    private static Thread stopper(Thread worker, CountDownLatch finished) {
        return new Thread(() -> {
            worker.interrupt();
            try {
                finished.await(STOP_SECONDS, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                // The program ends anyway.
            }
            Runtime.getRuntime().halt(ExitCode.INCOMPLETE.number());
        }, "leaklens-stop");
    }
}
