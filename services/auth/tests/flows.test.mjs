import test from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync,randomUUID } from 'node:crypto';
import {mkdtemp,readdir,readFile,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
const url=process.env.TEST_DATABASE_URL;
test('registration verification reset replay and revocation use real database and Argon2',{skip:!url},async()=>{
 const {Pool}=await import('pg');const {AuthService}=await import('../dist/service.js');const {LocalSecretDelivery}=await import('../dist/delivery.js');
 const pool=new Pool({connectionString:url});const directory=await mkdtemp(join(tmpdir(),'memento-auth-'));
 const {privateKey,publicKey}=generateKeyPairSync('ed25519');
 const auth=new AuthService(pool,{privateKey,kid:'test',publicKeys:new Map([['test',publicKey]]),issuer:'local',audience:'memento',mailbox:new LocalSecretDelivery(directory)});
 const email=`${randomUUID()}@example.invalid`,password='a-long-test-password';
 const secret=async(purpose)=>{for(const file of await readdir(directory)){const value=JSON.parse(await readFile(join(directory,file),'utf8'));if(value.purpose===purpose)return value.token;}throw new Error('secret missing');};
 try {
  await auth.register(email,password);
  await assert.rejects(auth.login(email,password),/EMAIL_UNVERIFIED/);
  const verification=await secret('VERIFY_EMAIL');await auth.consume(verification);
  await assert.rejects(auth.consume(verification),/INVALID_ONE_TIME_TOKEN/);
  const login=await auth.login(email,password);await auth.authenticate(login.accessToken);
  await auth.requestReset(email);const reset=await secret('PASSWORD_RESET');await auth.consume(reset,'a-new-long-test-password');
  await assert.rejects(auth.authenticate(login.accessToken),/SESSION_REVOKED/);
  await assert.rejects(auth.refresh(login.refreshToken),/INVALID_REFRESH_TOKEN/);
  await assert.rejects(auth.consume(reset,'a-new-long-test-password'),/INVALID_ONE_TIME_TOKEN/);
  await assert.rejects(auth.login(email,password),/INVALID_CREDENTIALS/);
  const second=await auth.login(email,'a-new-long-test-password');const session=await auth.authenticate(second.accessToken);auth.requireRecent(session);
  await auth.logout(session);await assert.rejects(auth.authenticate(second.accessToken),/SESSION_REVOKED/);
 } finally {await pool.end();await rm(directory,{recursive:true,force:true});}
});
