import {test} from 'node:test';
import assert from 'node:assert/strict';
import {retryBootstrap} from '../src/lib/api/bootstrap.ts';
import {AuthHttpError,parseCapabilities,parseSession} from '../src/lib/api/auth.ts';
const fast={maxAttempts:5,attemptTimeoutMs:100,delayMs:1,budgetMs:500};
test('cold start recovers without user action',async()=>{
  const attempts:number[]=[];let calls=0;
  const data=await retryBootstrap(async()=>{
    if(++calls===1)throw new AuthHttpError(503);
    if(calls===2)throw new TypeError('network unavailable');
    return {session:null};
  },new AbortController().signal,n=>attempts.push(n),fast);
  assert.deepEqual(attempts,[1,2,3]);assert.deepEqual(data,{session:null});
});
test('permanent authorization errors are not retried',async()=>{
  let calls=0;
  await assert.rejects(retryBootstrap(async()=>{calls++;throw new AuthHttpError(403);},new AbortController().signal,()=>{},fast),AuthHttpError);
  assert.equal(calls,1);
});
test('transient failures stop at the configured limit',async()=>{
  let calls=0;
  await assert.rejects(retryBootstrap(async()=>{calls++;throw new AuthHttpError(502);},new AbortController().signal,()=>{},fast),AuthHttpError);
  assert.equal(calls,5);
});
test('navigation abort stops automatic retry',async()=>{
  const controller=new AbortController();let calls=0;
  const pending=retryBootstrap(async()=>{calls++;controller.abort();throw new Error('offline');},controller.signal,()=>{},fast);
  await assert.rejects(pending,{name:'AbortError'});assert.equal(calls,1);
});
test('each bootstrap attempt is cancelled before the next',async()=>{
  let previous:AbortSignal|undefined;let calls=0;
  await retryBootstrap(async signal=>{
    calls++;if(previous)assert.equal(previous.aborted,true);
    previous=signal;if(calls<2)throw new Error('offline');return true;
  },new AbortController().signal,()=>{},fast);
  assert.equal(calls,2);
});
test('rejects proxy HTML or malformed identity and capabilities payloads',()=>{
  for(const value of [null,'<html>',{}, {demoLogin:true}])assert.throws(()=>parseCapabilities(value));
  for(const value of [null,{}, {userId:'x',workspaceId:'y',displayName:'n',role:'ADMIN',workspaceMode:'DEMO'}])assert.throws(()=>parseSession(value));
  const caps={demoLogin:true,linkedinLogin:false,linkedinPostSearch:false,externalEmailDelivery:false,mode:'DEMO'};
  assert.deepEqual(parseCapabilities(caps),caps);
  const session={userId:'x',workspaceId:'y',displayName:'Demo operator',role:'OPERATOR',workspaceMode:'DEMO'};
  assert.deepEqual(parseSession(session),session);
});
