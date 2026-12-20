# Memento staging environment root module (Phase 1 foundation).
# Do NOT run terraform apply without explicit project-owner approval.

module "networking" {
  source      = "../../modules/networking"
  environment = var.environment
}

module "rds_postgres" {
  source      = "../../modules/rds-postgres"
  environment = var.environment
}

module "sqs" {
  source      = "../../modules/sqs"
  environment = var.environment
}

module "ecs_fargate" {
  source      = "../../modules/ecs-fargate"
  environment = var.environment
}

module "cognito" {
  source      = "../../modules/cognito"
  environment = var.environment
}

module "kms" {
  source      = "../../modules/kms"
  environment = var.environment
}

module "s3" {
  source      = "../../modules/s3"
  environment = var.environment
}

module "github_oidc" {
  source      = "../../modules/github-oidc"
  environment = var.environment
}