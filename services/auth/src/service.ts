import { randomUUID, randomBytes, createCipheriv, createDecipheriv, createHmac, hkdfSync, type KeyObject } from 'node:crypto';
import { AsyncLocalStorage } from 'node:async_hooks';
import { Pool, type PoolClient } from 'pg';
import { hashPassword, verifyPassword, type PasswordPolicy } from './passwords.js';
import { issueAccessToken, verifyAccessToken, opaqueToken, tokenHash, requireRecentAuth } from './tokens.js';
import { rotateRefresh } from './refresh.js';
import { LocalSecretDelivery } from './delivery.js';
export interface AuthConfig { issuer:string; audience:string; kid:string; privateKey:KeyObject; publicKeys:ReadonlyMap<string,KeyObject>; mailbox:LocalSecretDelivery; passwordPolicy?:PasswordPolicy }
export class AuthService {
 private context=new AsyncLocalStorage<PoolClient>();
 private responseKey:Buffer;
 constructor(readonly pool:Pool, private config:AuthConfig) {
  this.responseKey=Buffer.from(hkdfSync('sha256',config.privateKey.export({format:'der',type:'pkcs8'}),Buffer.alloc(0),'memento-auth-idempotency-v1',32));
 }
 private async transaction<T>(work:(db:PoolClient)=>Promise<T>):Promise<T> {
  const existing=this.context.getStore();if(existing)return work(existing);
  const db=await this.pool.connect(); try { await db.query('BEGIN'); const result=await work(db); await db.query('COMMIT'); return result; }
  catch(error) { await db.query('ROLLBACK'); throw error; } finally { db.release(); }
 }
 async idempotent<T>(id:string,scope:string,request:unknown,work:()=>Promise<T>):Promise<T> {
  const fingerprint=createHmac('sha256',this.responseKey).update(JSON.stringify({scope,request})).digest('hex');
  return this.transaction(async db=>{
   await db.query('SELECT pg_advisory_xact_lock(hashtextextended($1,0))',[id]);
   const row=(await db.query('SELECT *, "expiresAt">now() AS valid FROM "AuthRequest" WHERE id=$1',[id])).rows[0];
   if(row) {
    if(row.requestHash!==fingerprint||!row.valid)throw new Error('IDEMPOTENCY_CONFLICT');
    const bytes=Buffer.from(row.responseCiphertext,'base64');
    const decipher=createDecipheriv('aes-256-gcm',this.responseKey,bytes.subarray(0,12));
    decipher.setAAD(Buffer.from(id));decipher.setAuthTag(bytes.subarray(12,28));
    return JSON.parse(Buffer.concat([decipher.update(bytes.subarray(28)),decipher.final()]).toString()) as T;
   }
   const result=await this.context.run(db,work);
   const nonce=randomBytes(12),cipher=createCipheriv('aes-256-gcm',this.responseKey,nonce);cipher.setAAD(Buffer.from(id));
   const encrypted=Buffer.concat([cipher.update(JSON.stringify(result??null)),cipher.final()]);
   const ciphertext=Buffer.concat([nonce,cipher.getAuthTag(),encrypted]).toString('base64');
   await db.query('INSERT INTO "AuthRequest" (id,"requestHash","responseCiphertext","expiresAt") VALUES ($1,$2,$3,now()+interval \'5 minutes\')',[id,fingerprint,ciphertext]);
   return result;
  });
 }
 private async secret(db:PoolClient,userId:string,purpose:string):Promise<void> {
  const token=opaqueToken();
  await db.query('INSERT INTO "AuthOneTimeToken" (id,"userId",purpose,"tokenHash","expiresAt") VALUES ($1,$2,$3,$4,now()+interval \'30 minutes\')',[randomUUID(),userId,purpose,tokenHash(token)]);
  await this.config.mailbox.deliver(userId,purpose,token);
 }
 async register(email:string,password:string):Promise<void> {
  const normalized=email.trim().toLowerCase(); const hash=await hashPassword(password,this.config.passwordPolicy);
  await this.transaction(async db=>{
   const result=await db.query('INSERT INTO "User" (id,email,"updatedAt") VALUES ($1,$2,now()) ON CONFLICT (email) DO NOTHING RETURNING id',[randomUUID(),normalized]);
   if (!result.rows[0]) {
    const existing=(await db.query('SELECT u.id,u."emailVerifiedAt",c."passwordHash" FROM "User" u JOIN "AuthCredential" c ON c."userId"=u.id WHERE u.email=$1 FOR UPDATE',[normalized])).rows[0];
    if(existing&&!existing.emailVerifiedAt&&await verifyPassword(existing.passwordHash,password)) {
     await db.query('UPDATE "AuthOneTimeToken" SET "consumedAt"=now() WHERE "userId"=$1 AND purpose=\'VERIFY_EMAIL\' AND "consumedAt" IS NULL',[existing.id]);
     await this.secret(db,existing.id,'VERIFY_EMAIL');
    }
    return;
   }
   const id=result.rows[0].id;
   await db.query('INSERT INTO "AuthCredential" (id,"userId","passwordHash","updatedAt") VALUES ($1,$2,$3,now())',[randomUUID(),id,hash]);
   await this.secret(db,id,'VERIFY_EMAIL');
  });
 }
 private access(userId:string,sessionId:string) { return {accessToken:issueAccessToken(this.config.privateKey,this.config.kid,userId,sessionId,this.config.issuer,this.config.audience),expiresAt:new Date(Date.now()+300000).toISOString(),userId}; }
 async login(email:string,password:string) {
  return this.transaction(async db=>{
   const row=(await db.query('SELECT id,"emailVerifiedAt" FROM "User" WHERE email=$1 AND "deletedAt" IS NULL FOR UPDATE',[email.trim().toLowerCase()])).rows[0];
   const credential=row?(await db.query('SELECT "passwordHash" FROM "AuthCredential" WHERE "userId"=$1',[row.id])).rows[0]:undefined;
   if (!row || !credential || !await verifyPassword(credential.passwordHash,password)) throw new Error('INVALID_CREDENTIALS');
   if (!row.emailVerifiedAt) throw new Error('EMAIL_UNVERIFIED');
   const token=opaqueToken(),id=randomUUID();
   await db.query('INSERT INTO "AuthSession" (id,"userId","refreshTokenHash","tokenFamilyId","expiresAt","recentAuthAt") VALUES ($1,$2,$3,$4,now()+interval \'30 days\',now())',[id,row.id,tokenHash(token),randomUUID()]);
   return {...this.access(row.id,id),refreshToken:token};
  });
 }
 async refresh(token:string) {
  const db=await this.pool.connect(); try { const rotated=await rotateRefresh(db,token); return {...this.access(rotated.userId,rotated.sessionId),refreshToken:rotated.token}; } finally { db.release(); }
 }
 async authenticate(token:string) {
  const claims=verifyAccessToken(token,this.config.publicKeys,this.config.issuer,this.config.audience);
  const row=(await this.pool.query('SELECT * FROM "AuthSession" WHERE id=$1 AND "userId"=$2 AND "revokedAt" IS NULL AND "rotatedAt" IS NULL AND "expiresAt">now()',[claims.sid,claims.sub])).rows[0];
  if (!row) throw new Error('SESSION_REVOKED');
  return row;
 }
 async logout(session:{userId:string;tokenFamilyId:string}) { await this.transaction(async db=>{await db.query('SELECT id FROM "User" WHERE id=$1 FOR UPDATE',[session.userId]);await db.query('UPDATE "AuthSession" SET "revokedAt"=now() WHERE "userId"=$1 AND "tokenFamilyId"=$2',[session.userId,session.tokenFamilyId]);}); }
 async revoke(userId:string,id:string) { await this.transaction(async db=>{await db.query('SELECT id FROM "User" WHERE id=$1 FOR UPDATE',[userId]);await db.query('UPDATE "AuthSession" SET "revokedAt"=now() WHERE "userId"=$1 AND "tokenFamilyId" IN (SELECT "tokenFamilyId" FROM "AuthSession" WHERE id=$2 AND "userId"=$1)',[userId,id]);}); }
 async sessions(userId:string) { return (await this.pool.query('SELECT id,"createdAt","expiresAt","recentAuthAt" FROM "AuthSession" WHERE "userId"=$1 AND "rotatedAt" IS NULL AND "revokedAt" IS NULL AND "expiresAt">now()',[userId])).rows; }
 async requestReset(email:string) { await this.transaction(async db=>{ const user=(await db.query('SELECT id FROM "User" WHERE email=$1 AND "deletedAt" IS NULL FOR UPDATE',[email.trim().toLowerCase()])).rows[0]; if(user) await this.secret(db,user.id,'PASSWORD_RESET'); }); }
 async consume(token:string,password?:string) {
  const hash=password===undefined ? undefined : await hashPassword(password,this.config.passwordPolicy);
  await this.transaction(async db=>{
   const candidate=(await db.query('SELECT id,"userId" FROM "AuthOneTimeToken" WHERE "tokenHash"=$1 AND purpose=$2',[tokenHash(token),hash?'PASSWORD_RESET':'VERIFY_EMAIL'])).rows[0];
   if(!candidate) throw new Error('INVALID_ONE_TIME_TOKEN');
   await db.query('SELECT id FROM "User" WHERE id=$1 FOR UPDATE',[candidate.userId]);
   const row=(await db.query('SELECT * FROM "AuthOneTimeToken" WHERE id=$1 AND "consumedAt" IS NULL AND "expiresAt">now() FOR UPDATE',[candidate.id])).rows[0];
   if(!row) throw new Error('INVALID_ONE_TIME_TOKEN');
   await db.query('UPDATE "AuthOneTimeToken" SET "consumedAt"=now() WHERE id=$1',[row.id]);
   if(hash) {
    await db.query('UPDATE "AuthCredential" SET "passwordHash"=$1,"updatedAt"=now() WHERE "userId"=$2',[hash,row.userId]);
    await db.query('UPDATE "AuthSession" SET "revokedAt"=now() WHERE "userId"=$1',[row.userId]);
    await db.query('UPDATE "AuthOneTimeToken" SET "consumedAt"=now() WHERE "userId"=$1 AND purpose=\'PASSWORD_RESET\'',[row.userId]);
   } else await db.query('UPDATE "User" SET "emailVerifiedAt"=now(),"updatedAt"=now() WHERE id=$1',[row.userId]);
  });
 }
 async recent(session:{id:string;userId:string},password:string) {
  await this.transaction(async db=>{
   await db.query('SELECT id FROM "User" WHERE id=$1 FOR UPDATE',[session.userId]);
   const row=(await db.query('SELECT "passwordHash" FROM "AuthCredential" WHERE "userId"=$1',[session.userId])).rows[0];
   if(!row || !await verifyPassword(row.passwordHash,password)) throw new Error('INVALID_CREDENTIALS');
   const changed=await db.query('UPDATE "AuthSession" SET "recentAuthAt"=now() WHERE id=$1 AND "userId"=$2 AND "revokedAt" IS NULL AND "rotatedAt" IS NULL AND "expiresAt">now()',[session.id,session.userId]);
   if(changed.rowCount!==1)throw new Error('SESSION_REVOKED');
  });
 }
 requireRecent(session:{recentAuthAt:Date|null}) { requireRecentAuth(session.recentAuthAt); }
}
