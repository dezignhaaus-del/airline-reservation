# task-scheduler-deps skill

Add the required test dependencies to the `task-scheduler/` sub-project.

## What is needed

The test file `WeightedTaskQueueTest.java` uses JUnit Jupiter (JUnit 5).
There is no build system — dependencies are plain JARs placed in `task-scheduler/lib/`.

Required JAR — JUnit Platform Console Standalone (fat jar, contains everything):
  Group:    org.junit.platform
  Artifact: junit-platform-console-standalone
  Version:  1.10.1
  URL:      https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.10.1/junit-platform-console-standalone-1.10.1.jar

## Steps to perform

1. Create the folder `task-scheduler/lib/` if it does not exist.

2. Download the JAR into `task-scheduler/lib/` using curl:
   curl -L -o task-scheduler/lib/junit-standalone.jar \
     https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.10.1/junit-platform-console-standalone-1.10.1.jar

3. Create `task-scheduler/run-tests.sh` (Mac / Linux / WSL):
   #!/bin/bash
   set -e
   cd "$(dirname "$0")"
   javac -cp lib/junit-standalone.jar *.java
   java -cp .:lib/junit-standalone.jar \
     org.junit.platform.console.ConsoleLauncher \
     --scan-classpath \
     --include-classname='.*Test'

4. Create `task-scheduler/run-tests.bat` (Windows cmd):
   @echo off
   cd /d %~dp0
   javac -cp lib\junit-standalone.jar *.java
   java -cp .;lib\junit-standalone.jar ^
     org.junit.platform.console.ConsoleLauncher ^
     --scan-classpath ^
     --include-classname=.*Test

5. Make the shell script executable:
   chmod +x task-scheduler/run-tests.sh

6. Update the skill file `task-scheduler.md` — replace the Running the tests section with:
   ## Running the tests
   First time only — download dependencies:
     /task-scheduler-deps

   Then run:
     cd task-scheduler && ./run-tests.sh        # Mac / Linux / WSL
     cd task-scheduler && run-tests.bat         # Windows

## Notes
- `lib/junit-standalone.jar` should be added to `.gitignore` — it is a binary artifact.
- The standalone JAR includes JUnit Jupiter, JUnit Platform, and the console launcher.
  No other JARs are needed.
- Java 17+ must be on PATH before running the scripts.