# =============================================================================
# VARIABLES — the inputs to this Terraform module
# =============================================================================
#
# Variables make the config reusable across environments (dev / staging / prod).
# You supply them in three ways (in priority order):
#   1. terraform.tfvars file (see terraform.tfvars.example)
#   2. -var flag:  terraform apply -var="instance_type=t3.small"
#   3. Environment variable:  TF_VAR_instance_type=t3.small terraform apply
#   4. The default value defined here (lowest priority)
# =============================================================================

variable "aws_region" {
  description = "AWS region to deploy into"
  type        = string
  default     = "us-east-1"
}

variable "app_name" {
  description = "Used as a prefix for all resource names so you can find them easily in the AWS console"
  type        = string
  default     = "airline-reservation"
}

variable "instance_type" {
  description = "EC2 instance size. t3.micro is free-tier eligible. Upgrade for prod."
  type        = string
  default     = "t3.micro"

  # Validation blocks let Terraform reject bad values before calling the API.
  validation {
    condition     = contains(["t3.micro", "t3.small", "t3.medium", "t3.large"], var.instance_type)
    error_message = "Must be a t3 instance type."
  }
}

variable "key_pair_name" {
  description = "Name of an existing EC2 Key Pair for SSH access. Create one in the AWS console first."
  type        = string
  # No default — this must be supplied. Terraform will prompt if missing.
}

variable "your_ip_cidr" {
  description = "Your public IP in CIDR notation (e.g. 203.0.113.5/32) — used to restrict SSH access."
  type        = string
  default     = "0.0.0.0/0" # Wide open for demo. ALWAYS restrict this in real usage.
}