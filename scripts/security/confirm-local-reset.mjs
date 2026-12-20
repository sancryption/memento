import { execSync } from 'node:child_process';

if (process.env.NODE_ENV === 'production' || process.env.APP_ENV === 'prod') {
  console.error('[local:reset] REFUSED: Cannot run local reset against a production environment.');
  process.exit(1);
}

if (process.env.CONFIRM_LOCAL_RESET !== 'YES_DELETE_LOCAL_DOCKER_DATA') {
  console.error(
    '[local:reset] Safety guard active. To wipe local Docker Compose volumes, run:\n' +
      '  CONFIRM_LOCAL_RESET=YES_DELETE_LOCAL_DOCKER_DATA pnpm local:reset',
  );
  process.exit(1);
}

console.log('[local:reset] Resetting local Docker Compose environment...');
execSync('docker compose -f infra/docker/docker-compose.yml down -v', { stdio: 'inherit' });
