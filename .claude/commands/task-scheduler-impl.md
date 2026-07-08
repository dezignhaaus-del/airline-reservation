# task-scheduler-impl skill

You are implementing `TaskScheduler.java` — the execution engine for the `task-scheduler/` sub-project.
`TaskScheduler` owns worker threads and runs tasks pulled from a `WeightedTaskQueue`.

Read `task-scheduler.md` first for the threading model, ordering contract, and design rules.

## Responsibility boundary

| Class | Owns |
|---|---|
| `WeightedTask` | Task data + `Callable<T>` + `Future<T>` |
| `WeightedTaskQueue` | Thread-safe priority storage |
| **`TaskScheduler`** | Lifecycle (start/shutdown) + worker threads that call `dequeue()` and `task.run()` |

`TaskScheduler` must NOT touch `compareTo`, sequence numbers, or `FutureTask` internals. It just calls `queue.enqueue(task)` and `queue.dequeue()` / `task.run()`.

## Public API — implement exactly these four methods

```java
public TaskScheduler(int workerCount)  // how many consumer threads to start
public void start()                    // create and start worker threads; idempotent if already started
public <T> Future<T> submit(WeightedTask<T> task)  // delegates to queue.enqueue(); returns Future<T>
public void shutdown()                 // signal workers to stop; wait for in-flight tasks to finish
```

No other public methods.

## Worker thread loop

Each worker thread runs this loop:

```java
while (!shutdownRequested) {
    WeightedTask<?> task = queue.poll(200, TimeUnit.MILLISECONDS);
    if (task != null) task.run();
}
```

Use `poll(timeout, unit)` — not `dequeue()` — so threads wake up periodically and can observe `shutdownRequested`.
`poll` is package-private on `WeightedTaskQueue`; the scheduler is in the same package so this is fine.

## Shutdown contract

`shutdown()` must:
1. Set `shutdownRequested = true` (a `volatile boolean` — write must be visible to worker threads).
2. Join every worker thread (wait for it to finish its current task and exit the loop).
3. Be safe to call more than once.

## Thread-safety rules

| Field | Type | Why |
|---|---|---|
| `shutdownRequested` | `volatile boolean` | Worker threads poll this; no lock needed for a single boolean flag |
| `workers` | `List<Thread>` | Written once in `start()`, read in `shutdown()` — safe with a `volatile` list reference or synchronized block |
| `started` | `AtomicBoolean` | Guard idempotent `start()` with `compareAndSet(false, true)` |

## Error handling inside worker threads

Wrap `task.run()` in a `try/catch(Exception)`. Do not let an exception in one task kill the worker thread. The exception is already captured inside the `FutureTask` — the worker thread does not need to do anything with it.

```java
try {
    task.run();
} catch (Exception ignored) {
    // FutureTask.run() captures the exception; it surfaces via Future.get()
    // Workers must not die on task failure
}
```

## File location

```
task-scheduler/TaskScheduler.java
```

Same package: `package com.airline.scheduler;`

## Tests to add in WeightedTaskQueueTest.java

After implementing, add a `TaskSchedulerTest.java` covering:

- `submit()` returns a `Future` whose `.get()` returns the Callable's result.
- Tasks run in weight order (submit low then high; high finishes first).
- `shutdown()` waits for the in-flight task to complete before returning.
- Worker thread does not die when a task throws — next task still runs.
- `start()` twice does not create double the workers.

Run with:
```
cd task-scheduler && run-tests.bat     # Windows
cd task-scheduler && ./run-tests.sh    # Mac / Linux / WSL
```

## Minimal skeleton

```java
package com.airline.scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class TaskScheduler {
    private final int workerCount;
    private final WeightedTaskQueue queue;
    private final List<Thread> workers = new ArrayList<>();
    private volatile boolean shutdownRequested = false;
    private final AtomicBoolean started = new AtomicBoolean(false);

    public TaskScheduler(int workerCount) {
        if (workerCount < 1) throw new IllegalArgumentException("workerCount must be >= 1");
        this.workerCount = workerCount;
        this.queue = new WeightedTaskQueue();
    }

    public void start() {
        if (!started.compareAndSet(false, true)) return; // idempotent
        for (int i = 0; i < workerCount; i++) {
            Thread worker = new Thread(this::workerLoop, "task-worker-" + i);
            worker.setDaemon(false);
            workers.add(worker);
            worker.start();
        }
    }

    public <T> Future<T> submit(WeightedTask<T> task) {
        return queue.enqueue(task);
    }

    public void shutdown() {
        shutdownRequested = true;
        for (Thread worker : workers) {
            try { worker.join(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }

    private void workerLoop() {
        while (!shutdownRequested) {
            try {
                WeightedTask<?> task = queue.poll(200, TimeUnit.MILLISECONDS);
                if (task != null) {
                    try { task.run(); } catch (Exception ignored) {}
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }
}
```