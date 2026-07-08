package com.airline.concurrency;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * SYNCHRONIZATION IN PARALLEL PROCESSING
 *
 * Context: Flight.reserveSeat() in this codebase does availableSeats--.
 * That works fine when requests arrive one at a time. Under concurrent load it
 * breaks: two threads can both read the same count, both decide "yes, seats
 * available", and both decrement — the plane is now overbooked.
 *
 * This file demonstrates the problem and four ways to fix it, ranked by
 * complexity and use-case fit.
 *
 * Run main() to see each approach produce live output.
 *
 * Reading order:
 *   UnsafeInventory           — see the problem
 *   SynchronizedInventory     — simplest fix
 *   AtomicInventory           — lock-free fix, good under high contention
 *   ReentrantLockInventory    — explicit locking with extra control
 *   SemaphoreInventory        — most semantically natural for "N seats"
 */
public class SeatBookingConcurrencyDemo {

    static final int INITIAL_SEATS   = 10;
    static final int BOOKING_THREADS = 25; // intentionally more threads than seats

    public static void main(String[] args) throws InterruptedException {
        System.out.println("=== Synchronization Demo: Concurrent Seat Booking ===\n");
        System.out.printf("Seats: %d   Concurrent booking attempts: %d%n%n",
                INITIAL_SEATS, BOOKING_THREADS);

        runDemo("1. Unsafe (no synchronization)",  new UnsafeInventory(INITIAL_SEATS));
        runDemo("2. synchronized keyword",         new SynchronizedInventory(INITIAL_SEATS));
        runDemo("3. AtomicInteger (CAS, no lock)", new AtomicInventory(INITIAL_SEATS));
        runDemo("4. ReentrantLock",                new ReentrantLockInventory(INITIAL_SEATS));
        runDemo("5. Semaphore",                    new SemaphoreInventory(INITIAL_SEATS));
    }

    /**
     * Spins up BOOKING_THREADS threads, releases them all at once via a
     * CountDownLatch (maximising the chance of a race), then reports results.
     */
    static void runDemo(String label, Inventory inventory) throws InterruptedException {
        // startGate holds all threads at the starting line until we release them
        // simultaneously — this maximises interleaving and makes race conditions
        // much more likely to surface.
        CountDownLatch startGate  = new CountDownLatch(1);
        CountDownLatch finishLine = new CountDownLatch(BOOKING_THREADS);
        AtomicInteger  successes  = new AtomicInteger(0);

        ExecutorService pool = Executors.newFixedThreadPool(BOOKING_THREADS);
        for (int i = 0; i < BOOKING_THREADS; i++) {
            pool.submit(() -> {
                try {
                    startGate.await(); // block until all threads are ready
                    if (inventory.bookSeat()) {
                        successes.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    finishLine.countDown();
                }
            });
        }

        startGate.countDown(); // drop the gate — all threads race at once
        finishLine.await();    // wait for every thread to report in
        pool.shutdown();

        boolean overbooked = successes.get() > INITIAL_SEATS;
        System.out.printf("%-38s | booked: %2d | remaining: %2d | overbooked: %s%n",
                label,
                successes.get(),
                inventory.getAvailableSeats(),
                overbooked ? "YES ⚠" : "no");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Shared interface so runDemo() works with all five implementations
    // ─────────────────────────────────────────────────────────────────────────

    interface Inventory {
        boolean bookSeat();
        int getAvailableSeats();
    }


    // =========================================================================
    // 1. UNSAFE — mirrors Flight.reserveSeat() as it exists today
    // =========================================================================
    //
    // The bug: the check (> 0) and the decrement (--) are two separate
    // operations. The CPU can switch threads between them.
    //
    //   Thread A reads availableSeats = 1  ─┐
    //   Thread B reads availableSeats = 1  ─┤  both pass the check
    //   Thread A decrements → 0            ─┤
    //   Thread B decrements → -1           ─┘  OVERBOOKED
    //
    // This is called a "check-then-act" race condition. The result is
    // non-deterministic — it may not appear every run, which makes it
    // especially dangerous to leave in production code.
    //
    static class UnsafeInventory implements Inventory {
        private int availableSeats;

        UnsafeInventory(int seats) { this.availableSeats = seats; }

        @Override
        public boolean bookSeat() {
            if (availableSeats > 0) {   // read
                availableSeats--;       // write — NOT atomic with the read above
                return true;
            }
            return false;
        }

        @Override
        public int getAvailableSeats() { return availableSeats; }
    }


    // =========================================================================
    // 2. SYNCHRONIZED — Java's built-in mutual exclusion
    // =========================================================================
    //
    // The synchronized keyword acquires an intrinsic lock on the object before
    // entering the method and releases it on exit. Only one thread can hold the
    // lock at a time; all others block at the method entry until it is free.
    //
    // The check-then-act now happens as one uninterruptible unit.
    //
    // When to use: simplest fix, low-traffic paths, or when you need nothing
    //              beyond basic mutual exclusion.
    // Trade-off:   one thread at a time regardless of whether the operation
    //              is a read or a write (ReentrantReadWriteLock can improve this).
    //
    static class SynchronizedInventory implements Inventory {
        private int availableSeats;

        SynchronizedInventory(int seats) { this.availableSeats = seats; }

        @Override
        public synchronized boolean bookSeat() {
            if (availableSeats > 0) {
                availableSeats--;
                return true;
            }
            return false;
        }

        @Override
        public synchronized int getAvailableSeats() { return availableSeats; }
    }


    // =========================================================================
    // 3. ATOMICINTEGER — lock-free using Compare-And-Swap (CAS)
    // =========================================================================
    //
    // AtomicInteger uses a CPU instruction (CMPXCHG on x86) rather than an
    // OS-level lock. CAS means: "set the value to NEW only if it is still
    // EXPECTED right now." If another thread changed it first, CAS fails and
    // we retry with the new value.
    //
    // Loop pattern:
    //   1. Read current value
    //   2. If it is 0, bail out — nothing to book
    //   3. Try to swap current → current-1 atomically
    //   4. If CAS fails (someone else changed it), loop back to step 1
    //
    // When to use: high-contention counters, statistics, rate limiters.
    // Trade-off:   threads spin instead of blocking — great for short waits,
    //              worse if contention is so high that CAS rarely succeeds.
    //
    static class AtomicInventory implements Inventory {
        private final AtomicInteger availableSeats;

        AtomicInventory(int seats) { this.availableSeats = new AtomicInteger(seats); }

        @Override
        public boolean bookSeat() {
            int current;
            do {
                current = availableSeats.get();
                if (current <= 0) return false;
            } while (!availableSeats.compareAndSet(current, current - 1));
            // compareAndSet returns false if the value changed between get() and now;
            // the loop retries until we win the CAS or confirm there are no seats left.
            return true;
        }

        @Override
        public int getAvailableSeats() { return availableSeats.get(); }
    }


    // =========================================================================
    // 4. REENTRANTLOCK — explicit locking with more control than synchronized
    // =========================================================================
    //
    // ReentrantLock provides the same mutual exclusion as synchronized but
    // exposes it as an object so you can do things synchronized cannot:
    //
    //   tryLock()            — attempt once, return false instead of blocking
    //   tryLock(n, SECONDS)  — attempt with a timeout
    //   lockInterruptibly()  — blocking wait that can be cancelled
    //   new ReentrantLock(true) — fair mode: threads acquire in arrival order,
    //                            preventing starvation (at the cost of throughput)
    //
    // The try/finally block is not optional. If the code inside throws an
    // exception and we skip unlock(), every subsequent thread blocks forever.
    //
    // When to use: you need tryLock, timeout, interruptibility, or fairness.
    // Trade-off:   more verbose; easy to forget unlock() without try/finally.
    //
    static class ReentrantLockInventory implements Inventory {
        private int availableSeats;
        private final ReentrantLock lock = new ReentrantLock();

        ReentrantLockInventory(int seats) { this.availableSeats = seats; }

        @Override
        public boolean bookSeat() {
            lock.lock();
            try {
                if (availableSeats > 0) {
                    availableSeats--;
                    return true;
                }
                return false;
            } finally {
                lock.unlock(); // executed even if an exception is thrown above
            }
        }

        @Override
        public int getAvailableSeats() {
            lock.lock();
            try { return availableSeats; } finally { lock.unlock(); }
        }
    }


    // =========================================================================
    // 5. SEMAPHORE — the most semantically natural fit for seat inventory
    // =========================================================================
    //
    // A Semaphore holds N permits. acquire() takes one permit, blocking if none
    // are available. release() returns one. tryAcquire() is the non-blocking
    // version — it returns false immediately if no permits remain.
    //
    // The fit here is conceptual: permits ARE seats. You do not track a count
    // yourself; the Semaphore is the count. The code reads like the problem.
    //
    // When to use: resource pools (DB connections, thread pools, API rate limits)
    //              wherever the thing you are protecting is a set of N identical
    //              resources.
    // Trade-off:   release() is your responsibility. Forgetting it permanently
    //              loses a permit (a seat that can never be booked again).
    //              Always pair acquire/tryAcquire with release() in a finally block
    //              when the booking can later be cancelled.
    //
    static class SemaphoreInventory implements Inventory {
        private final Semaphore semaphore;

        SemaphoreInventory(int seats) { this.semaphore = new Semaphore(seats); }

        @Override
        public boolean bookSeat() {
            // tryAcquire does not block — returns false immediately if no permits.
            // Use acquire() instead if you want to queue the thread until a seat
            // becomes available (e.g., a waitlist feature).
            return semaphore.tryAcquire();
        }

        @Override
        public int getAvailableSeats() { return semaphore.availablePermits(); }
    }
}
