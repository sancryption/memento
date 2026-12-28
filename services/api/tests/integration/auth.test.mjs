import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,randomUUID} from 'node:crypto';
import {mkdtemp,readdir,readFile,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
const url=process.env.TEST_DATABASE_URL;
test('real auth routes enforce origin, verification, cookies, recent proof and product denial',{skip:!url},async()=>{
 const {Pool}=await import('pg');const {AuthService}=await import('@memento/auth');const {LocalSecretDelivery}=await import('@memento/auth/delivery');const {buildApp}=await import('../../dist/app.js');const {loadApiEnv}=await import('../../dist/config/env.js');
 const directory=await mkdtemp(join(tmpdir(),'memento-api-'));const pool=new Pool({connectionString:url});const {privateKey,publicKey}=generateKeyPairSync('ed25519');
 const auth=new AuthService(pool,{privateKey,kid:'test',publicKeys:new Map([['test',publicKey]]),issuer:'local',audience:'test',mailbox:new LocalSecretDelivery(directory)});
 const app=buildApp({env:loadApiEnv({NODE_ENV:'test',LOG_LEVEL:'fatal'}),auth});const email=`${randomUUID()}@example.invalid`,password='test-api-long-password';
 const post=(path,body,access)=>app.inject({method:'POST',url:`/v1/auth/${path}`,headers:{origin:'http://localhost:3000','idempotency-key':randomUUID(),...(access?{authorization:`Bearer ${access}`}:{})},...(body===undefined?{}:{payload:body})});
 try {
  assert.equal((await app.inject({method:'POST',url:'/v1/auth/register',payload:{email,password}})).statusCode,403);
  assert.equal((await post('register',{email,password})).statusCode,202);
  assert.equal((await post('session',{email,password})).statusCode,401);
  const secret=JSON.parse(await readFile(join(directory,(await readdir(directory))[0]),'utf8'));
  assert.equal((await post('verify-email',{token:secret.token})).statusCode,204);
  const login=await post('session',{email,password});assert.equal(login.statusCode,200);assert.match(login.headers['set-cookie'],/Secure/);assert.match(login.headers['set-cookie'],/HttpOnly/);assert.match(login.headers['set-cookie'],/SameSite=Strict/);
  const access=login.json().accessToken;const current=await auth.authenticate(access);
  await pool.query('UPDATE "AuthSession" SET "recentAuthAt"=now()-interval \'10 minutes\' WHERE id=$1',[current.id]);
  assert.equal((await post(`sessions/${current.id}/revoke`,undefined,access)).statusCode,401);
  assert.equal((await post('recent',{password},access)).statusCode,204);
  assert.equal((await post(`sessions/${current.id}/revoke`,undefined,access)).statusCode,204);
  assert.equal((await app.inject({method:'GET',url:'/v1/auth/sessions',headers:{authorization:`Bearer ${access}`}})).statusCode,401);
  assert.equal((await app.inject({method:'POST',url:'/v1/media',payload:{}})).statusCode,501);
 }finally{await app.close();await pool.end();await rm(directory,{recursive:true,force:true});}
});
