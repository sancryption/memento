terraform {
  required_version = ">= 1.9.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.80"
    }
  }

  # Remote state backend (S3 versioned + DynamoDB locking).
  # Uncomment and supply values via -backend-config once state bootstrap is approved.
  # backend "s3" {}
}

provider "aws" {
  region = var.aws_region

  default_tags {
    tags = {
      Project     = "memento"
      Environment = var.environment
      ManagedBy   = "terraform"
    }
  }
}