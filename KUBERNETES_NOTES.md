# Kubernetes — How It Works (for this project)

## The Mental Model

```
Your laptop / CI runner
  └─ kubectl apply -f k8s/    (sends YAML to the cluster)

Kubernetes Cluster
  ├─ Control Plane  (the brain — you never touch these directly)
  │    ├─ API Server      ← kubectl talks to this
  │    ├─ Scheduler       ← decides which node runs each pod
  │    ├─ Controller Mgr  ← watches state, reconciles toward desired state
  │    └─ etcd            ← the cluster's database (stores all object state)
  │
  └─ Worker Nodes  (the muscle — your pods run here)
       ├─ Node 1
       │    ├─ Pod: airline-api (replica 1)
       │    └─ Pod: nginx-ingress
       └─ Node 2
            └─ Pod: airline-api (replica 2)
```

Kubernetes is **declarative**: you say "I want 2 replicas of this image" and the control plane makes it happen and keeps it that way. If a pod dies, the ReplicaSet controller notices and creates a replacement — automatically.

---

## What Each File Does

```
k8s/
├── namespace.yaml    ← isolated workspace (like a project folder in the cluster)
├── configmap.yaml    ← non-sensitive config (Spring profile, JVM flags)
├── secret.yaml       ← sensitive config (JWT secret) — base64-encoded
├── deployment.yaml   ← THE MAIN FILE: which image, how many replicas, probes, limits
├── service.yaml      ← stable internal DNS name + load balancing across pods
├── ingress.yaml      ← HTTP router: maps domain → service, handles TLS
└── hpa.yaml          ← autoscaler: scales replicas based on CPU/memory
```

---

## How the Objects Connect

```
Internet
    │  HTTPS
    ▼
Ingress (nginx)
    │  routes api.airline-example.com/api → airline-api Service
    ▼
Service (ClusterIP)
    │  load-balances across healthy pods via label selector "app: airline-api"
    ▼
Pod 1          Pod 2          Pod 3 (added by HPA under load)
airline-api    airline-api    airline-api
  ↑ reads ↑      ↑ reads ↑      ↑ reads ↑
ConfigMap + Secret           ConfigMap + Secret
```

Nothing is hardwired by name — everything is connected through **labels and selectors**:
- The Deployment creates pods with label `app: airline-api`
- The Service selects pods with label `app: airline-api`
- They never reference each other directly — you can update one without touching the other

---

## Apply Everything (in order)

```bash
# 1. Namespace first — everything else goes inside it
kubectl apply -f k8s/namespace.yaml

# 2. Config before the Deployment — pods need it at startup
kubectl apply -f k8s/configmap.yaml
kubectl apply -f k8s/secret.yaml

# 3. Core app objects
kubectl apply -f k8s/deployment.yaml
kubectl apply -f k8s/service.yaml

# 4. Traffic routing
kubectl apply -f k8s/ingress.yaml

# 5. Autoscaler last — it needs the Deployment to already exist
kubectl apply -f k8s/hpa.yaml

# Or apply everything at once (Kubernetes handles the order)
kubectl apply -f k8s/ -n airline
```

---

## Essential kubectl Commands

```bash
# ── See what's running ──────────────────────────────────────────────────────

kubectl get all -n airline                    # overview of everything
kubectl get pods -n airline                   # list pods and their status
kubectl get pods -n airline -w               # watch pods in real time
kubectl describe pod <pod-name> -n airline    # full detail including events (great for debugging)

# ── Logs ────────────────────────────────────────────────────────────────────

kubectl logs <pod-name> -n airline            # print logs from a pod
kubectl logs <pod-name> -n airline -f         # stream logs (like docker logs -f)
kubectl logs -l app=airline-api -n airline    # logs from ALL pods with this label

# ── Exec into a pod (like docker exec) ──────────────────────────────────────

kubectl exec -it <pod-name> -n airline -- sh

# ── Forward a port to your laptop for local testing ─────────────────────────

kubectl port-forward svc/airline-api 8080:80 -n airline
# → curl http://localhost:8080/api/flights

# ── Deployments ─────────────────────────────────────────────────────────────

kubectl rollout status deployment/airline-api -n airline   # watch a rolling update
kubectl rollout history deployment/airline-api -n airline  # see previous versions
kubectl rollout undo deployment/airline-api -n airline     # roll back one version

# ── Scaling ─────────────────────────────────────────────────────────────────

kubectl scale deployment/airline-api --replicas=5 -n airline   # manual override
kubectl get hpa -n airline -w                                   # watch autoscaler

# ── Config ──────────────────────────────────────────────────────────────────

kubectl get configmap airline-config -n airline -o yaml    # see the ConfigMap
kubectl get secret airline-secrets -n airline -o yaml      # see the Secret (base64)

# Decode a secret value:
kubectl get secret airline-secrets -n airline \
  -o jsonpath='{.data.JWT_SECRET}' | base64 --decode

# ── Delete ──────────────────────────────────────────────────────────────────

kubectl delete -f k8s/ -n airline    # tear down everything this folder created
```

---

## Rolling Update — What Actually Happens

When you change the image tag in `deployment.yaml` and apply:

```
Before:  [Pod v1] [Pod v1]                    replicas=2

Step 1:  [Pod v1] [Pod v1] [Pod v2-starting]  maxSurge=1, new pod starting
Step 2:  [Pod v1] [Pod v1] [Pod v2-ready]     v2 passes readiness probe
Step 3:  [Pod v1] [Pod v2-ready]              one v1 removed (maxUnavailable=0)
Step 4:  [Pod v2-starting] [Pod v2-ready]     second v2 starting
Step 5:  [Pod v2] [Pod v2]                    done — zero downtime
```

If the new pod never becomes ready (readiness probe keeps failing), Kubernetes stops the rollout and leaves the old pods running. The app stays up; the broken version never serves traffic.

---

## The Three Probes Explained

```
startupProbe  → "Am I finished booting?"
                Blocks liveness from running until this passes.
                Prevents Kubernetes from restarting a slow-starting Spring Boot app.

readinessProbe → "Am I ready to serve traffic?"
                 Failed = removed from Service load balancer (no requests come in)
                 Pod is NOT restarted. Good for: warming up, waiting for dependencies.

livenessProbe  → "Am I still alive and working?"
                 Failed 3× = pod is RESTARTED.
                 Good for: detecting deadlocks, infinite loops, corrupted state.
```

---

## How It Connects to Docker and Terraform

```
Terraform provisions the cluster infrastructure:
  - EKS (Elastic Kubernetes Service) control plane
  - Node group (EC2 instances that run pods)
  - VPC, subnets, security groups, IAM roles

Docker builds and pushes the image:
  - docker build → image
  - docker push → AWS ECR

CI/CD pipeline (cd.yml) deploys to Kubernetes:
  - kubectl set image deployment/airline-api \
      airline-api=<ECR_URI>:<GIT_SHA> -n airline
  - kubectl rollout status deployment/airline-api -n airline

Kubernetes runs the image:
  - Pulls from ECR, schedules onto nodes, maintains replicas, routes traffic
```

---

## Try It Locally with minikube

No AWS account needed — minikube runs a single-node cluster on your laptop:

```bash
# Install minikube: https://minikube.sigs.k8s.io/docs/start/
minikube start

# Point your shell's Docker client at minikube's Docker daemon
eval $(minikube docker-env)

# Build the image directly into minikube (no registry needed)
docker build -t airline-reservation:local .

# Update deployment.yaml: set image to "airline-reservation:local"
# and imagePullPolicy to "Never" (don't try to pull from a registry)

kubectl apply -f k8s/
kubectl get pods -n airline -w   # wait for Running

# Open the app in a browser
minikube service airline-api -n airline --url
# or
kubectl port-forward svc/airline-api 8080:80 -n airline
curl http://localhost:8080/api/flights

# Tear down
minikube delete
```