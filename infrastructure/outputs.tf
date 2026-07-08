# =============================================================================
# OUTPUTS — values printed after terraform apply
# =============================================================================
#
# Think of outputs like return values from a function.
# They also let other Terraform modules reference values from this one.
# =============================================================================

output "instance_public_ip" {
  description = "The public IP of the EC2 instance — use this to hit the API"
  value       = aws_instance.api.public_ip
}

output "instance_public_dns" {
  description = "The public DNS name — same destination as the IP, easier to remember"
  value       = aws_instance.api.public_dns
}

output "api_url" {
  description = "Full URL to reach the running API (once the app is started)"
  value       = "http://${aws_instance.api.public_ip}:8080/api/flights"
}

output "ssh_command" {
  description = "Command to SSH into the instance for debugging"
  value       = "ssh -i ~/.ssh/${var.key_pair_name}.pem ec2-user@${aws_instance.api.public_ip}"
}

output "vpc_id" {
  description = "VPC ID — useful if you add more resources (RDS, load balancer) later"
  value       = aws_vpc.main.id
}