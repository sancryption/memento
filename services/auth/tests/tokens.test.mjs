import test from 'node:test';
import assert from 'node:assert/strict';
import { generateKeyPairSync } from 'node:crypto';
import { issueAccessToken, verifyAccessToken, opaqueToken, tokenHash, requireRecentAuth, refreshCookie } from '../src/tokens.ts';
const {privateKey,publicKey} = generateKeyPairSync('ed25519');
const keys = new Map([['active',publicKey]]);
test('access tokens expire at five minutes and bind issuer/audience',()=>{
 const token=issueAccessToken(privateKey,'active','user','session','local','memento',1000000);
 assert.equal(verifyAccessToken(token,keys,'local','memento',1000000).sid,'session');
 assert.throws(()=>verifyAccessToken(token,keys,'local','memento',1300000));
 assert.throws(()=>verifyAccessToken(token,keys,'other','memento',1000000));
 assert.throws(()=>verifyAccessToken(token,keys,'local','other',1000000));
 assert.throws(()=>verifyAccessToken(token,new Map(),'local','memento',1000000));
 assert.throws(()=>verifyAccessToken(token+'x',keys,'local','memento',1000000));
});
test('opaque credentials are random and cookies restrict browser access',()=>{
 const a=opaqueToken(); assert.equal(a.length,43); assert.notEqual(a,opaqueToken());
 assert.equal(tokenHash(a).length,64); assert.notEqual(tokenHash(a),a);
 assert.match(refreshCookie(a),/HttpOnly; SameSite=Strict; Secure/);
});
test('high-risk operations require fresh server authentication',()=>{
 assert.throws(()=>requireRecentAuth(null,1000000));
 assert.throws(()=>requireRecentAuth(new Date(1),1000000));
 assert.throws(()=>requireRecentAuth(new Date(1000001),1000000));
 requireRecentAuth(new Date(999999),1000000);
});
