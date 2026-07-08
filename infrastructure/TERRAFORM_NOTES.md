# Terraform — How It Works (for this project)

## The Mental Model

Terraform is **declarative**: you describe the end state you want, not the steps to get there.

```
You write:  "I want an EC2 instance of type t3.micro"
Terraform:  calls the AWS API to create it, waits, stores the result in state
Next apply: compares real AWS state to your .tf files and only changes what's different
```

Compare to a shell script which is **imperative**: you write every step and re-running it breaks things.

---

## What Each File Does

```
infrastructure/
├── main.tf                   ← resources (the things to create)
├── variables.tf              ← input declarations (name, type, default, validation)
├── outputs.tf                ← values to print after apply
├── terraform.tfvars.example  ← template for your actual values (copy → terraform.tfvars)
└── TERRAFORM_NOTES.md        ← this file
```

Terraform reads **all** `.tf` files in the folder as one program. Split them however makes sense — one giant file or many small ones, same result.

---

## State File (`terraform.tfstate`)

After `terraform apply`, Terraform writes a JSON file that maps your code to real AWS resource IDs:

```json
{
  "resources": [{
    "type": "aws_instance",
    "name": "api",
    "instances": [{
      "attributes": {
        "id": "i-0abc123def456",
        "public_ip": "54.23.11.9",
        ...
      }
    }]
  }]
}
```

**Never edit this by hand.** If you delete a resource from AWS manually (outside Terraform), state gets out of sync — fix it with `terraform import` or `terraform state rm`.

### Team state → S3 backend

When multiple people share infrastructure, everyone must share the same state file. Add this to `main.tf`:

```hcl
terraform {
  backend "s3" {
    bucket         = "my-company-terraform-state"
    key            = "airline-reservation/terraform.tfstate"
    region         = "us-east-1"
    dynamodb_table = "terraform-locks"  # prevents two people applying at once
    encrypt        = true
  }
}
```

---

## Step-by-Step: First Deploy

```bash
# 0. Prerequisites
#    - Install Terraform:  https://developer.hashicorp.com/terraform/install
#    - AWS CLI configured: aws configure
#    - An EC2 Key Pair created in the AWS console

# 1. Copy and fill in your variables
cp terraform.tfvars.example terraform.tfvars
# edit terraform.tfvars with your key pair name and IP

# 2. Download the AWS provider plugin (~50 MB, stored in .terraform/)
terraform init

# 3. See what will be created — no changes yet
terraform plan

# 4. Create everything (type "yes" to confirm)
terraform apply

# After apply, Terraform prints the outputs:
#   api_url      = "http://54.23.11.9:8080/api/flights"
#   ssh_command  = "ssh -i ~/.ssh/my-ec2-key.pem ec2-user@54.23.11.9"

# 5. SSH in and check the app
ssh -i ~/.ssh/my-ec2-key.pem ec2-user@<public-ip>
sudo journalctl -u airline-reservation -f   # follow the app logs

# 6. When done, delete EVERYTHING to avoid AWS charges
terraform destroy
```

---

## How Resources Reference Each Other

Terraform builds a dependency graph automatically from references:

```hcl
resource "aws_subnet" "public" {
  vpc_id = aws_vpc.main.id   # ← this reference makes Terraform create the VPC first
}
```

Syntax: `<resource_type>.<resource_name>.<attribute>`

You never write `depends_on` unless two resources are related but don't reference each other.

---

## Changing Infrastructure

Edit a `.tf` file → run `terraform apply`. Terraform figures out the minimum set of changes:

| Change | What Terraform does |
|---|---|
| Rename a tag | Updates the tag in-place (no downtime) |
| Change instance type | Stops instance, resizes, restarts |
| Change AMI | **Destroys and recreates** the instance (data loss if no EBS snapshot) |
| Add a new resource | Creates it |
| Delete a resource block | Destroys the real resource |

Always run `terraform plan` before `terraform apply` to see which category your change falls into.

---

## What's Missing for a Production Setup

This example is a learning starting point. Production would add:

| What | Why |
|---|---|
| **Application Load Balancer** | Route traffic, enable HTTPS, health checks |
| **Auto Scaling Group** | Replace the single EC2 with N instances, scale on load |
| **ACM certificate** | HTTPS via AWS Certificate Manager |
| **S3 bucket + artifact pipeline** | Store the JAR; CI/CD uploads on every merge |
| **RDS** | Swap the in-memory HashMap for a real database |
| **Secrets Manager** | JWT secret, DB password — never in `.tfvars` |
| **CloudWatch alarms** | Alert when CPU spikes or the health check fails |
| **S3 remote state + DynamoDB lock** | Safe for teams |
| **Separate dev/prod workspaces** | `terraform workspace new prod` |

---

## Useful Commands

```bash
terraform init          # download providers (run once, re-run after provider changes)
terraform validate      # check syntax without hitting AWS
terraform plan          # dry run: what would change?
terraform apply         # make it so
terraform destroy       # delete everything
terraform output        # re-print outputs without applying
terraform state list    # list all resources Terraform knows about
terraform state show aws_instance.api   # dump all attributes of one resource
terraform fmt           # auto-format all .tf files
terraform graph | dot -Tpng > graph.png  # visualize the dependency graph
```