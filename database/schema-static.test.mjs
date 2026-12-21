import test from 'node:test';
import assert from 'node:assert/strict';
import {readdirSync, readFileSync} from 'node:fs';
const schema=readFileSync('database/prisma/schema.prisma','utf8');
const migrations='database/prisma/migrations';
const sql=readdirSync(migrations,{withFileTypes:true})
 .filter(entry=>entry.isDirectory())
 .map(entry=>readFileSync(`${migrations}/${entry.name}/migration.sql`,'utf8'))
 .join('\n');
test('every structural model has SQL and forced RLS',()=>{
 for(const [,name,body] of schema.matchAll(/model (\w+) \{([\s\S]*?)\}/g)) {
  assert.ok(sql.includes(`CREATE TABLE "${name}"`),name);
  assert.ok(sql.includes(`ALTER TABLE "${name}" FORCE ROW LEVEL SECURITY`),name);
  if(name!=='User'&&name!=='AuthRequest')assert.match(body,/userId\s+String[^\r\n]*@db\.Uuid/);
 }
});
test('persisted lifecycle omits derived state and tenant foreign keys include ownership',()=>{
 const states=schema.match(/enum LifecycleState \{([\s\S]*?)\}/)[1];assert.ok(!states.includes('EXPIRING_SOON'));
 for(const [,source,fields,target,refs] of sql.matchAll(/ALTER TABLE "([^"]+)" ADD CONSTRAINT "[^"]+" FOREIGN KEY \(([^)]+)\) REFERENCES "([^"]+)" \(([^)]+)\)/g)) {
  if(target==='User'){assert.equal(fields,'"userId"');assert.equal(refs,'"id"');}
  else {assert.ok(fields.includes('"userId"'),source);assert.ok(refs.includes('"userId"'),target);}
 }
 assert.ok(sql.includes('REVOKE UPDATE ON "AuditEvent", "LifecycleEvent"'));
});

test('pre-authentication ledger is inaccessible to tenant role',()=>{assert.ok(!sql.includes('GRANT SELECT, INSERT, UPDATE ON "AuthRequest" TO memento_tenant'));assert.ok(sql.includes('GRANT SELECT, INSERT ON "AuthRequest" TO memento_auth'));});
