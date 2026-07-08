# fix-slow-tests skill

You are diagnosing and fixing slow-running tests. Work through the steps below in order.
Stop as soon as you find the root cause — do not apply every fix blindly.

## Step 1 — Measure first

Run the test suite with timing output and identify the slowest tests:

```bash
# Maven — print individual test durations
mvn test -Dsurefire.useFile=false 2>&1 | grep -E "Tests run:|seconds"

# JUnit standalone (task-scheduler sub-project)
cd task-scheduler && ./run-tests.sh 2>&1 | grep -E "took|ms|seconds"

# Maven — run a single slow test class to isolate it
mvn test -Dtest=SlowTestClass -Dsurefire.useFile=false
```

Do not guess which test is slow. Get the number.

## Step 2 — Classify the cause

Read the slow test(s) and match them to a category:

| # | Symptom | Root cause |
|---|---|---|
| A | `Thread.sleep(N)` in test or prod code | Hardcoded wait |
| B | Test hits a real URL, real DB, real file system | Missing test double |
| C | Test calls `Future.get()` or `CountDownLatch.await()` with no timeout | Accidental blocking |
| D | `@BeforeAll` / `@BeforeEach` builds something expensive every run | Expensive setup not shared |
| E | Tests run sequentially that could run in parallel | No parallelism configured |
| F | Test does too much — actually an integration test pretending to be a unit test | Wrong test scope |

## Step 3 — Apply the right fix

### A — Hardcoded sleep
Replace with a condition poll or a mock clock.

```java
// Bad
Thread.sleep(2000); // wait for async result

// Good — poll with a timeout instead
Awaitility.await().atMost(2, SECONDS).until(() -> result.isDone());

// Good — if the sleep is guarding a timing contract, use a fake Clock
```

If the sleep is in production code, inject a `Clock` or `Scheduler` so tests can use a fake.

### B — Real external dependency
Add a test double at the boundary. Do not mock deep inside the call chain.

```java
// Bad — real HTTP call
HttpClient client = HttpClient.newHttpClient();

// Good — inject the dependency; test supplies a stub
public MyService(HttpClient client) { this.client = client; }

// In test
HttpClient fakeClient = mock(HttpClient.class);
when(fakeClient.send(any(), any())).thenReturn(fakeResponse(200, "{}"));
MyService service = new MyService(fakeClient);
```

For databases: use an in-memory store (H2, HashMap repository) or Testcontainers if the real DB dialect matters.

### C — Blocking call without timeout
Always set a timeout on blocking waits in tests.

```java
// Bad — blocks forever if the queue has a bug
WeightedTask<?> task = queue.dequeue(); // take() blocks indefinitely

// Good — JUnit 5 @Timeout annotation
@Test
@Timeout(value = 2, unit = TimeUnit.SECONDS)
void dequeueBlocksUntilTaskAvailable() throws InterruptedException { ... }

// Good — Future with timeout
String result = future.get(1, TimeUnit.SECONDS);

// Good — CountDownLatch with assertion on return value
assertTrue(latch.await(2, TimeUnit.SECONDS), "latch did not count down in time");
```

### D — Expensive setup repeated per test
Move one-time setup to `@BeforeAll` (static in JUnit 5). Share immutable fixtures.

```java
// Bad — rebuilds the whole graph for every test method
@BeforeEach void setUp() { server = startEmbeddedServer(); }

// Good — start once, reuse
@BeforeAll static void startServer() { server = startEmbeddedServer(); }
@AfterAll  static void stopServer()  { server.stop(); }
```

Only do this when the shared resource is immutable or cleanly resetable between tests.

### E — Sequential tests that could run in parallel
Enable JUnit 5 parallel execution for independent tests:

```properties
# src/test/resources/junit-platform.properties
junit.jupiter.execution.parallel.enabled=true
junit.jupiter.execution.parallel.mode.default=concurrent
junit.jupiter.execution.parallel.config.strategy=dynamic
```

Only safe when tests share no mutable static state. Add `@Isolated` to tests that must run alone.

For Maven:
```xml
<configuration>
  <parallel>methods</parallel>
  <threadCount>4</threadCount>
</configuration>
```

### F — Integration test in the unit-test layer
Move it. Unit tests should complete in milliseconds. If the test needs a real DB, real HTTP, or a real message broker, tag it and run it separately:

```java
@Tag("integration")
class MyIntegrationTest { ... }
```

```bash
# Run only unit tests in CI fast path
mvn test -Dgroups="!integration"

# Run integration tests separately (slower CI stage)
mvn test -Dgroups="integration"
```

## Step 4 — Verify the fix

Re-run the previously slow test in isolation and confirm the duration dropped:

```bash
mvn test -Dtest=TheFixedTest -Dsurefire.useFile=false
```

Then run the full suite to confirm no regressions:

```bash
mvn test
```

## What NOT to do

- Do not increase timeouts to make a flaky test pass — find the race condition.
- Do not add `Thread.sleep()` as a fix for a race — it trades a definite fail for a probabilistic pass.
- Do not mock things that are not external dependencies (mocking `ArrayList`, `String`, etc. is a sign the design needs work).
- Do not skip slow tests (`@Disabled`) without a plan to fix them — they rot.
