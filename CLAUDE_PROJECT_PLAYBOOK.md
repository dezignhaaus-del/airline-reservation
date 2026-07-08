# Claude Project Playbook
# From zero to fully monitored production infrastructure

This file is the exact sequence of steps and Claude prompts to recreate
everything in this project from scratch. Copy-paste the prompts into Claude Code.

---

## PHASE 0 — Install & Configure Claude Code

```bash
# Install Claude Code globally (requires Node 18+)
npm install -g @anthropic-ai/claude-code

# Launch it in your project folder
cd my-new-project
claude
```

### Set permissions so Claude doesn't prompt you for every action

Type this inside Claude Code:

```
/config
```

Or tell Claude directly:

```
allow bash commands: mvn, docker, kubectl, terraform, git, curl, npm
```

To persist permissions for this project, say:

```
add mvn, docker, kubectl, terraform, git to project permissions
```

### Create a CLAUDE.md so Claude understands your project on every session

```
/init
```

This generates a `CLAUDE.md` file. Then refine it by saying:

```
update CLAUDE.md to document: this is a Spring Boot teaching project
demonstrating Strategy, Factory, and Builder patterns. Package layout is
controller / service / repository / model / dto / strategy / factory / exception.
No database — use in-memory HashMap repositories. Constructor injection only.
No business logic in controllers.
```

---

## PHASE 1 — Scaffold the Spring Boot Project

### Generate the project structure

Go to https://start.spring.io and download a project with:
- Java 17
- Maven
- Dependencies: Spring Web, Lombok

Then tell Claude:

```
scaffold a Spring Boot airline reservation API with this package layout:
com.airline
  controller/   - HTTP layer only, no business logic
  service/      - all business rules
  repository/   - interfaces with in-memory HashMap implementations
  model/        - plain Java objects with Lombok @Getter @Builder
  dto/          - request/response shapes separate from models
  strategy/     - pricing strategy interface and implementations
  factory/      - PricingStrategyFactory
  exception/    - custom exceptions and one @ControllerAdvice

Models: Flight (id, origin, destination, departureTime, availableSeats, basePrice)
        Booking (id, flightId, passengerName, seatClass enum, status enum, totalPrice, bookedAt)
```

### Add the Strategy pattern

```
implement the Strategy pattern for pricing:
- PricingStrategy interface with calculatePrice(Flight) -> double
- EconomyPricingStrategy: base price * 1.0
- BusinessPricingStrategy: base price * 1.8
- FirstClassPricingStrategy: base price * 2.5
- PricingStrategyFactory: single getStrategy(SeatClass) method with a switch
BookingService must call strategy.calculatePrice() — no if/else on SeatClass anywhere in the service
```

### Add the REST layer

```
add REST controllers:
- GET  /api/flights         list all flights
- GET  /api/flights/{id}    get one flight
- POST /api/bookings        create booking (triggers pricing)
- GET  /api/bookings/{id}   get booking
- DELETE /api/bookings/{id} cancel booking
- GET  /api/bookings        list all bookings

Controllers return ResponseEntity<T>. No null checks, no business logic,
no try/catch — delegate everything to the service.
```

### Add global exception handling

```
add a @RestControllerAdvice GlobalExceptionHandler that maps:
- FlightNotFoundException  → 404
- BookingException         → 400
- generic Exception        → 500

All responses return { "error": "...", "message": "..." } JSON.
Controllers must never catch exceptions.
```

### Seed some data

```
add seed data in the main application class: 5 flights with realistic
origin/destination/time/price values so the API works immediately on startup
```

### Verify it runs

```bash
mvn spring-boot:run
curl http://localhost:8080/api/flights
curl -X POST http://localhost:8080/api/bookings \
  -H "Content-Type: application/json" \
  -d '{"flightId":"FL001","passengerName":"Alice","seatClass":"BUSINESS"}'
```

---

## PHASE 2 — Tests

### Unit tests

```
write unit tests for BookingService covering:
- successful booking creation with correct price calculation for each SeatClass
- booking a flight with no available seats throws BookingException
- cancelling a booking changes status to CANCELLED and releases the seat
- cancelling an already-cancelled booking throws BookingException
- getting a non-existent booking throws BookingException
Use constructor injection in tests — no Spring context, no mocks of the strategy
```

### Cucumber integration tests

```
add Cucumber BDD tests for the full HTTP flow:
- feature file: creating a booking returns 201 with correct totalPrice
- feature file: cancelling a booking returns 200 with status CANCELLED
- feature file: getting a non-existent flight returns 404
Use Spring Boot test context and real HTTP calls via MockMvc
```

### Run tests

```bash
mvn test
mvn test -Dtest=BookingServiceTest
mvn test -Dtest=CucumberRunnerTest
```

---

## PHASE 3 — Docker

### Generate the Dockerfile

```
create a Dockerfile for this Spring Boot app using a two-stage build:
stage 1: eclipse-temurin:17-jdk-alpine with Maven — compile the fat JAR
stage 2: eclipse-temurin:17-jre-alpine — copy only the JAR, run as non-root user
explain every instruction with comments, including WHY pom.xml is copied
before src/ (layer caching)
```

### Generate docker-compose.yml

```
create docker-compose.yml that runs the API with:
- health check on GET /api/flights
- restart: unless-stopped
- environment variables from a ConfigMap pattern
- commented-out db service showing how Postgres would be added later
explain each directive
```

### Generate .dockerignore

```
create .dockerignore excluding: target/, .idea/, .git/, *.md, .env files
explain why each exclusion matters for build speed and security
```

### Test Docker locally

```bash
docker build -t airline-reservation .
docker compose up --build
curl http://localhost:8080/api/flights
docker compose down
```

---

## PHASE 4 — CI/CD (GitHub Actions)

### Generate the CI pipeline

```
create .github/workflows/ci.yml that:
- triggers on push to main and feature/** branches, and on PRs to main
- job 1 "test": setup Java 17, cache Maven, run BookingServiceTest, run CucumberRunnerTest, upload cucumber HTML report as artifact
- job 2 "build": runs only if test passes, builds the fat JAR, uploads it as artifact
- job 3 "docker": runs only if build passes, builds the Docker image (no push), uses GitHub Actions layer cache
explain every "uses:" action and every caching decision
```

### Generate the CD pipeline

```
create .github/workflows/cd.yml that:
- triggers only on push to main
- uses concurrency group "production" with cancel-in-progress
- job 1 "build-and-push": builds JAR, logs into AWS ECR, builds and pushes Docker image tagged with git SHA AND latest
- job 2 "deploy": SSHs into EC2 (using appleboy/ssh-action), pulls the new image, stops the old container, starts the new one, health-checks with curl, posts a summary to GITHUB_STEP_SUMMARY
list all required GitHub Secrets with descriptions
```

### Set up GitHub Secrets

In GitHub → Settings → Secrets and variables → Actions, add:

| Secret | Value |
|---|---|
| `AWS_ACCESS_KEY_ID` | IAM user key |
| `AWS_SECRET_ACCESS_KEY` | IAM user secret |
| `AWS_ACCOUNT_ID` | 12-digit account number |
| `EC2_HOST` | public IP from Terraform output |
| `EC2_SSH_KEY` | full contents of your .pem file |

---

## PHASE 5 — Infrastructure (Terraform)

### Generate the Terraform files

```
create infrastructure/ folder with Terraform for AWS:
- main.tf: provider, VPC (10.0.0.0/16), public subnet, internet gateway,
  route table, security group (port 8080 + 22), EC2 instance (Amazon Linux 2023),
  user_data script that installs Java 17 and creates a systemd service for the app
- variables.tf: aws_region, app_name, instance_type (with validation), key_pair_name, your_ip_cidr
- outputs.tf: instance_public_ip, api_url, ssh_command
- terraform.tfvars.example: template with comments

Explain every resource block, what "depends_on" is and why it's usually
not needed, and the difference between requests and limits
```

### First deploy

```bash
cd infrastructure
cp terraform.tfvars.example terraform.tfvars
# fill in terraform.tfvars with your values

terraform init      # download AWS provider plugin
terraform validate  # check syntax
terraform plan      # dry run — read this carefully before applying
terraform apply     # type "yes" to create resources

# Get the outputs
terraform output    # prints IP, URL, SSH command

# Copy the IP to GitHub Secrets as EC2_HOST
```

### Tear down when done (avoids AWS charges)

```bash
terraform destroy
```

---

## PHASE 5b — Ansible (configuration management + deploy)

### Generate the Ansible structure

```
create an ansible/ folder that sits between Terraform and Docker in the deploy pipeline.
It should configure a fresh EC2 instance and deploy the containerised app.

Include:
- ansible.cfg: default inventory path, remote_user=ec2-user, SSH key path, pipelining=True
- inventory/hosts.ini: static inventory with [webservers] and [staging] groups
- inventory/aws_ec2.yml: dynamic inventory that auto-discovers EC2 by the Project tag
- group_vars/all.yml: shared variables (app_name, app_port, ecr_registry, image_tag)
- roles/docker/tasks/main.yml: install Docker, add ec2-user to docker group, install AWS CLI
- roles/docker/handlers/main.yml: restart docker handler + reset SSH connection handler
- roles/airline-api/vars/main.yml: docker_image and app_dir variables
- roles/airline-api/templates/docker-compose.j2: Jinja2 template rendered onto the server
- roles/airline-api/tasks/main.yml: ECR auth, pull image, docker compose up, health-check with uri module
- roles/airline-api/handlers/main.yml: restart container when compose file changes
- playbooks/setup.yml: one-time server setup — applies docker role, updates packages
- playbooks/deploy.yml: deploy playbook — validates image_tag is provided, applies airline-api role
- playbooks/rollback.yml: revert to a previous image tag with a confirmation pause

Explain: idempotency, handlers, roles, Jinja2 templating, check mode, and when to use
Ansible vs Kubernetes
```

### First-time server setup (after terraform apply)

```bash
cd ansible/

# Update inventory with the IP from Terraform
# Edit inventory/hosts.ini: ansible_host=<terraform output instance_public_ip>

# Test SSH connectivity
ansible all -m ping

# Configure the server (install Docker, AWS CLI)
ansible-playbook playbooks/setup.yml

# Dry run first to see what would change
ansible-playbook playbooks/setup.yml --check
```

### Deploy a new version

```bash
# Deploy a specific git SHA
ansible-playbook playbooks/deploy.yml -e "image_tag=abc1234"

# Deploy to staging only
ansible-playbook playbooks/deploy.yml -l staging -e "image_tag=abc1234"

# Roll back to a previous SHA
ansible-playbook playbooks/rollback.yml -e "image_tag=prev1234"
```

---

## PHASE 6 — Kubernetes

### Generate the manifests

```
create k8s/ folder with Kubernetes manifests for this Spring Boot app:
- namespace.yaml: "airline" namespace
- configmap.yaml: SPRING_PROFILES_ACTIVE, SERVER_PORT, JAVA_OPTS
- secret.yaml: JWT_SECRET base64-encoded, with comment on how to encode/decode
- deployment.yaml: 2 replicas, rolling update (maxSurge=1, maxUnavailable=0),
  resource requests/limits (250m/500m CPU, 256Mi/512Mi memory),
  startupProbe + readinessProbe + livenessProbe on /actuator/health endpoints,
  imagePullSecrets for ECR, envFrom for both configmap and secret
- service.yaml: ClusterIP on port 80 → targetPort 8080, explain label selector coupling
- ingress.yaml: nginx ingress, TLS, path /api, rate limiting annotation
- hpa.yaml: min 2, max 10 replicas, scale on 70% CPU and 80% memory,
  conservative scaleDown (300s window), fast scaleUp (30s window)

Explain the Pod → ReplicaSet → Deployment relationship and the rolling update
sequence step by step
```

### Apply to cluster

```bash
# Local testing with minikube
minikube start
eval $(minikube docker-env)
docker build -t airline-reservation:local .
# edit deployment.yaml: image=airline-reservation:local, imagePullPolicy=Never

kubectl apply -f k8s/
kubectl get pods -n airline -w
kubectl port-forward svc/airline-api 8080:80 -n airline
curl http://localhost:8080/api/flights

# Tear down
minikube delete
```

### Update the CD pipeline for Kubernetes

```
update .github/workflows/cd.yml deploy job to use kubectl instead of SSH:
replace the docker run commands with:
  kubectl set image deployment/airline-api airline-api=<ECR_URI>:<SHA> -n airline
  kubectl rollout status deployment/airline-api -n airline --timeout=120s
add KUBECONFIG as a GitHub Secret (base64-encoded kubeconfig file)
```

---

## PHASE 7 — Monitoring

### Add Actuator to the app

```
add spring-boot-starter-actuator and micrometer-registry-prometheus to pom.xml,
then update application.properties to expose the prometheus endpoint and enable
liveness/readiness probes. Show the curl command to verify it works.
```

### Generate the monitoring stack

```
create monitoring/ folder with:
- docker-compose.yml: Prometheus, Grafana, Node Exporter with named volumes,
  mount config files as read-only volumes, explain every service
- prometheus/prometheus.yml: global scrape_interval 15s, scrape the Spring Boot
  app at /actuator/prometheus every 10s, scrape node-exporter, load alerts.yml
- prometheus/alerts.yml: 5 alert rules using PromQL —
  ApiDown (up==0 for 1m),
  HighErrorRate (>5% 5xx for 2m),
  SlowResponses (p99>2s for 5m),
  HighMemoryUsage (heap>85% for 5m),
  NoBookingsCreated (zero 201s on POST /api/bookings in 1h — a business metric)
  explain the difference between Counter, Gauge, and Histogram
- grafana/provisioning/datasources/prometheus.yml: auto-wire Prometheus data source
- grafana/provisioning/dashboards/dashboards.yml: auto-load dashboards from disk
- grafana/dashboards/airline-api.json: 8-panel dashboard covering request rate,
  error rate, p50/p95/p99 latency, JVM heap, bookings count, threads, uptime, CPU
```

### Start the full stack

```bash
# App + monitoring together
docker compose -f docker-compose.yml -f monitoring/docker-compose.yml up

# Open Grafana
open http://localhost:3000   # admin / admin
# Open Prometheus
open http://localhost:9090/targets
# Check raw metrics
curl http://localhost:8080/actuator/prometheus | grep http_server
```

---

## PHASE 8 — Security Reference (not wired in — teaching only)

```
generate a file called JWT_SECURITY_EXAMPLE.md that shows how JWT security
would be added to this project WITHOUT modifying any existing files.
Cover: pom.xml dependencies, JwtUtil (generate + validate tokens), 
JwtAuthenticationFilter (reads Authorization header, stamps SecurityContext),
SecurityConfig (which endpoints are public vs protected),
AuthController (POST /api/auth/login returns a token),
UserService changes (BCrypt password hashing + authenticate method),
how to read the logged-in user inside a controller,
curl examples for the full login → use token flow
```

---

## Useful Claude prompts for ongoing work

### Add a new pricing strategy (Open/Closed demo)

```
add a PremiumEconomyPricingStrategy with multiplier 1.3.
Only add: the strategy class, the SeatClass enum value, and the factory case.
Do not modify BookingService or any controller.
```

### Add a new endpoint

```
add GET /api/flights/search?origin=NYC&destination=LAX that filters
the in-memory flight list. Logic in FlightService, no business logic in the controller.
```

### Write a test for something specific

```
write a unit test for PricingStrategyFactory that verifies each SeatClass
returns the correct strategy implementation class
```

### Review the code

```
/code-review
```

### Run and verify the app is working

```
/verify
```

### Simplify any file

```
/simplify
```

---

## Full file map of what gets created

```
project-root/
├── CLAUDE.md                            ← project instructions for Claude
├── pom.xml                              ← Maven build + dependencies
├── src/
│   ├── main/java/com/airline/
│   │   ├── controller/                  ← HTTP only
│   │   ├── service/                     ← business logic
│   │   ├── repository/                  ← interface + HashMap impl
│   │   ├── model/                       ← Flight, Booking, enums
│   │   ├── dto/                         ← BookingRequest/Response
│   │   ├── strategy/                    ← PricingStrategy + 3 impls
│   │   ├── factory/                     ← PricingStrategyFactory
│   │   └── exception/                   ← exceptions + GlobalExceptionHandler
│   └── test/                            ← unit tests + Cucumber
│
├── Dockerfile                           ← two-stage build
├── docker-compose.yml                   ← run the app
├── .dockerignore
│
├── .github/
│   └── workflows/
│       ├── ci.yml                       ← test → build → docker on every push
│       └── cd.yml                       ← build → push ECR → deploy on merge to main
│
├── ansible/                             ← Ansible
│   ├── ansible.cfg
│   ├── group_vars/all.yml               ← shared variables
│   ├── inventory/
│   │   ├── hosts.ini                    ← static (manual IPs)
│   │   └── aws_ec2.yml                  ← dynamic (auto-discovers EC2 by tag)
│   ├── playbooks/
│   │   ├── setup.yml                    ← one-time: install Docker on EC2
│   │   ├── deploy.yml                   ← deploy new image version
│   │   └── rollback.yml                 ← revert to previous image tag
│   └── roles/
│       ├── docker/                      ← reusable: install + configure Docker
│       └── airline-api/                 ← app-specific: pull image, run compose
│
├── infrastructure/                      ← Terraform
│   ├── main.tf                          ← VPC, subnet, security group, EC2
│   ├── variables.tf
│   ├── outputs.tf
│   └── terraform.tfvars.example
│
├── k8s/                                 ← Kubernetes manifests
│   ├── namespace.yaml
│   ├── configmap.yaml
│   ├── secret.yaml
│   ├── deployment.yaml                  ← replicas, probes, limits, rolling update
│   ├── service.yaml
│   ├── ingress.yaml
│   └── hpa.yaml
│
├── monitoring/
│   ├── docker-compose.yml               ← Prometheus + Grafana + Node Exporter
│   ├── prometheus/
│   │   ├── prometheus.yml               ← scrape config
│   │   └── alerts.yml                   ← 5 alert rules
│   └── grafana/
│       ├── provisioning/                ← auto-configure on startup
│       └── dashboards/airline-api.json  ← 8-panel dashboard
│
└── JWT_SECURITY_EXAMPLE.md             ← teaching reference (not wired in)
```

---

## Order that matters

```
1. CLAUDE.md          → Claude understands the project before writing any code
2. Models + Repos     → foundation everything else builds on
3. Strategy + Factory → the pattern showcase; service depends on these
4. Service            → business logic; depends on repos + strategy
5. Controllers + DTOs → HTTP layer; depends on service
6. Exception handler  → must exist before you test error paths
7. Seed data          → lets you curl the API immediately
8. Tests              → lock in the behaviour before adding infrastructure
9. Docker             → containerise before you think about the cloud
10. CI/CD             → automate what you can do manually before adding more cloud
11. Terraform         → provision infrastructure as code
12. Ansible           → configure the server and deploy (sits between Terraform and Docker)
13. Kubernetes        → orchestrate containers at scale (replaces Ansible for large fleets)
14. Monitoring        → observe what you built
```
