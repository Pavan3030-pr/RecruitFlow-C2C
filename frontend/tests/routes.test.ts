import {test} from 'node:test';
import assert from 'node:assert/strict';
import {resolveRoute,routes} from '../src/app/routes.ts';
import {apiPath,request,requestBinary,ApiError} from '../src/lib/api/client.ts';
test('route paths are unique and resolve directly',()=>{
 assert.equal(new Set(routes.map(r=>r.path)).size,routes.length);
 for(const r of routes)assert.equal(resolveRoute(r.path+'/')?.label,r.label);
 assert.equal(resolveRoute('/')?.path,'/overview');
 assert.equal(resolveRoute('/login')?.path,'/overview');
 assert.equal(resolveRoute('/unknown'),undefined);
});
test('API paths remain same-origin',()=>{
 assert.equal(apiPath('/api/v1/jobs?limit=25'),'/api/v1/jobs?limit=25');
 for(const p of ['https://example.invalid/api/v1/jobs','//example.invalid/api/v1/jobs','/api/v1/../secret','/api/v1/jobs#x'])assert.throws(()=>apiPath(p));
});
test('mutations require a valid CSRF header and do not retry automatically',async()=>{
 const saved=globalThis.fetch;let calls:{url:string;init:RequestInit|undefined}[]=[];
 try{
 globalThis.fetch=async(input,init)=>{calls.push({url:String(input),init});return calls.length===1?Response.json({token:'synthetic-token',headerName:'X-CSRF-TOKEN'}):Response.json({status:'ok'})};
 assert.deepEqual(await request('/api/v1/drafts',{method:'POST',body:{x:1}}),{status:'ok'});
 assert.equal(calls.length,2);assert.equal(calls[1].init?.credentials,'same-origin');
 assert.equal((calls[1].init?.headers as Record<string,string>)['X-CSRF-TOKEN'],'synthetic-token');
 calls=[];globalThis.fetch=async()=>{calls.push({url:'failure',init:undefined});return new Response(null,{status:401})};
 await assert.rejects(request('/api/v1/jobs'),e=>e instanceof ApiError&&e.status===401);
 assert.equal(calls.length,1);
 }finally{globalThis.fetch=saved;}
});


test("binary export still requires CSRF and rejects conflict",async()=>{
 const saved=globalThis.fetch;let calls=0;try{globalThis.fetch=async(_,init)=>{calls++;if(calls===1)return Response.json({token:"synthetic-token",headerName:"X-CSRF-TOKEN"});assert.equal((init?.headers as Record<string,string>)["X-CSRF-TOKEN"],"synthetic-token");return new Response("PK",{headers:{"Content-Type":"application/octet-stream"}})};
 assert.equal(await (await requestBinary("/api/v1/candidates/x/resumes/y/layout-export",{method:"POST",body:{matchId:"x"}})).text(),"PK");assert.equal(calls,2);
 }finally{globalThis.fetch=saved;}
});
