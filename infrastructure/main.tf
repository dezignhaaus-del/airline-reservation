# =============================================================================
# TERRAFORM CRASH COURSE — Deploying the Airline Reservation API on AWS EC2
# =============================================================================
#
# Terraform reads ALL .tf files in this folder as one program.
# It builds a dependency graph and figures out the correct creation order.
#
# Core concepts:
#   provider  — which cloud you're talking to (AWS, Azure, GCP…)
#   resource  — a real thing to create (server, network, firewall rule…)
#   variable  — input you pass in (like function arguments)
#   output    — values printed after apply (like function return values)
#   data      — read existing things without creating them
#
# Workflow:
#   terraform init     → download the AWS provider plugin
#   terraform plan     → show what WOULD change (dry run)
#   terraform apply    → actually create/update resources
#   terraform destroy  → delete everything this file created
# =============================================================================

# ── PROVIDER ──────────────────────────────────────────────────────────────────
# Tells Terraform which cloud SDK to use and which region to operate in.
# The AWS provider translates resource blocks into AWS API calls.

terraform {
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0" # "~> 5.0" means any 5.x version
    }
  }

  # Where Terraform stores its state file.
  # State is the map between your .tf files and real cloud resources.
  # In a team, use S3 so everyone shares the same state (see TERRAFORM_NOTES.md).
  # For local learning, the default "local" backend writes terraform.tfstate here.
  required_version = ">= 1.6"
}

provider "aws" {
  region = var.aws_region # defined in variables.tf
  # Credentials come from environment variables (AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY)
  # or from ~/.aws/credentials — never hardcode them here.
}

# ── NETWORKING ────────────────────────────────────────────────────────────────
# A VPC (Virtual Private Cloud) is your private slice of AWS networking.
# Think of it as a building: the VPC is the building, subnets are floors,
# security groups are door locks.

resource "aws_vpc" "main" {
  cidr_block = "10.0.0.0/16" # 65,536 private IP addresses

  tags = {
    Name    = "${var.app_name}-vpc"
    Project = var.app_name
  }
}

# A subnet is a range of IPs within the VPC, tied to one Availability Zone.
# "Public" means resources here can get public IP addresses.
resource "aws_subnet" "public" {
  vpc_id                  = aws_vpc.main.id       # reference another resource with resource_type.name.attribute
  cidr_block              = "10.0.1.0/24"         # 256 addresses within the VPC
  availability_zone       = "${var.aws_region}a"  # e.g. "us-east-1a"
  map_public_ip_on_launch = true                  # EC2 instances here get a public IP automatically

  tags = {
    Name    = "${var.app_name}-public-subnet"
    Project = var.app_name
  }
}

# Internet Gateway: the door between your VPC and the public internet.
# Without this, nothing inside the VPC can reach the outside world.
resource "aws_internet_gateway" "main" {
  vpc_id = aws_vpc.main.id

  tags = {
    Name    = "${var.app_name}-igw"
    Project = var.app_name
  }
}

# Route table: the routing rules for the subnet.
# "All traffic (0.0.0.0/0) that doesn't match a more specific rule → go to the internet gateway."
resource "aws_route_table" "public" {
  vpc_id = aws_vpc.main.id

  route {
    cidr_block = "0.0.0.0/0"                      # all traffic
    gateway_id = aws_internet_gateway.main.id      # goes out via the internet gateway
  }

  tags = {
    Name    = "${var.app_name}-rt"
    Project = var.app_name
  }
}

# Associate the route table with our subnet so the rules apply there.
resource "aws_route_table_association" "public" {
  subnet_id      = aws_subnet.public.id
  route_table_id = aws_route_table.public.id
}

# ── SECURITY GROUP (firewall rules) ──────────────────────────────────────────
# A security group is a stateful firewall attached to an EC2 instance.
# "Stateful" means if you allow inbound traffic, the reply is automatically allowed out.

resource "aws_security_group" "api" {
  name        = "${var.app_name}-sg"
  description = "Allow HTTP traffic to the Spring Boot API"
  vpc_id      = aws_vpc.main.id

  # INBOUND rules — what's allowed IN
  ingress {
    description = "Spring Boot API port"
    from_port   = 8080
    to_port     = 8080
    protocol    = "tcp"
    cidr_blocks = ["0.0.0.0/0"] # allow from anywhere — lock this down in prod
  }

  ingress {
    description = "SSH — for debugging only, remove in prod"
    from_port   = 22
    to_port     = 22
    protocol    = "tcp"
    cidr_blocks = [var.your_ip_cidr] # only your IP can SSH in
  }

  # OUTBOUND rules — what's allowed OUT
  # Allowing all outbound lets the instance download packages, call other services, etc.
  egress {
    from_port   = 0
    to_port     = 0
    protocol    = "-1"          # -1 means all protocols
    cidr_blocks = ["0.0.0.0/0"]
  }

  tags = {
    Name    = "${var.app_name}-sg"
    Project = var.app_name
  }
}

# ── EC2 INSTANCE ──────────────────────────────────────────────────────────────
# The actual virtual machine that runs the Spring Boot JAR.

# First, look up the latest Amazon Linux 2023 AMI (the OS image).
# "data" reads existing AWS resources without creating them.
data "aws_ami" "amazon_linux" {
  most_recent = true
  owners      = ["amazon"]

  filter {
    name   = "name"
    values = ["al2023-ami-*-x86_64"]
  }
}

resource "aws_instance" "api" {
  ami                    = data.aws_ami.amazon_linux.id  # which OS image to boot
  instance_type          = var.instance_type             # how much CPU/RAM (e.g. "t3.micro")
  subnet_id              = aws_subnet.public.id
  vpc_security_group_ids = [aws_security_group.api.id]
  key_name               = var.key_pair_name             # SSH key for remote access

  # user_data runs as a shell script the FIRST TIME the instance boots.
  # This is how you install software and start your app automatically.
  user_data = <<-EOF
    #!/bin/bash
    set -e

    # Install Java 21
    dnf install -y java-21-amazon-corretto

    # Create a dedicated user for the app (don't run as root)
    useradd -r -s /bin/false appuser

    # In a real deploy pipeline, you'd copy the JAR from S3:
    #   aws s3 cp s3://${var.app_name}-artifacts/airline-reservation.jar /opt/app/app.jar
    #
    # For this demo we download a placeholder — replace with your actual artifact URL.
    mkdir -p /opt/app
    # aws s3 cp s3://your-bucket/airline-reservation.jar /opt/app/app.jar

    # Create a systemd service so the app restarts automatically on crash or reboot.
    cat > /etc/systemd/system/${var.app_name}.service << 'UNIT'
    [Unit]
    Description=Airline Reservation API
    After=network.target

    [Service]
    User=appuser
    ExecStart=/usr/bin/java -jar /opt/app/app.jar
    Restart=on-failure
    RestartSec=5
    StandardOutput=journal
    StandardError=journal

    [Install]
    WantedBy=multi-user.target
    UNIT

    systemctl daemon-reload
    systemctl enable ${var.app_name}
    # systemctl start ${var.app_name}   # uncomment once the JAR is in place
    EOF

  tags = {
    Name    = "${var.app_name}-server"
    Project = var.app_name
  }
}
