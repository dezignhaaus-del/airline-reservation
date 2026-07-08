# CI/CD — How It Works (for this project)

## The Big Picture

```
Developer pushes code
        │
        ▼
┌─────────────────────────────────────────────────────────┐
│  CI Pipeline  (.github/workflows/ci.yml)                │
│                                                         │
│  [test] ──► [build JAR] ──► [docker build]             │
│                                                         │
│  Runs on: every push, every pull request                │
│  Goal:    prove nothing is broken before merging        │
└─────────────────────────────────────────────────────────┘
        │ (only if merged to main)
        ▼
┌─────────────────────────────────────────────────────────┐
│  CD Pipeline  (.github/workflows/cd.yml)                │
│                                                         │
│  [build JAR] ──► [push image to ECR] ──► [deploy EC2]  │
│                                                         │
│  Runs on: push to main only                             │
│  Goal:    ship the new version to production            │
└─────────────────────────────────────────────────────────┘
```

**CI** = Continuous Integration — merge often, catch breakage fast  
**CD** = Continuous Deployment — every green merge ships automatically

---

## Full End-to-End Flow

```
1. Developer opens a PR
        │
        ├─► GitHub triggers ci.yml
        │         └─► tests pass? build works? Docker builds?
        │
2. PR is approved and merged to main
        │
        ├─► GitHub triggers cd.yml
        │         ├─► mvn package → fat JAR
        │         ├─► docker build → image
        │         ├─► docker push → AWS ECR (private registry)
        │         └─► SSH into EC2:
        │                 docker pull (new image)
        │                 docker stop (old container)
        │                 docker run  (new container)
        │                 curl /api/flights  (health check)
        │
3. Users hit the new version within ~3 minutes of merge
```

---

## Key Concepts

### Secrets
Never put passwords or keys in the YAML files. Store them in:
**GitHub → Settings → Secrets and variables → Actions**

| Secret name             | What it is |
|---|---|
| `AWS_ACCESS_KEY_ID`     | IAM user key for ECR push + EC2 access |
| `AWS_SECRET_ACCESS_KEY` | Matching secret |
| `AWS_ACCOUNT_ID`        | 12-digit AWS account number |
| `EC2_HOST`              | Public IP from `terraform output instance_public_ip` |
| `EC2_SSH_KEY`           | Contents of your `.pem` file (the whole thing, including headers) |

In the YAML they appear as `${{ secrets.SECRET_NAME }}` — GitHub masks them in logs.

### Image Tagging Strategy
```yaml
tags: |
  123456789.dkr.ecr.us-east-1.amazonaws.com/airline-reservation:abc1234   # git SHA
  123456789.dkr.ecr.us-east-1.amazonaws.com/airline-reservation:latest    # always points to newest
```

- **Git SHA tag** (`abc1234`) — immutable, uniquely identifies exactly what code is running, easy to roll back
- **`latest` tag** — convenient shorthand for "newest", but mutable so don't rely on it for rollbacks

### Job Dependencies
```yaml
jobs:
  test:    ...                # runs immediately
  build:   needs: test        # waits for test to pass
  docker:  needs: build       # waits for build to pass
  deploy:  needs: build-and-push  # waits for image to be pushed
```

If `test` fails, `build` and `docker` never run. You don't pay for compute on doomed runs.

### Caching — Two Layers
```
Maven cache  (~/.m2/repository)
  Key: hash of pom.xml
  Saves: ~50 MB download per run → ~30 seconds

Docker layer cache (GitHub Actions cache)
  Key: automatic (content-addressed)
  Saves: rebuilding unchanged layers → ~2 minutes on a warm cache
```

---

## How to Set It Up (Step by Step)

```bash
# 1. Create an ECR repository in AWS
aws ecr create-repository \
  --repository-name airline-reservation \
  --region us-east-1

# 2. Create an IAM user for GitHub Actions with these permissions:
#    - ecr:GetAuthorizationToken
#    - ecr:BatchCheckLayerAvailability
#    - ecr:GetDownloadUrlForLayer
#    - ecr:PutImage
#    - ecr:InitiateLayerUpload
#    - ecr:UploadLayerPart
#    - ecr:CompleteLayerUpload
#    - ec2:DescribeInstances  (if you need to look up the IP dynamically)

# 3. Generate an access key for that IAM user and save both values

# 4. In GitHub → Settings → Secrets and variables → Actions, add:
#    AWS_ACCESS_KEY_ID, AWS_SECRET_ACCESS_KEY, AWS_ACCOUNT_ID,
#    EC2_HOST, EC2_SSH_KEY

# 5. On the EC2 instance, install Docker and the AWS CLI:
sudo dnf install -y docker awscli2
sudo systemctl enable --now docker
sudo usermod -aG docker ec2-user   # allow ec2-user to run docker without sudo

# 6. Push any commit to main — the pipeline triggers automatically
```

---

## Rollback

Because every image is tagged with the git SHA, rolling back is a one-liner on EC2:

```bash
# Find a previous SHA from git log or the GitHub Actions history
PREVIOUS_SHA=abc1234

docker pull 123456789.dkr.ecr.us-east-1.amazonaws.com/airline-reservation:$PREVIOUS_SHA
docker stop airline-api && docker rm airline-api
docker run -d --name airline-api --restart unless-stopped -p 8080:8080 \
  123456789.dkr.ecr.us-east-1.amazonaws.com/airline-reservation:$PREVIOUS_SHA
```

Or re-run the CD job for an older commit in the GitHub Actions UI — same effect.

---

## How Everything Connects

```
GitHub Actions (CI/CD)
      │
      │  builds & pushes image
      ▼
AWS ECR (Docker registry)
      │
      │  EC2 pulls image from here
      ▼
AWS EC2 (provisioned by Terraform)
      │
      │  runs Docker container
      ▼
Docker container
      │
      │  runs Spring Boot JAR
      ▼
http://EC2_HOST:8080/api/flights
```

Terraform creates the infrastructure once.  
Docker packages the app into a portable image.  
GitHub Actions automates the build → test → push → deploy cycle on every merge.