import { Pool } from 'pg';
import { createServer } from 'node:http';
import { setTimeout as pause } from 'node:timers/promises';
import { runOneJob } from './jobs.js';
const connectionString=process.env.WORKER_DATABASE_URL;
if(!connectionString) throw new Error('WORKER_DATABASE_URL_REQUIRED');
const pool=new Pool({connectionString,max:2,statement_timeout:30000,connectionTimeoutMillis:5000});
const role=(await pool.query("SELECT rolsuper OR rolbypassrls AS unsafe, pg_has_role(current_user,'memento_worker','member') AS authorized FROM pg_roles WHERE rolname=current_user")).rows[0];
if(!role||role.unsafe||!role.authorized){await pool.end();throw new Error('UNSAFE_WORKER_DATABASE_ROLE');}
let stopping=false,healthy=false;
const abort=new AbortController();
const server=createServer((_req,res)=>{res.writeHead(healthy&&!stopping?200:503,{'content-type':'application/json'});res.end(JSON.stringify({ready:healthy&&!stopping}));});
server.listen(3002,'0.0.0.0');
const stop=()=>{stopping=true;healthy=false;abort.abort();};
process.once('SIGTERM',stop);process.once('SIGINT',stop);
// No product handlers are authorized in the foundation. Unknown jobs retry and
// reach DEAD; they are never reported successful. Additional handlers must be
// database-only, transactional, idempotent and reviewed before registration.
const handlers=new Map();
try {
 while(!stopping) {
  const db=await pool.connect();
  try {await db.query('SELECT 1 FROM "DurableJob" LIMIT 1');healthy=true;await runOneJob(db,handlers);}
  catch {healthy=false;process.stderr.write('Worker database iteration unavailable\n');}
  finally {db.release();}
  try {await pause(5000,undefined,{signal:abort.signal});}catch { /* shutdown */ }
 }
} finally {await pool.end();server.close();}
