# =============================================================================
# DOCKERFILE — Airline Reservation API
# =============================================================================
#
# A Dockerfile is a recipe for building an image.
# An IMAGE is a snapshot of a filesystem (OS + runtime + your app).
# A CONTAINER is a running instance of an image — isolated from the host.
#
# Think of it like this:
#   Image     = a class definition
#   Container = an instance of that class
#
# Build the image:   docker build -t airline-reservation .
# Run a container:   docker run -p 8080:8080 airline-reservation
# =============================================================================

# ── STAGE 1: BUILD ────────────────────────────────────────────────────────────
# Multi-stage builds are the key pattern for Java apps.
# Stage 1 has Maven + JDK (big, ~500 MB) and compiles the JAR.
# Stage 2 only has the JRE (small, ~200 MB) and runs the JAR.
# The final image has NO Maven, NO source code — just what's needed to run.

FROM eclipse-temurin:17-jdk-alpine AS builder
# FROM <image>:<tag> AS <name>
#   eclipse-temurin = the official OpenJDK distribution
#   17-jdk-alpine   = Java 17 JDK on Alpine Linux (a tiny ~5 MB Linux distro)
#   AS builder       = name this stage so stage 2 can copy from it

WORKDIR /app
# WORKDIR sets the working directory for all following commands.
# Creates the directory if it doesn't exist. Prefer this over RUN mkdir && cd.

# Copy dependency descriptors first — before source code.
# WHY: Docker caches each layer. If pom.xml hasn't changed, Docker reuses the
# cached "mvn dependency:go-offline" layer and skips re-downloading ~50 MB of jars.
# If you copied everything at once, any source change would bust the dep cache.
COPY pom.xml .
RUN mvn dependency:go-offline -B
# -B = batch mode (no interactive prompts, cleaner CI output)

# Now copy source — this layer busts cache on every code change, which is fine
# because the expensive dependency download above is already cached.
COPY src ./src

# Package the app into a fat JAR (includes all dependencies inside the jar).
# -DskipTests because we run tests in CI before building the image, not during.
RUN mvn package -DskipTests -B

# ── STAGE 2: RUNTIME ──────────────────────────────────────────────────────────
# Start fresh from a minimal image — no JDK, no Maven, no source code.

FROM eclipse-temurin:17-jre-alpine
# 17-jre-alpine = Java 17 JRE only (can run .class files, can't compile them)
# This makes the final image roughly half the size of a JDK image.

WORKDIR /app

# Security best practice: never run as root inside a container.
# If an attacker exploits the app, they get a low-privilege user, not root.
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser

# Copy ONLY the compiled JAR from the builder stage.
# Nothing else from stage 1 comes with it.
COPY --from=builder /app/target/airline-reservation-0.0.1-SNAPSHOT.jar app.jar

# EXPOSE documents which port the app listens on.
# It does NOT actually open the port — that happens with -p at runtime.
# It's documentation for humans and tools like docker-compose.
EXPOSE 8080

# ENTRYPOINT is the command that runs when the container starts.
# Using the exec form (JSON array) is preferred over the shell form ("java -jar ...")
# because it makes the Java process PID 1, which receives OS signals correctly
# (e.g. SIGTERM on docker stop → graceful Spring Boot shutdown).
ENTRYPOINT ["java", "-jar", "app.jar"]

# To pass JVM flags at runtime:
#   docker run -e JAVA_OPTS="-Xmx512m" airline-reservation
# Or override the entrypoint entirely:
#   docker run airline-reservation java -Xmx256m -jar app.jar