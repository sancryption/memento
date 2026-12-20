variable "environment" {
  description = "Environment name."
  type        = string
  default     = "staging"
}

variable "aws_region" {
  description = "Primary AWS region (must be supplied explicitly)."
  type        = string
}

variable "dr_region" {
  description = "Documented disaster-recovery AWS region."
  type        = string
}

variable "domain_name" {
  description = "Root domain name (placeholder pending owner approval)."
  type        = string
}