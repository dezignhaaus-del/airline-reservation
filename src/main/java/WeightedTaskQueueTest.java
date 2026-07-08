package com.airline.scheduler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class WeightedTaskQueueTest {

    private WeightedTaskQueue queue;

    @BeforeEach
    void setUp() {
        queue = new WeightedTaskQueue();
    }

    // ── Ordering ──────────────────────────────────────────────────────────────

    @Test
    void higherWeightDequeuedFirst() throws InterruptedException {
        queue.enqueue(new WeightedTask<>("low",  1,  () -> null));
        queue.enqueue(new WeightedTask<>("high", 10, () -> null));
        queue.enqueue(new WeightedTask<>("mid",  5,  () -> null));

        assertEquals("high", queue.dequeue().getName());
        assertEquals("mid",  queue.dequeue().getName());
        assertEquals("low",  queue.dequeue().getName());
    }

    @Test
    void equalWeightFollowsFifoOrder() throws InterruptedException {
        queue.enqueue(new WeightedTask<>("first",  5, () -> null));
        queue.enqueue(new WeightedTask<>("second", 5, () -> null));
        queue.enqueue(new WeightedTask<>("third",  5, () -> null));

        assertEquals("first",  queue.dequeue().getName());
        assertEquals("second", queue.dequeue().getName());
        assertEquals("third",  queue.dequeue().getName());
    }

    @Test
    void mixedWeightAndFifoOrdering() throws InterruptedException {
        queue.enqueue(new WeightedTask<>("a", 10, () -> null));
        queue.enqueue(new WeightedTask<>("b", 10, () -> null)); // same weight, submitted later
        queue.enqueue(new WeightedTask<>("c", 20, () -> null));
        queue.enqueue(new WeightedTask<>("d", 5,  () -> null));

        // c(20) → a(10,seq=0) → b(10,seq=1) → d(5)
        assertEquals("c", queue.dequeue().getName());
        assertEquals("a", queue.dequeue().getName());
        assertEquals("b", queue.dequeue().getName());
        assertEquals("d", queue.dequeue().getName());
    }

    // ── Callable / Future ─────────────────────────────────────────────────────

    @Test
    void callableResultIsAccessibleViaFuture() throws Exception {
        Future<String> future = queue.enqueue(new WeightedTask<>("greet", 1, () -> "hello"));

        assertFalse(future.isDone());

        queue.dequeue().run();

        assertTrue(future.isDone());
        assertEquals("hello", future.get());
    }

    @Test
    void callableComputationIsCorrect() throws Exception {
        Future<Integer> future = queue.enqueue(new WeightedTask<>("sum", 5, () -> 2 + 2));

        queue.dequeue().run();

        assertEquals(4, future.get());
    }

    @Test
    void callableExceptionSurfacesAsExecutionException() throws InterruptedException {
        Future<String> future = queue.enqueue(new WeightedTask<>("boom", 1,
                () -> { throw new RuntimeException("task failed"); }));

        queue.dequeue().run();

        // FutureTask wraps thrown exceptions in ExecutionException
        ExecutionException ex = assertThrows(ExecutionException.class, future::get);
        assertEquals("task failed", ex.getCause().getMessage());
    }

    @Test
    void runningTaskTwiceIsNoOp() throws Exception {
        AtomicInteger counter = new AtomicInteger(0);
        // counter::incrementAndGet is a Callable<Integer> — returns the new count
        queue.enqueue(new WeightedTask<>("once", 1, counter::incrementAndGet));

        WeightedTask<?> task = queue.dequeue();
        task.run();
        task.run(); // FutureTask.run() is a no-op after first execution

        assertEquals(1, counter.get());
    }

    // ── peek() ────────────────────────────────────────────────────────────────

    @Test
    void peekReturnsHighestPriorityWithoutRemoving() {
        queue.enqueue(new WeightedTask<>("low",  1, () -> null));
        queue.enqueue(new WeightedTask<>("high", 9, () -> null));

        WeightedTask<?> peeked = queue.peek();

        assertEquals("high", peeked.getName());
        assertEquals(2, queue.size()); // peek must not consume the task
    }

    @Test
    void peekOnEmptyQueueReturnsNull() {
        assertNull(queue.peek());
    }

    // ── size() ────────────────────────────────────────────────────────────────

    @Test
    void sizeReflectsEnqueueAndDequeue() throws InterruptedException {
        assertEquals(0, queue.size());

        queue.enqueue(new WeightedTask<>("a", 1, () -> null));
        queue.enqueue(new WeightedTask<>("b", 2, () -> null));
        assertEquals(2, queue.size());

        queue.dequeue();
        assertEquals(1, queue.size());

        queue.dequeue();
        assertEquals(0, queue.size());
    }

    // ── Validation ────────────────────────────────────────────────────────────

    @Test
    void enqueueNullTaskThrowsIllegalArgument() {
        assertThrows(IllegalArgumentException.class, () -> queue.enqueue(null));
    }

    @Test
    void blankNameThrowsIllegalArgument() {
        assertThrows(IllegalArgumentException.class,
                () -> new WeightedTask<>("  ", 1, () -> null));
    }

    @Test
    void nullCallableThrowsIllegalArgument() {
        java.util.concurrent.Callable<String> nullCallable = null;
        assertThrows(IllegalArgumentException.class,
                () -> new WeightedTask<>("task", 1, nullCallable));
    }

    // ── drainTo / cancel ─────────────────────────────────────────────────────

    @Test
    void drainToCancelsPendingFutures() {
        Future<?> f1 = queue.enqueue(new WeightedTask<>("a", 1, () -> null));
        Future<?> f2 = queue.enqueue(new WeightedTask<>("b", 2, () -> null));

        List<WeightedTask<?>> drained = new ArrayList<>();
        queue.drainTo(drained);
        drained.forEach(t -> t.getFuture().cancel(false));

        assertEquals(0, queue.size());
        assertTrue(f1.isCancelled());
        assertTrue(f2.isCancelled());
    }

    // ── Concurrency ───────────────────────────────────────────────────────────

    @Test
    void concurrentEnqueuesLoseNoTasks() throws InterruptedException {
        int threadCount    = 10;
        int tasksPerThread = 200;

        CountDownLatch gate = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threadCount);

        ExecutorService pool = Executors.newFixedThreadPool(threadCount);
        for (int t = 0; t < threadCount; t++) {
            final int id = t;
            pool.submit(() -> {
                try {
                    gate.await(); // all threads wait here, then flood together
                    for (int i = 0; i < tasksPerThread; i++) {
                        queue.enqueue(new WeightedTask<>("t" + id + "-" + i, i % 10, () -> null));
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            });
        }

        gate.countDown();
        done.await(5, TimeUnit.SECONDS);
        pool.shutdown();

        assertEquals(threadCount * tasksPerThread, queue.size(),
                "No tasks should be lost under concurrent access");
    }

    @Test
    void concurrentEnqueueAndDequeueRunsEveryTaskExactlyOnce() throws Exception {
        int taskCount = 500;
        AtomicInteger executed = new AtomicInteger(0);

        // Producer submits 500 Callables, each incrementing the counter
        ExecutorService producer = Executors.newSingleThreadExecutor();
        producer.submit(() -> {
            for (int i = 0; i < taskCount; i++) {
                queue.enqueue(new WeightedTask<>("task-" + i, i % 5, executed::incrementAndGet));
            }
        });

        // Consumer drains and runs every task
        ExecutorService consumer = Executors.newSingleThreadExecutor();
        consumer.submit(() -> {
            int ran = 0;
            while (ran < taskCount) {
                try {
                    WeightedTask<?> task = queue.poll(100, TimeUnit.MILLISECONDS);
                    if (task != null) { task.run(); ran++; }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });

        producer.shutdown();
        consumer.shutdown();
        consumer.awaitTermination(3, TimeUnit.SECONDS);

        assertEquals(taskCount, executed.get(), "Every task must run exactly once");
    }
}