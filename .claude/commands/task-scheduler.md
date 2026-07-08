# task-scheduler skill

You are working on the `task-scheduler/` sub-project — a thread-safe weighted task queue written in plain Java (no build system, no framework).

## File locations

```
task-scheduler/
├── WeightedTask.java           — the task: name, weight, Callable<T>
├── WeightedTaskQueue.java      — the queue: enqueue / dequeue / peek / size
└── WeightedTaskQueueTest.java  — JUnit 5 tests
```

## Confirmed requirements

you are building a background task scheduler. 


- Each task has a **name** (non-blank String), a **numeric weight** (int, higher = more important), and a **Callable\<T\>** to execute.
- `enqueue(task)` — adds a task; returns `Future<T>` so the caller can retrieve the result.
- `dequeue()` —  removes and returns the highest-weight one.
- `peek()` — returns the highest-weight task without removing it; returns null if empty.
- `size()` — returns the number of tasks

## Threading model (hard constraints — do not relax)

- **Multiple producers** may call nqueue()` concurrently.
- **Single consumer** may call 'dequeue'`e but this may change sso design accordingly
- dequeue on an empty queue should block until a task is available without busy waiting

## How thread-safety is achieved — do not change these without strong justification

| Mechanism | Purpose |
|---|---|
| `PriorityBlockingQueue` | Structural locking on all heap operations |
| `AtomicLong.getAndIncrement()` | Unique sequence numbers under concurrent enqueues |
| `volatile sequenceNumber` in `WeightedTask` | Write visibility from producer thread to consumer's `compareTo()` |

## Ordering contract

- Higher weight → dequeued first.
- Equal weight → earlier `enqueue()` call wins (FIFO). Enforced by the `sequenceNumber` stamped in `enqueue()`.
- `compareTo` is the only place ordering is decided. Do not add ordering logic elsewhere.

## Design rules

- `WeightedTask` is the only place `compareTo` logic lives.
- `sequenceNumber` is set **exactly once** by `WeightedTaskQueue.enqueue()` via the package-private `assignSequenceNumber()`. It must never be set by the caller.
- `run()` on `WeightedTask` is package-private — only the consumer calls it, never the producer.
- No `Runnable` support — was removed to match requirements. Fire-and-forget work uses `Callable<Void>` returning `null`.
- No Spring, no Maven, no external dependencies beyond JUnit 5 in tests.

## What to do when asked to add a feature

1. Check it against the requirements above first.
2. If it extends the threading model (e.g. multiple consumers), ask before implementing.
3. Keep `WeightedTask` and `WeightedTaskQueue` focused — do not add scheduling, retry logic, or execution to these classes. That belongs in a separate `TaskScheduler` class (not yet built).
4. Add or update tests in `WeightedTaskQueueTest.java` for every behaviour change.
5. Use `() -> null` for no-op `Callable<Void>` in tests, never `() -> {}`.

## Running the tests

Dependencies are in `task-scheduler/lib/junit-standalone.jar` (gitignored).
Re-download if missing: `/task-scheduler-deps`

```bash
# Mac / Linux / WSL
cd task-scheduler && ./run-tests.sh

# Windows
cd task-scheduler && run-tests.bat
```