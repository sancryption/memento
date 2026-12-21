import { createPrivateKey, createPublicKey } from 'node:crypto';
import { readFileSync } from 'node:fs';
import { Pool } from 'pg';
import { AuthService } from '@memento/auth';
import { LocalSecretDelivery } from '@memento/auth/delivery';
export function createLocalAuth() {
 if(process.env.AUTH_EMAIL_DELIVERY!=='local-file')throw new Error('LOCAL_SECRET_DELIVERY_REQUIRED');
 const required=(name:string)=>{const value=process.env[name];if(!value)throw new Error(`Missing ${name}`);return value;};
 const privateKey=createPrivateKey(readFileSync(required('AUTH_SIGNING_KEY_FILE')));
 if(privateKey.asymmetricKeyType!=='ed25519')throw new Error('INVALID_SIGNING_KEY');
 if(process.env.AUTH_ALLOW_LOOPBACK_HTTP==='true') {
  const origin=new URL(required('AUTH_ALLOWED_ORIGIN'));
  const issuer=new URL(required('AUTH_ISSUER'));
  if(!['localhost','127.0.0.1','[::1]'].includes(origin.hostname)||!['localhost','127.0.0.1','[::1]'].includes(issuer.hostname))throw new Error('INSECURE_REMOTE_AUTH_FORBIDDEN');
 }
 const pool=new Pool({connectionString:required('AUTH_DATABASE_URL'),max:10,statement_timeout:10000,connectionTimeoutMillis:5000});
 const kid=required('AUTH_KEY_ID');
 const publicKeys=new Map([[kid,createPublicKey(privateKey)]]);
 if(process.env.AUTH_PREVIOUS_PUBLIC_KEYS_FILE) {
  const previous:unknown=JSON.parse(readFileSync(process.env.AUTH_PREVIOUS_PUBLIC_KEYS_FILE,'utf8'));
  if(!previous || typeof previous!=='object' || Array.isArray(previous))throw new Error('INVALID_VERIFICATION_KEYS');
  for(const [keyId,pem] of Object.entries(previous)) {
   if(keyId===kid||typeof pem!=='string')throw new Error('INVALID_VERIFICATION_KEYS');
   const key=createPublicKey(pem);if(key.asymmetricKeyType!=='ed25519')throw new Error('INVALID_VERIFICATION_KEY');publicKeys.set(keyId,key);
  }
 }
 return new AuthService(pool,{issuer:required('AUTH_ISSUER'),audience:required('AUTH_AUDIENCE'),kid,privateKey,publicKeys,mailbox:new LocalSecretDelivery(required('AUTH_LOCAL_MAILBOX_DIR')),passwordPolicy:{memoryCost:Number(process.env.AUTH_ARGON_MEMORY_KIB??65536),timeCost:Number(process.env.AUTH_ARGON_ITERATIONS??3),parallelism:Number(process.env.AUTH_ARGON_PARALLELISM??1)}});
}
