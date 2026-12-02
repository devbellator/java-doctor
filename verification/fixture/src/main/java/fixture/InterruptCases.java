package fixture;

import static java.lang.Thread.currentThread;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.function.BooleanSupplier;

class InterruptCases {
    void startWithoutWaiting(CountDownLatch ready, Runnable work) {
        try {
            ready.await();
        } catch (InterruptedException ignored) { // expect SwallowedInterruptedException
        }
        work.run();
    }

    void keepPolling(BlockingQueue<Runnable> jobs, BooleanSupplier running) {
        while (running.getAsBoolean()) {
            try {
                jobs.take().run();
            } catch (InterruptedException ignored) { // expect SwallowedInterruptedException
                // Retry on the next iteration.
            }
        }
    }

    void keepWorkingAfterEitherFailure(boolean wait, CountDownLatch ready, Closeable stream, Runnable work) {
        if (wait) {
            try {
                ready.await();
                stream.close();
            } catch (IOException | java.lang.InterruptedException ignored) { // expect SwallowedInterruptedException
            }
        }
        work.run();
    }

    void retryExplicitly(CountDownLatch ready, BooleanSupplier running) {
        while (running.getAsBoolean()) {
            try {
                ready.await();
            } catch (InterruptedException ignored) { // expect SwallowedInterruptedException
            }
            continue;
        }
    }

    int startMoreWork(CountDownLatch ready, BlockingQueue<?> jobs) {
        try {
            ready.await();
        } catch (InterruptedException ignored) { // expect SwallowedInterruptedException
        }
        int remaining = jobs.size();
        return remaining;
    }

    interface Job {
        void interrupt();
    }

    void dispatchToJob(CountDownLatch ready, Job job) {
        try {
            ready.await();
        } catch (InterruptedException ignored) { // expect SwallowedInterruptedException
        }
        job.interrupt();
    }

    void restoreInCatch(CountDownLatch ready, Runnable work) {
        try {
            ready.await();
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
        }
        work.run();
    }

    void restoreAfterCatch(CountDownLatch ready, Runnable work) {
        try {
            ready.await();
        } catch (InterruptedException ignored) {
        }
        currentThread().interrupt();
        work.run();
    }

    void restoreThroughLocal(CountDownLatch ready, Runnable work) {
        Thread worker = currentThread();
        try {
            ready.await();
        } catch (InterruptedException ignored) {
        }
        worker.interrupt();
        work.run();
    }

    void lookUpThreadAfterCatch(CountDownLatch ready, Runnable work) {
        try {
            ready.await();
        } catch (InterruptedException ignored) {
        }
        Thread worker = currentThread();
        worker.interrupt();
        work.run();
    }

    void restoreInFinally(CountDownLatch ready, Runnable work) {
        try {
            ready.await();
        } catch (InterruptedException ignored) {
        } finally {
            currentThread().interrupt();
        }
        work.run();
    }

    void propagate(CountDownLatch ready, Runnable work) throws InterruptedException {
        try {
            ready.await();
        } catch (InterruptedException cancelled) {
            throw cancelled;
        }
        work.run();
    }

    void exitWorker(CountDownLatch ready, Runnable work) {
        try {
            ready.await();
        } catch (InterruptedException cancelled) {
            return;
        }
        work.run();
    }

    void endOfWorker(CountDownLatch ready) {
        try {
            ready.await();
        } catch (InterruptedException ignored) {
        }
    }

    boolean returnFromWorker(CountDownLatch ready) {
        try {
            ready.await();
        } catch (InterruptedException ignored) {
        }
        return false;
    }

    int returnStatus(CountDownLatch ready) {
        try {
            ready.await();
        } catch (InterruptedException ignored) {
        }
        int stopped = 0;
        return stopped;
    }

    void waitOnce(CountDownLatch ready) {
        do {
            try {
                ready.await();
            } catch (InterruptedException ignored) {
            }
        } while (false);
    }

    void deferred(CountDownLatch ready, Runnable work) {
        Runnable task = () -> {
            try {
                ready.await();
            } catch (InterruptedException ignored) {
            }
        };
        task.run();
        work.run();
    }

    void broadCatch(CountDownLatch ready, Runnable work) {
        try {
            ready.await();
        } catch (Exception ignored) {
        }
        work.run();
    }

    static class Unrelated {
        static class InterruptedException extends Exception {}

        void sameName(Runnable work) {
            try {
                throw new InterruptedException();
            } catch (InterruptedException ignored) {
            }
            work.run();
        }
    }
}
