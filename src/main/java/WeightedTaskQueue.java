package com.airline.scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A thread-safe priority queue for WeightedTask instances.
 *
 * Public API (four methods):
 *   enqueue(task)  — add a task; returns its Future so the caller can retrieve the result
 *   dequeue()      — block until a task is available, remove and return the highest-weight one
 *   peek()         — return the highest-weight task without removing it (null if empty)
 *   size()         — number of tasks currently waiting in the queue
 *
 * Threading model:
 *   Producers — many threads may call enqueue() concurrently.
 *   Consumer  — currently single-threaded. PriorityBlockingQueue's internal
 *               ReentrantLock makes it safe to add more consumer threads in future
 *               without any structural changes to this class.
 *
 * Why each part is safe:
 *   PriorityBlockingQueue  holds an internal ReentrantLock around every structural
 *     operation, so concurrent enqueue() calls never corrupt the heap.
 *   AtomicLong.getAndIncrement()  is a single compare-and-swap: every producer gets
 *     a unique sequence number with no lock and no collision.
 *   volatile sequenceNumber  in WeightedTask ensures the write made by a producer is
 *     visible to the consumer's compareTo() call during heap rebalancing.
 *
 * Usage:
 *   WeightedTaskQueue queue = new WeightedTaskQueue();
 *
 *   // Any number of producer threads
 *   Future<String> f = queue.enqueue(new WeightedTask<>("fetch", 10, () -> callApi()));
 *   Future<?>      g = queue.enqueue(new WeightedTask<>("log",   1,  () -> { log(); return null; }));
 *
 *   // Single consumer thread
 *   WeightedTask<?> task = queue.dequeue();   // blocks until a task arrives
 *   task.run();
 *
 *   // Producer retrieves the result after the consumer has run the task
 *   String result = f.get();
 */
public class WeightedTaskQueue {

    private final PriorityBlockingQueue<WeightedTask<?>> queue;

    // Stamps each task with a monotonically-increasing arrival number.
    // getAndIncrement() is a single atomic operation — no lock needed.
    private final AtomicLong sequenceCounter;

    public WeightedTaskQueue() {
        this.queue           = new PriorityBlockingQueue<>();
        this.sequenceCounter = new AtomicLong(0);
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Adds a task to the queue and returns its Future.
     *
     * The task is stamped with a sequence number at the moment of enqueue —
     * this is the tiebreaker when two tasks share the same weight (earlier
     * submission wins). The Future resolves once a worker calls task.run().
     *
     * @param task must not be null; must not be concurrently enqueued elsewhere
     * @return Future<T> — call .get() to block until the result is ready
     */
    public <T> Future<T> enqueue(com.airline.scheduler.WeightedTask<T> task) {
        if (task == null) throw new IllegalArgumentException("task must not be null");
        task.assignSequenceNumber(sequenceCounter.getAndIncrement());
        queue.put(task);   // put() on an unbounded PriorityBlockingQueue never blocks
        return task.getFuture();
    }

    /**
     * Removes and returns the highest-weight task.
     * Blocks without busy-waiting if the queue is empty — PriorityBlockingQueue.take()
     * uses Condition.await() internally so the thread sleeps until a producer signals it.
     *
     * If two tasks share the same weight, the one enqueued first is returned (FIFO).
     * Throws InterruptedException if the thread is interrupted while waiting — callers
     * in a worker loop should propagate the interrupt or use it as a shutdown signal.
     */
    public WeightedTask<?> dequeue() throws InterruptedException {
        return queue.take();
    }

    /**
     * Returns the highest-weight task without removing it, or null if the queue is empty.
     *
     * Note: the returned task may be taken by another thread before the caller acts on it.
     * This method is for inspection only, not for claiming work.
     */
    public WeightedTask<?> peek() {
        return queue.peek();
    }

    /** Returns the number of tasks currently waiting in the queue. */
    public int size() {
        return queue.size();
    }

    // ── Package-private — used by worker threads (e.g. TaskScheduler) ────────

    /**
     * Removes and returns the highest-weight task, or null if none arrives within
     * the timeout. Worker threads should prefer this over dequeue() so they can
     * periodically check a shutdown flag rather than blocking forever.
     */
    WeightedTask<?> poll(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }

    /**
     * Drains all pending tasks into the supplied list.
     * Use during shutdown to cancel futures for tasks that will never run:
     *
     *   List<WeightedTask<?>> unrun = new ArrayList<>();
     *   queue.drainTo(unrun);
     *   unrun.forEach(t -> t.getFuture().cancel(false));
     */
    void drainTo(List<WeightedTask<?>> destination) {
        List<WeightedTask<?>> drained = new ArrayList<>();
        queue.drainTo(drained);
        destination.addAll(drained);
    }
}