variable "environment" {
  description = "Deployment environment identifier (dev, staging, prod)."
  type        = string
}

variable "project" {
  description = "Project name tag prefix."
  type        = string
  default     = "memento"
}