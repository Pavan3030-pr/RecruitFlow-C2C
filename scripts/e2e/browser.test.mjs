import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {mkdir,readFile} from 'node:fs/promises';
import path from 'node:path';
const require=createRequire(path.join(process.env.E2E_TOOL_DIR??process.cwd(),'package.json'));
const {chromium}=require('playwright');
const base=process.env.E2E_BASE_URL??'http://localhost:5173';
assert.ok(['http://localhost:5173','https://recruitflow-c2c.vercel.app'].includes(base),'Only approved local or public assessment origin');
const publicRun=base.startsWith('https:');
const artifacts=path.resolve('artifacts/e2e');
await mkdir(artifacts,{recursive:true});
async function withBrowser(name,viewport,run){
 const browser=await chromium.launch({headless:true});
 const context=await browser.newContext({viewport,acceptDownloads:true});
 const page=await context.newPage();
 page.setDefaultTimeout(publicRun?30000:15000);
 const pageErrors=[],external=[];
 page.on('pageerror',e=>pageErrors.push(e.message));
 await context.route('**/*',async route=>{
  const u=new URL(route.request().url());
  if(u.origin===base||['data:','blob:'].includes(u.protocol))await route.continue();
  else {external.push(u.origin);await route.abort();}
 });
 try{
  await run(page,context,browser);
  assert.deepEqual(pageErrors,[],'Unexpected browser exceptions');
  assert.deepEqual(external,[],'Unexpected external browser requests');
  await page.screenshot({path:path.join(artifacts,name+'-passed.png'),fullPage:true});
 }catch(e){
  await page.screenshot({path:path.join(artifacts,name+'-failed.png'),fullPage:true}).catch(()=>{});
  throw e;
 }finally{await browser.close()}
}
const button=(p,n)=>p.getByRole('button',{name:n,exact:true});
const heading=(p,n)=>p.getByRole('heading',{name:n,exact:true});
const nav=(p,n)=>p.getByRole('navigation',{name:'Workspace navigation'}).getByRole('link',{name:n,exact:true});
const visible=async l=>{await l.waitFor({state:'visible'});};
async function enabled(l){await l.waitFor({state:'visible'});await l.page().waitForFunction(el=>!el.disabled,await l.elementHandle());}
async function firstOption(p,label){const l=p.getByRole('combobox',{name:label,exact:true});await l.locator('option').nth(1).waitFor({state:'attached'});await l.selectOption({index:1});}
async function enter(p){await p.goto(base);await button(p,'Enter demo').click();await visible(heading(p,'Overview'));const session=await p.context().request.get(base+'/api/v1/session');assert.equal(session.status(),200);assert.equal((await session.json()).workspaceMode,'DEMO');if(publicRun){const cookies=await p.context().cookies(base);const id=cookies.find(c=>c.name==='JSESSIONID');assert.ok(id?.secure&&id?.httpOnly,'Public session must use secure HTTP-only cookies');}}
async function api(ctx,url){const r=await ctx.request.get(base+'/api/v1'+url);assert.equal(r.status(),200,url);return r.json()}
async function discover(p){
 await nav(p,'Job discovery').click();await button(p,'Run all 7 keywords').click();
 await enabled(button(p,'Run all 7 keywords'));
 await p.getByRole('combobox',{name:'Decision',exact:true}).selectOption('ELIGIBLE');
 const filtered=p.waitForResponse(r=>r.url().includes('/api/v1/jobs?')&&new URL(r.url()).searchParams.get('decision')==='ELIGIBLE'&&r.ok());
 await button(p,'Apply filters').click();const result=await (await filtered).json();
 assert.ok(result.items.length>0);assert.ok(result.items.every(j=>j.decision==='ELIGIBLE'));
 await visible(p.getByRole('table',{name:'Stored opportunities'}).getByRole('row').nth(1));
 await visible(p.getByRole('table',{name:'Stored opportunities'}).getByRole('cell',{name:'ELIGIBLE',exact:true}).first());
}
test('desktop: discovery, evidence, approval, revision invalidation, simulation, suppression and audit', {timeout:publicRun?240000:120000},async()=>{
 await withBrowser('desktop-outreach',{width:1440,height:1000},async(p,ctx,browser)=>{
  await enter(p);await discover(p);
  const csvDownload=p.waitForEvent('download');await button(p,'Download current page CSV').click();
  const jobCsv=await csvDownload;assert.equal(jobCsv.suggestedFilename(),'recruitflow-jobs-page.csv');assert.ok((await readFile(await jobCsv.path(),'utf8')).includes('ELIGIBLE'));
  const row=p.getByRole('table',{name:'Stored opportunities'}).getByRole('row').nth(1);
  await row.getByRole('link',{name:'View evidence'}).click();
  await visible(heading(p,'Opportunity review'));
  await visible(heading(p,'Decision evidence'));
  const jobPath=new URL(p.url()).pathname;
  await p.reload();await visible(heading(p,'Decision evidence'));
  await nav(p,'Contacts').click();await button(p,'Pending review').click();
  const contactRow=p.getByRole('table',{name:'Source-linked application contacts'}).getByRole('row').nth(1);
  await contactRow.getByRole('button',{name:/^Review /}).click();
  assert.equal(await button(p,'Approve contact').isDisabled(),true);
  await p.getByLabel('Review reason',{exact:true}).fill('Synthetic browser evidence checked');
  await button(p,'Approve contact').click();
  await visible(p.getByText('Contact review recorded.',{exact:true}));
  await nav(p,'Outreach').click();
  await firstOption(p,'Approved job / contact');await firstOption(p,'Consenting candidate');await firstOption(p,'Versioned demo template');
  await button(p,'Generate draft').click();await visible(heading(p,'Message draft'));
  assert.equal(await button(p,'Approve revision').isDisabled(),true);
  await p.getByLabel('I reviewed the exact saved recipient, subject and body.').check();
  await button(p,'Approve revision').click();await visible(button(p,'Simulate send'));
  assert.equal(await button(p,'Simulate send').isDisabled(),true);
  await p.getByLabel('Subject',{exact:true}).fill('Synthetic browser revision');
  assert.equal(await button(p,'Simulate send').isDisabled(),true);
  await button(p,'Save revision').click();await visible(button(p,'Approve revision'));
  assert.equal(await button(p,'Approve revision').isDisabled(),true);
  await p.getByLabel('I reviewed the exact saved recipient, subject and body.').check();await button(p,'Approve revision').click();
  await p.getByLabel('I authorize this local simulation only.').check();await button(p,'Simulate send').click();
  await visible(p.getByText('Recorded in the local outbox. No real email delivery.',{exact:true}));
  await visible(heading(p,'Synthetic conversation'));
  await p.getByLabel('I understand these are simulated events; an opt-out suppresses the mailbox across the workspace.').check();
  await button(p,'Record simulated opt-out').click();
  await visible(p.getByText('Synthetic opt-out recorded; mailbox suppressed.',{exact:true}));
  const summary=await api(ctx,'/analytics/summary');assert.equal(summary.messages.simulated,1);assert.ok(summary.contacts.suppressed>=1);
  await nav(p,'Overview').click();
  for(const [label,filename,marker] of [['Download HTML analytics','recruitflow-analytics.html','not real email deliveries'],['Download analytics CSV','recruitflow-analytics.csv','SIMULATED']]){
   await enabled(button(p,label));const pending=p.waitForEvent('download');await button(p,label).click();const report=await pending;assert.equal(report.suggestedFilename(),filename);
   const content=await readFile(await report.path(),'utf8');assert.ok(content.toLowerCase().includes(marker.toLowerCase().replace('simulated','simulation'))||content.toLowerCase().includes(marker.toLowerCase()));
  }
  await nav(p,'Activity').click();await p.getByRole('combobox',{name:'Activity category',exact:true}).selectOption('SECURITY');
  await visible(p.getByRole('table',{name:'Workspace activity, latest first'}).getByText('LOCAL ATTEMPT SIMULATED',{exact:true}));
  await nav(p,'Templates').click();await visible(heading(p,'Versioned templates'));
  await visible(p.getByText(/Only a demo workspace owner/));assert.equal(await button(p,'Publish new revision').count(),0);
  await nav(p,'Settings').click();await visible(heading(p,'Integration capabilities'));
  const other=await browser.newContext();try{
   const q=await other.newPage();await enter(q);
   const denied=await other.request.get(base+'/api/v1'+jobPath);assert.equal(denied.status(),404);
   const isolated=await api(other,'/analytics/summary');assert.equal(isolated.jobs.total,0);assert.equal(isolated.messages.simulated,0);
  }finally{await other.close()}
  await button(p,'Sign out').click();await visible(button(p,'Enter demo'));
  assert.equal((await ctx.request.get(base+'/api/v1/session')).status(),401);
 })
});
test('desktop: candidate consent, original resume, exact export and deletion', {timeout:publicRun?240000:120000},async()=>{
 await withBrowser('desktop-resume',{width:1440,height:1000},async(p,ctx)=>{
  await enter(p);await discover(p);await nav(p,'Candidates').click();
  await p.getByLabel('Display name',{exact:true}).fill('Synthetic Browser Candidate');
  await p.getByLabel('Profile summary',{exact:true}).fill('Synthetic Java assessment profile');
  assert.equal(await button(p,'Create profile').isDisabled(),true);
  await p.getByLabel('This is entirely synthetic assessment data.').check();await button(p,'Create profile').click();
  await visible(heading(p,'Resume access blocked'));
  await p.getByLabel('Consent decision reason').fill('Synthetic consent for browser tests');
  await button(p,'Grant simulated consent').click();await visible(heading(p,'Resume evidence and customization'));
  await p.getByLabel('Resume title').fill('Synthetic browser resume');
  await p.getByLabel('Synthetic resume text').fill('Synthetic profile\nSkills: Java, Spring Boot, SQL');
  await p.getByLabel('This resume contains only synthetic information.').check();await button(p,'Save original resume').click();
  await visible(heading(p,'Original · Synthetic browser resume'));
  await firstOption(p,'Target eligible job');await button(p,'Generate evidence match').click();
  await visible(heading(p,'Skill evidence report'));
  assert.equal(await button(p,'Download approved text').isDisabled(),true);
  await p.getByLabel('I reviewed the exact output and its evidence.').check();await button(p,'Approve preview').click();
  await enabled(button(p,'Download approved text'));
  const downloaded=p.waitForEvent('download');await button(p,'Download approved text').click();
  const d=await downloaded;assert.equal(d.suggestedFilename(),'tailored-synthetic-resume.txt');
  const output=await readFile(await d.path(),'utf8');assert.ok(output.includes('Skills: Java, Spring Boot, SQL'));
  const sourceDocuments=[];
  for(const [format,signature] of [['DOCX','PK'],['PDF','%PDF']]){
   const pending=p.waitForEvent('download');await button(p,'Download approved '+format).click();const exported=await pending;
   assert.equal(exported.suggestedFilename(),'tailored-synthetic-resume.'+format.toLowerCase());
   const bytes=await readFile(await exported.path());assert.ok(bytes.subarray(0,signature.length).toString()===signature);sourceDocuments.push({format:format.toLowerCase(),bytes,signature});
  }
  for(const {format,bytes,signature} of sourceDocuments){
   const label='Layout source '+format;
   await p.getByLabel('Resume title').fill(label);
   await p.getByLabel('Original DOCX or PDF (optional, 1 MiB max)',{exact:true}).setInputFiles({name:'original.'+format,mimeType:format==='pdf'?'application/pdf':'application/vnd.openxmlformats-officedocument.wordprocessingml.document',buffer:bytes});
   await p.getByLabel('This resume contains only synthetic information.').check();await button(p,'Save original resume').click();
   await visible(heading(p,'Original · '+label));await firstOption(p,'Target eligible job');await button(p,'Generate evidence match').click();
   await visible(heading(p,'Skill evidence report'));assert.equal(await button(p,'Download layout-preserving document').isDisabled(),true);
   await p.getByLabel('I reviewed the exact output and its evidence.').check();await button(p,'Approve preview').click();await enabled(button(p,'Download layout-preserving document'));
   const preserved=p.waitForEvent('download');await button(p,'Download layout-preserving document').click();const file=await preserved;assert.equal(file.suggestedFilename(),'layout-preserved-synthetic-resume.'+format);
   const saved=await readFile(await file.path());assert.equal(saved.subarray(0,signature.length).toString(),signature);assert.ok(saved.length>bytes.length/2);
  }
  await p.getByLabel('Delete this resume and its match records.').check();await button(p,'Remove resume').click();
  await visible(p.getByText('Resume removed.',{exact:true}));
  await p.getByLabel('Consent decision reason').fill('Synthetic consent withdrawn');await button(p,'Withdraw consent').click();
  await visible(heading(p,'Resume access blocked'));
  const candidates=await api(ctx,'/candidates?limit=100');assert.equal(candidates.items.find(c=>c.name==='Synthetic Browser Candidate').consentState,'REVOKED');
  await p.getByLabel('Remove active profile and all stored resumes; preserve simulated historical records.').check();await button(p,'Remove candidate').click();
  await visible(p.getByText('Active profile removed, resumes purged, simulated historical evidence retained.',{exact:true}));
 })
});
test('mobile: navigation disclosure, keyboard dismissal and responsive job evidence',{timeout:publicRun?120000:90000},async()=>{
 await withBrowser('mobile-discovery',{width:390,height:844},async(p)=>{
  await enter(p);const menu=button(p,'Menu');await menu.click();
  await visible(nav(p,'Job discovery'));await p.keyboard.press('Escape');
  assert.equal(await menu.getAttribute('aria-expanded'),'false');
  await menu.click();await nav(p,'Job discovery').click();
  await button(p,'Run search').click();await enabled(button(p,'Run search'));
  const card=p.locator('.job-cards .job-card').first();await visible(card);
  await card.getByRole('link',{name:'View evidence'}).click();await visible(heading(p,'Opportunity review'));
  assert.ok(await p.evaluate(()=>document.documentElement.scrollWidth<=window.innerWidth+1),'Mobile horizontal page overflow');
  await p.getByRole('link',{name:'Back to discovery'}).click();await visible(heading(p,'Job discovery'));
 })
});

if(publicRun)test('public: OAuth redirect and private provider access guards',{timeout:60000},async()=>{
 const browser=await chromium.launch({headless:true});const ctx=await browser.newContext();
 try{
  const oauth=await ctx.request.get(base+'/oauth2/authorization/linkedin',{maxRedirects:0});assert.equal(oauth.status(),302);
  const url=new URL(oauth.headers().location);assert.equal(url.origin,'https://www.linkedin.com');assert.equal(url.pathname,'/oauth/v2/authorization');assert.equal(url.searchParams.get('redirect_uri'),base+'/login/oauth2/code/linkedin');assert.ok(url.searchParams.get('state'));assert.ok(url.searchParams.get('nonce'));assert.ok(url.searchParams.get('scope').split(' ').includes('email'));
  const p=await ctx.newPage();await enter(p);
  for(const endpoint of ['/integrations/gmail-test','/integrations/ai-test']){
   const r=await ctx.request.get(base+'/api/v1'+endpoint);assert.equal(r.status(),403,'Public demo cannot access private integrations');
  }
  await nav(p,'Settings').click();await visible(heading(p,'Integration capabilities'));
  assert.equal(await heading(p,'Authorized Gmail connectivity test').count(),0);
  assert.equal(await heading(p,'Free AI provider test').count(),0);
 }finally{await browser.close()}
});
