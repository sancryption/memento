import test from 'node:test';
import assert from 'node:assert/strict';
import {generateKeyPairSync,randomUUID} from 'node:crypto';
const url=process.env.TEST_DATABASE_URL;
test('concurrent idempotency commits one response and rejects changed request',{skip:!url},async()=>{
 const {Pool}=await import('pg');const {AuthService}=await import('../dist/service.js');const {LocalSecretDelivery}=await import('../dist/delivery.js');const pool=new Pool({connectionString:url});const {privateKey,publicKey}=generateKeyPairSync('ed25519');
 const auth=new AuthService(pool,{privateKey,kid:'test',publicKeys:new Map([['test',publicKey]]),issuer:'local',audience:'test',mailbox:new LocalSecretDelivery('unused')});const id=randomUUID();let calls=0;
 try{const work=async()=>{calls++;return {accepted:true};};const results=await Promise.all([auth.idempotent(id,'scope',{a:1},work),auth.idempotent(id,'scope',{a:1},work)]);assert.equal(calls,1);assert.deepEqual(results[0],results[1]);await assert.rejects(auth.idempotent(id,'scope',{a:2},work),/IDEMPOTENCY_CONFLICT/);}finally{await pool.end();}
});
