import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {mkdir,writeFile} from 'node:fs/promises';
import {execFileSync} from 'node:child_process';
import path from 'node:path';
import {performance} from 'node:perf_hooks';
const require=createRequire(path.join(process.env.E2E_TOOL_DIR??process.cwd(),'package.json'));
const {chromium}=require('playwright');
const axe=require('axe-core');
const base='http://localhost:5173';
const artifacts=path.resolve('artifacts/e2e');
await mkdir(artifacts,{recursive:true});
const pages=[['/overview','Current job inventory'],['/jobs','Discovered opportunities'],['/contacts','Contact review queue'],['/outreach','Saved drafts'],['/templates','Versioned templates'],['/candidates','Candidate profiles'],['/activity','Recorded operational activity'],['/settings','Integration capabilities']];
async function login(page){
 await page.goto(base);await page.getByRole('button',{name:'Enter demo',exact:true}).click();
 await page.getByRole('heading',{name:'Overview',exact:true}).waitFor();
}
async function scan(page,label){
 // Playwright evaluation is test-only; production CSP remains enabled.
 await page.evaluate(axe.source);
 const result=await page.evaluate(async()=>window.axe.run(document,{runOnly:{type:'tag',values:['wcag2a','wcag2aa','wcag21a','wcag21aa','wcag22aa']}}));
 return {label,violations:result.violations.map(v=>({id:v.id,impact:v.impact,description:v.description,nodes:v.nodes.map(n=>({target:n.target,summary:n.failureSummary}))})),incomplete:result.incomplete.length};
}
async function ready(page,route,heading){
 await page.goto(base+route);
 await page.getByRole('heading',{name:heading,exact:true}).waitFor();
 await page.waitForFunction(()=>!document.querySelector('.page-body .state-box[role="status"]')&&!document.querySelector('.page-body [role="status"]')?.textContent?.includes('Refreshing workspace metrics'));
}
test('WCAG automated checks and reflow across all workspaces',{timeout:180000},async()=>{
 const browser=await chromium.launch({headless:true});
 const context=await browser.newContext({viewport:{width:1440,height:900},reducedMotion:'reduce'});
 const page=await context.newPage();page.setDefaultTimeout(15000);
 const report=[],overflows=[];
 try{
  await page.goto(base);
  await page.getByRole('button',{name:'Enter demo'}).waitFor();
  report.push(await scan(page,'login-1440'));
  await login(page);await ready(page,'/jobs','Discovered opportunities');
  await page.getByRole('button',{name:'Run search',exact:true}).click();
  await page.getByRole('table',{name:'Stored opportunities'}).getByRole('row').nth(1).waitFor();
  const evidence=await page.getByRole('table',{name:'Stored opportunities'}).getByRole('link',{name:'View evidence'}).first().getAttribute('href');
  const targets=[...pages,[evidence,'Decision evidence']];
  for(const width of [1440,768,360,320]){
   await page.setViewportSize({width,height:900});
   for(const [route,h] of targets){
    await ready(page,route,h);
    const layout=await page.evaluate(()=>({width:innerWidth,scroll:document.documentElement.scrollWidth}));
    if(layout.scroll>layout.width+1)overflows.push({route,...layout});
    if(width===1440||width===360)report.push(await scan(page,route+'-'+width));
   }
  }
  await page.screenshot({path:path.join(artifacts,'quality-mobile.png'),fullPage:true});
 }finally{await writeFile(path.join(artifacts,'accessibility.json'),JSON.stringify({report,overflows},null,2));await browser.close()}
 assert.deepEqual(overflows,[],'Unexpected horizontal document overflow');
 assert.deepEqual(report.flatMap(r=>r.violations.map(v=>({page:r.label,...v}))),[],'Automated WCAG A/AA violations');
});
test('1,000 synthetic records: API p95 and static delivery budgets',{timeout:90000},async()=>{
 const browser=await chromium.launch({headless:true});const ctx=await browser.newContext();const p=await ctx.newPage();
 const results={};
 try{
  await login(p);
  const session=await (await ctx.request.get(base+'/api/v1/session')).json();
  const wid=session.workspaceId;assert.match(wid,/^[0-9a-f-]{36}$/i);
  // Local disposable CI database only. Test data is synthetic and segregated.
  execFileSync('docker',['compose','exec','-T','db','psql','-v','ON_ERROR_STOP=1','-v','wid='+wid,'-U','recruitflow','-d','recruitflow'],{input:`
INSERT INTO jobs(id,workspace_id,source,external_id,source_url,title,description,published_at,country,region,contract_evidence,classification,reason_codes,source_mode,last_seen_at)
SELECT gen_random_uuid(), :'wid'::uuid,'DEMO','PERF-'||n,'https://example.invalid/perf/'||n,'Java Developer','Synthetic load fixture',CURRENT_TIMESTAMP,'US','US remote','C2C','ELIGIBLE','US_CONFIRMED,JAVA_ROLE,C2C_ACCEPTED','DEMO',CURRENT_TIMESTAMP
FROM generate_series(1,1000) n WHERE EXISTS(SELECT 1 FROM workspaces WHERE id=:'wid'::uuid AND mode='DEMO');
`});
  const summary=await (await ctx.request.get(base+'/api/v1/analytics/summary')).json();assert.equal(summary.jobs.total,1000);
  for(const endpoint of ['/analytics/summary','/jobs?decision=ELIGIBLE&limit=25','/contacts?limit=25','/audit?limit=25']){
   const timings=[];
   for(let n=0;n<35;n++){
    const start=performance.now();const r=await ctx.request.get(base+'/api/v1'+endpoint);assert.equal(r.status(),200);await r.body();const ms=performance.now()-start;if(n>=5)timings.push(ms);
   }
   timings.sort((a,b)=>a-b);const p95=timings[Math.ceil(timings.length*.95)-1];results[endpoint]={samples:timings.length,p95Ms:Math.round(p95*100)/100};assert.ok(p95<500,endpoint+' exceeded 500ms p95: '+p95);
  }
  const root=await ctx.request.get(base+'/');assert.equal(root.status(),200);assert.match(root.headers()['cache-control']??'',/no-cache/);
  const html=await root.text();const asset=html.match(/src="(\/assets\/[^"]+\.js)"/)?.[1];assert.ok(asset);
  const js=await ctx.request.get(base+asset,{headers:{'Accept-Encoding':'gzip'}});assert.equal(js.status(),200);assert.match(js.headers()['cache-control']??'',/max-age=31536000/);assert.equal(js.headers()['content-encoding'],'gzip');assert.ok((await js.body()).length<=280000,'Entry JS exceeds 280 KB uncompressed');
  const missing=await ctx.request.get(base+'/assets/missing.js');assert.equal(missing.status(),404);
 }finally{await writeFile(path.join(artifacts,'performance.json'),JSON.stringify(results,null,2));await browser.close()}
});
