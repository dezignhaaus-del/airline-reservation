# Docker — How It Works (for this project)

## The Mental Model

```
Your machine                         Container
─────────────────────────────────    ──────────────────────────────
OS (Windows / macOS / Linux)         Alpine Linux  (tiny, ~5 MB)
  └─ Docker Engine                     └─ JRE 17
       └─ Container ──────────────────── └─ airline-reservation.jar
            port 8080 ◄───────────────────── port 8080
```

A **container** is an isolated process with its own filesystem, network stack, and process tree. It shares the host OS kernel but can't see other containers' files or processes by default.

An **image** is the read-only blueprint. A container is an image brought to life.

---

## What Each File Does

```
project root/
├── Dockerfile          ← recipe to build the image (2-stage: build + runtime)
├── docker-compose.yml  ← defines services and how they connect
└── .dockerignore       ← what NOT to send to Docker during build
```

---

## The Two-Stage Build (Why It Matters)

```
Stage 1 "builder"                    Stage 2 (final image)
────────────────────────────         ────────────────────────────
eclipse-temurin:17-jdk-alpine        eclipse-temurin:17-jre-alpine
  Maven (~120 MB)                      (no Maven)
  JDK — compiler included              JRE only — can run, not compile
  Source code                          (no source code)
  pom.xml                              (no pom.xml)
  ──────────────────────               ──────────────────────
  Compiles → fat JAR          ──►      ONLY the JAR  (~50 MB total image)
```

Without multi-stage builds, the final image would include the JDK, Maven, and source — roughly 600 MB. The two-stage approach produces a ~200 MB image.

---

## Layer Caching (Why `COPY pom.xml` Comes Before `COPY src`)

Each Dockerfile instruction creates a **layer**. Docker caches layers and only rebuilds from the first changed layer downward.

```dockerfile
COPY pom.xml .          ← Layer A: only busts when pom.xml changes
RUN mvn dependency:go-offline   ← Layer B: skipped on cache hit (~50 MB download)
COPY src ./src          ← Layer C: busts on every code change (that's fine)
RUN mvn package         ← Layer D: rebuilds from source (fast, deps already cached)
```

If you wrote `COPY . .` first, any source change would bust the dep-download layer and re-download all jars every build.

---

## Quick Reference — Commands

```bash
# ── Build ──────────────────────────────────────────────────────────────────

# Build the image and tag it "airline-reservation"
docker build -t airline-reservation .

# Build with no cache (force full rebuild)
docker build --no-cache -t airline-reservation .

# ── Run (single container, no compose) ────────────────────────────────────

# Start the container, expose port 8080
docker run -p 8080:8080 airline-reservation

# Start in background (detached)
docker run -d -p 8080:8080 --name airline-api airline-reservation

# Stream logs from the running container
docker logs -f airline-api

# Stop the container
docker stop airline-api

# ── Docker Compose (recommended) ──────────────────────────────────────────

# Build and start
docker compose up --build

# Start in background
docker compose up -d --build

# Stream logs
docker compose logs -f api

# Stop (keeps containers)
docker compose stop

# Stop and remove containers
docker compose down

# Stop, remove containers, AND delete volumes (wipes the DB if you add one)
docker compose down -v

# ── Inspect ───────────────────────────────────────────────────────────────

# List running containers
docker ps

# List all containers (including stopped)
docker ps -a

# List images
docker images

# Open a shell inside a running container (for debugging)
docker exec -it airline-api sh

# See how big each layer is
docker history airline-reservation

# See image metadata
docker inspect airline-reservation

# ── Cleanup ───────────────────────────────────────────────────────────────

# Remove a stopped container
docker rm airline-api

# Remove an image
docker rmi airline-reservation

# Remove ALL unused images, containers, networks, and build cache
docker system prune -a
```

---

## How Compose Networking Works

Compose creates a private network for all services in the file. Services find each other by **service name** (used as a hostname), not by IP.

```
docker-compose.yml services:
  api  →  reachable at http://api:8080  (from other containers)
  db   →  reachable at jdbc:postgresql://db:5432/airline

From your machine:
  api  →  http://localhost:8080         (via the ports: mapping)
  db   →  localhost:5432                (if you expose the db port)
```

---

## Environment Variables — The Right Way

Never hardcode secrets in the Dockerfile or docker-compose.yml. Use a `.env` file:

```bash
# .env  (gitignored)
JWT_SECRET=super-secret-key
DB_PASSWORD=my-db-password
```

```yaml
# docker-compose.yml
services:
  api:
    env_file:
      - .env          # Docker loads all KEY=VALUE pairs into the container
```

Or reference individual variables:

```yaml
environment:
  JWT_SECRET: ${JWT_SECRET}   # reads from the host's environment or .env file
```

---

## Connecting Docker to the Terraform Infrastructure

The Terraform setup in `infrastructure/` deploys to an EC2 instance. Docker fits in like this:

```
Developer machine
  └─ docker build -t airline-reservation .
  └─ docker tag airline-reservation <account>.dkr.ecr.us-east-1.amazonaws.com/airline-reservation:latest
  └─ docker push → AWS ECR (Elastic Container Registry — Docker Hub but private)

EC2 instance (created by Terraform)
  └─ docker pull from ECR
  └─ docker run -p 8080:8080 airline-reservation
```

Or skip EC2 entirely and use **ECS** (Elastic Container Service) — AWS manages the containers for you. The Terraform would change but the Dockerfile stays the same.