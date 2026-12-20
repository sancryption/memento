// Deliberate fail-closed boundary: no durable job may be claimed or reported
// complete until the reviewed PostgreSQL migration and worker are implemented.
throw new Error('WORKER_NOT_IMPLEMENTED: PostgreSQL job execution is disabled.');
