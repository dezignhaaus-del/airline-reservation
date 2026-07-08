# Monitoring — How It Works (for this project)

## The Stack

```
Spring Boot app
  └─ /actuator/prometheus   ← exposes metrics as text

Prometheus
  └─ scrapes /actuator/prometheus every 10s
  └─ stores metrics in its time-series database
  └─ evaluates alert rules every 15s
  └─ fires alerts → Alertmanager → Slack / PagerDuty / email

Grafana
  └─ queries Prometheus via PromQL
  └─ renders dashboards
  └─ can also send alerts (simpler alternative to Alertmanager)

Node Exporter
  └─ exposes HOST machine metrics (CPU, RAM, disk, network)
  └─ Prometheus scrapes it like any other target
```

---

## What Each File Does

```
monitoring/
├── docker-compose.yml                              ← run Prometheus + Grafana + Node Exporter
├── prometheus/
│   ├── prometheus.yml                              ← scrape targets + global config
│   └── alerts.yml                                  ← alert rules (PromQL expressions)
└── grafana/
    ├── provisioning/
    │   ├── datasources/prometheus.yml              ← auto-wire Grafana to Prometheus
    │   └── dashboards/dashboards.yml               ← tell Grafana where to find dashboards
    └── dashboards/
        └── airline-api.json                        ← the actual dashboard panels
```

---

## Step 1: Wire Spring Boot to Prometheus

Add these two dependencies to `pom.xml`:

```xml
<!-- Exposes /actuator/health, /actuator/metrics, /actuator/prometheus -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- Formats metrics in Prometheus text format at /actuator/prometheus -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-registry-prometheus</artifactId>
</dependency>
```

Add these lines to `application.properties`:

```properties
# Expose the prometheus endpoint (and health, for probes)
management.endpoints.web.exposure.include=health,prometheus,info
management.endpoint.health.show-details=always

# Split health into liveness and readiness (used by Kubernetes probes)
management.endpoint.health.probes.enabled=true

# Add app name as a label on every metric
management.metrics.tags.application=${spring.application.name}
```

After restarting the app, verify it works:
```bash
curl http://localhost:8080/actuator/prometheus | head -30
```

You'll see lines like:
```
# HELP http_server_requests_seconds Duration of HTTP server request handling
# TYPE http_server_requests_seconds summary
http_server_requests_seconds_count{exception="None",method="GET",outcome="SUCCESS",status="200",uri="/api/flights"} 5.0
http_server_requests_seconds_sum{...} 0.123
```

---

## Step 2: Start the Monitoring Stack

```bash
# Run monitoring alongside the app
docker compose -f docker-compose.yml -f monitoring/docker-compose.yml up

# Or start monitoring only (pointing at a separately running app)
docker compose -f monitoring/docker-compose.yml up
```

Then open:
| URL | What it is |
|---|---|
| http://localhost:9090 | Prometheus — run queries, check targets |
| http://localhost:9090/targets | See if the airline-api scrape is UP or DOWN |
| http://localhost:9090/alerts | See which alert rules are firing |
| http://localhost:3000 | Grafana — dashboards (login: admin / admin) |
| http://localhost:8080/actuator/prometheus | Raw metrics the app exposes |

---

## PromQL — The Query Language

Everything in Prometheus is queried with PromQL. Here are the patterns used in `alerts.yml` and the dashboard:

```promql
# Current value of a metric
up{job="airline-api"}

# Filter by label
http_server_requests_seconds_count{status="200", uri="/api/bookings"}

# Rate: per-second increase of a counter over the last 5 minutes
# Use rate() on counters (they only go up). Never use rate() on gauges (they go up AND down).
rate(http_server_requests_seconds_count[5m])

# Sum across all label combinations, grouped by one label
sum(rate(http_server_requests_seconds_count[5m])) by (uri)

# Ratio: error rate as a percentage
100 * sum(rate(...{status=~"5.."}[5m])) / sum(rate(...[5m]))

# Percentile latency from a histogram
histogram_quantile(0.99, rate(http_server_requests_seconds_bucket[5m]))

# How much something increased over a time range
increase(some_counter[1h])
```

**Counter vs Gauge:**
- **Counter** — only goes up (request count, error count). Use `rate()` to get velocity.
- **Gauge** — goes up AND down (heap usage, active threads). Use the value directly.
- **Histogram** — records the distribution of values (latency buckets). Use `histogram_quantile()`.

---

## The Five Alerts Explained

| Alert | Fires when | Severity |
|---|---|---|
| `ApiDown` | Scrape fails for 1 minute (app crashed or unreachable) | critical |
| `HighErrorRate` | >5% of requests return 5xx for 2 minutes | warning |
| `SlowResponses` | p99 latency > 2 seconds for 5 minutes | warning |
| `HighMemoryUsage` | JVM heap > 85% full for 5 minutes | warning |
| `NoBookingsCreated` | Zero successful bookings in the last hour | warning |

The last one is a **business metric alert** — not infrastructure. This is the key insight: monitoring isn't just about "is the server up?" It's about "is the thing the app is supposed to do actually happening?"

---

## The Grafana Dashboard

The dashboard (`grafana/dashboards/airline-api.json`) has 8 panels:

```
Row 1: Request Rate (timeseries)  │  Error Rate % (timeseries)
Row 2: Response Time p50/p95/p99  │  JVM Heap Used vs Max
Row 3: Bookings (24h) │ Threads │ Uptime │ CPU %
```

It loads automatically when you start Grafana — no importing needed — because of the provisioning config in `grafana/provisioning/`.

To add your own panel:
1. Open Grafana → your dashboard → Add panel
2. Write a PromQL query (start from the Explore tab to test it)
3. Save the dashboard
4. Export as JSON and overwrite `airline-api.json` to keep it in version control

---

## Connecting to Kubernetes

In Kubernetes, Prometheus discovers pods automatically using annotations — no hardcoded IP addresses. Add these to the Deployment's pod template:

```yaml
# In k8s/deployment.yaml, under spec.template.metadata:
annotations:
  prometheus.io/scrape: "true"
  prometheus.io/path: "/actuator/prometheus"
  prometheus.io/port: "8080"
```

Then update `prometheus.yml` to use Kubernetes service discovery instead of `static_configs`:

```yaml
scrape_configs:
  - job_name: "airline-api"
    kubernetes_sd_configs:
      - role: pod
        namespaces:
          names: ["airline"]
    relabel_configs:
      # Only scrape pods that have the annotation prometheus.io/scrape=true
      - source_labels: [__meta_kubernetes_pod_annotation_prometheus_io_scrape]
        action: keep
        regex: "true"
      # Read the path from the annotation
      - source_labels: [__meta_kubernetes_pod_annotation_prometheus_io_path]
        target_label: __metrics_path__
      # Read the port from the annotation
      - source_labels: [__meta_kubernetes_pod_annotation_prometheus_io_port]
        target_label: __address__
        regex: (.+)
        replacement: $1
```

In production on Kubernetes, use the **kube-prometheus-stack** Helm chart — it installs Prometheus, Grafana, Alertmanager, and Node Exporter all at once with pre-built dashboards for the cluster itself.

```bash
helm repo add prometheus-community https://prometheus-community.github.io/helm-charts
helm install monitoring prometheus-community/kube-prometheus-stack -n monitoring --create-namespace
```

---

## How Everything Connects Now

```
Code          →  GitHub Actions CI/CD
Image         →  Docker + AWS ECR
Infrastructure→  Terraform (VPC, EC2 / EKS)
Orchestration →  Kubernetes (Deployment, Service, Ingress, HPA)
Monitoring    →  Prometheus + Grafana + Alertmanager
```