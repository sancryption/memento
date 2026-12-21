import test from 'node:test';
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
import {once} from 'node:events';
import {setTimeout as pause} from 'node:timers/promises';
import {fileURLToPath} from 'node:url';
const url=process.env.TEST_DATABASE_URL;
test('worker becomes ready and handles SIGTERM without abrupt exit',{skip:!url,timeout:20000},async()=>{
 const workerUrl=new URL(url);workerUrl.searchParams.set('options','-c role=memento_worker');
 const child=spawn(process.execPath,[fileURLToPath(new URL('../dist/worker.js',import.meta.url))],{env:{...process.env,WORKER_DATABASE_URL:workerUrl.toString()},stdio:'pipe'});
 let diagnostics='';child.stderr.setEncoding('utf8');child.stderr.on('data',chunk=>{diagnostics+=chunk;});
 const exit=once(child,'exit');
 try {
  let ready=false;
  for(let i=0;i<30;i++){try{const r=await fetch('http://127.0.0.1:3002/ready');if(r.ok){ready=true;break;}}catch{}await pause(200);}
  assert.equal(ready,true,diagnostics);child.kill('SIGTERM');const [code]=await exit;assert.equal(code,0,diagnostics);
 }finally{child.kill('SIGKILL');}
});
