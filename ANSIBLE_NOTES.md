# Ansible — How It Works (for this project)

## The Mental Model

Ansible is a **push-based configuration management tool**.
You run it from your laptop (or CI runner). It SSHes into servers and runs tasks.
No agent installed on the server — just Python (pre-installed on Amazon Linux).

```
Your laptop / CI runner
  └─ ansible-playbook playbooks/deploy.yml
        │
        │  SSH
        ▼
  EC2 instance
    └─ runs tasks: pull image, write compose file, restart container, health-check
```

Compare to the other tools:
| Tool | Job | When it runs |
|---|---|---|
| Terraform | Provision infrastructure (create the EC2) | Once, or when infra changes |
| Ansible | Configure the server + deploy the app | After terraform apply, and on every deploy |
| Docker | Package the app into an image | On every code change (in CI) |
| Kubernetes | Orchestrate containers at scale | Replaces Ansible+Docker for large fleets |

Ansible and Kubernetes solve the same problem differently.
Use Ansible when you have a small number of servers you SSH into.
Use Kubernetes when you have many containers that need auto-scaling and self-healing.

---

## What Each File Does

```
ansible/
├── ansible.cfg                              ← default settings (inventory path, SSH key, user)
├── group_vars/
│   └── all.yml                              ← variables shared by every host
├── inventory/
│   ├── hosts.ini                            ← static list of servers (manual IP entry)
│   └── aws_ec2.yml                          ← dynamic inventory (auto-discovers EC2 by tags)
├── playbooks/
│   ├── setup.yml                            ← one-time server setup (install Docker)
│   ├── deploy.yml                           ← deploy a new image version
│   └── rollback.yml                         ← revert to a previous image tag
└── roles/
    ├── docker/
    │   ├── tasks/main.yml                   ← install Docker, add user to group
    │   └── handlers/main.yml                ← restart Docker when notified
    └── airline-api/
        ├── vars/main.yml                    ← role-scoped variables
        ├── templates/docker-compose.j2      ← Jinja2 template rendered onto the server
        ├── tasks/main.yml                   ← ECR auth, pull image, run compose, health-check
        └── handlers/main.yml                ← restart container when compose file changes
```

---

## The Workflow

### After `terraform apply` (first time only)

```bash
# 1. Get the IP from Terraform
cd infrastructure/
terraform output instance_public_ip
# → 54.23.11.9

# 2. Update the IP in inventory/hosts.ini
#    airline-prod ansible_host=54.23.11.9

# 3. Test connectivity
cd ../ansible/
ansible all -m ping
# → airline-prod | SUCCESS

# 4. Configure the server (install Docker, AWS CLI, etc.)
ansible-playbook playbooks/setup.yml

# That's it. The server is ready.
```

### On every deploy

```bash
# Deploy a specific git SHA (from the CI/CD pipeline)
ansible-playbook playbooks/deploy.yml -e "image_tag=abc1234"

# Deploy to staging only
ansible-playbook playbooks/deploy.yml -l staging -e "image_tag=abc1234"
```

### If something goes wrong

```bash
# Roll back to the previous known-good SHA
ansible-playbook playbooks/rollback.yml -e "image_tag=prev1234"
```

---

## Key Ansible Concepts

### Idempotency
Every task should be safe to run multiple times. Running `setup.yml` on an already-configured server does nothing — it checks the current state and only acts if something is missing or wrong.

```yaml
# Idempotent — does nothing if Docker is already installed
- name: Install Docker
  ansible.builtin.package:
    name: docker
    state: present   # "present" = ensure it exists, don't re-install if it does

# NOT idempotent — appends the line every run
- name: Add config line
  ansible.builtin.shell: echo "max_connections=100" >> /etc/app.conf
  # Fix: use ansible.builtin.lineinfile instead
```

### Variables and Jinja2
Ansible uses Jinja2 for templating. Variables from `group_vars/all.yml` are available in every task and template.

```yaml
# In group_vars/all.yml
app_port: 8080

# In a task
- name: Wait for app
  ansible.builtin.uri:
    url: "http://localhost:{{ app_port }}/api/flights"
    #                       ↑ Jinja2 substitution
```

### Handlers
A handler is a task that only runs when notified, and only once even if notified multiple times.

```yaml
# Task notifies the handler
- name: Copy docker-compose file
  ansible.builtin.template:
    src: docker-compose.j2
    dest: /opt/app/docker-compose.yml
  notify: Restart airline-api   # ← queues the handler

# Handler (in handlers/main.yml) — runs once at end of play
- name: Restart airline-api
  community.docker.docker_compose_v2:
    project_src: /opt/app
    state: present
    recreate: always
```

### Roles
A role is a self-contained, reusable unit. The `docker` role can be dropped into any other project — it knows nothing about the airline app.

```yaml
# Apply roles in a playbook
roles:
  - role: docker        # runs docker/tasks/main.yml
  - role: airline-api   # runs airline-api/tasks/main.yml (after docker)
```

### Check mode (dry run)
```bash
ansible-playbook playbooks/setup.yml --check
# Reports what WOULD change without making any changes.
# Not all tasks support check mode (shell/command tasks are skipped).
```

---

## Integrating Ansible into the CD Pipeline

Replace the SSH step in `.github/workflows/cd.yml` with Ansible:

```yaml
- name: Deploy via Ansible
  env:
    ANSIBLE_HOST_KEY_CHECKING: "False"
    AWS_ACCESS_KEY_ID: ${{ secrets.AWS_ACCESS_KEY_ID }}
    AWS_SECRET_ACCESS_KEY: ${{ secrets.AWS_SECRET_ACCESS_KEY }}
  run: |
    # Write the SSH key to a temp file
    echo "${{ secrets.EC2_SSH_KEY }}" > /tmp/deploy_key.pem
    chmod 600 /tmp/deploy_key.pem

    # Install Ansible and the AWS/Docker collections
    pip install ansible boto3 botocore
    ansible-galaxy collection install amazon.aws community.docker

    cd ansible/

    # Update the inventory with the current EC2 IP
    # (or use aws_ec2.yml dynamic inventory instead)
    sed -i "s/ansible_host=.*/ansible_host=${{ secrets.EC2_HOST }}/" inventory/hosts.ini

    # Deploy the new image
    ansible-playbook playbooks/deploy.yml \
      --private-key /tmp/deploy_key.pem \
      -e "image_tag=${{ github.sha }}"

    rm /tmp/deploy_key.pem
```

---

## How Everything Fits Together

```
git push to main
    │
    ▼
GitHub Actions (ci.yml)
    └─ tests pass → build JAR → build Docker image
    │
    ▼
GitHub Actions (cd.yml)
    ├─ push Docker image to AWS ECR (tagged with git SHA)
    └─ run Ansible deploy.yml
            │  SSH
            ▼
        EC2 (provisioned by Terraform)
            ├─ aws ecr get-login-password | docker login
            ├─ docker pull <ECR>/<image>:<git-sha>
            ├─ render docker-compose.yml from Jinja2 template
            ├─ docker compose up -d
            └─ curl /api/flights → 200 OK
```