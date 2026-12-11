import assert from 'node:assert/strict';
import {createRequire} from 'node:module';
import {mkdir,writeFile,readFile} from 'node:fs/promises';
import {execFileSync} from 'node:child_process';
import path from 'node:path';
const require=createRequire(path.join(process.env.E2E_TOOL_DIR,'package.json'));
const {chromium}=require('playwright');
const base='https://recruitflow-c2c.vercel.app';
const output=path.resolve('artifacts/assessment-video');
const raw=path.resolve('artifacts/recording-raw');
await mkdir(output,{recursive:true});await mkdir(raw,{recursive:true});
const browser=await chromium.launch({headless:true});
const ctx=await browser.newContext({viewport:{width:1440,height:1000},acceptDownloads:true,recordVideo:{dir:raw,size:{width:1440,height:1000}}});
await ctx.addInitScript(()=>{
 const install=()=>{const dot=document.createElement('div');dot.setAttribute('aria-hidden','true');dot.style.cssText='position:fixed;left:0;top:0;width:17px;height:17px;border:2px solid #a65a20;background:#fff9;box-shadow:0 0 0 3px #a65a2033;border-radius:50%;z-index:2147483647;pointer-events:none;transform:translate(-50%,-50%);opacity:0;';document.body.append(dot);
 document.addEventListener('mousemove',e=>{dot.style.left=e.clientX+'px';dot.style.top=e.clientY+'px';dot.style.opacity='1';},true);
 document.addEventListener('mousedown',()=>{dot.style.background='#a65a20aa';dot.style.scale='1.5';},true);
 document.addEventListener('mouseup',()=>{dot.style.background='#fff9';dot.style.scale='1';},true);};
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',install,{once:true});else install();
});
await ctx.route('**/*',route=>{const u=new URL(route.request().url());return u.origin===base||['blob:','data:'].includes(u.protocol)?route.continue():route.abort();});
const p=await ctx.newPage(),start=Date.now(),timeline=[];
const video=p.video();p.setDefaultTimeout(30000);
const button=n=>p.getByRole('button',{name:n,exact:true});
const heading=n=>p.getByRole('heading',{name:n,exact:true});
const nav=n=>p.getByRole('navigation',{name:'Workspace navigation'}).getByRole('link',{name:n,exact:true});
const visible=async l=>l.waitFor({state:'visible'});
const wait=ms=>p.waitForTimeout(ms);
async function click(l){await visible(l);await l.scrollIntoViewIfNeeded();await l.hover();await wait(300);await l.click();await wait(650);}
async function fill(l,value){await visible(l);await l.scrollIntoViewIfNeeded();await l.fill(value);await wait(450);}
async function check(l){await visible(l);await l.scrollIntoViewIfNeeded();await l.check();await wait(350);}
async function enabled(l){await visible(l);await p.waitForFunction(el=>!el.disabled,await l.elementHandle());}
async function option(label){const l=p.getByRole('combobox',{name:label,exact:true});await l.locator('option').nth(1).waitFor({state:'attached'});await l.scrollIntoViewIfNeeded();await l.selectOption({index:1});await wait(450);}
async function api(url){const r=await ctx.request.get(base+'/api/v1'+url);assert.equal(r.status(),200);return r.json();}
async function chapter(text,fn){
 const name='indian-voice-'+String(timeline.length).padStart(2,'0')+'.wav';const file=path.join(raw,name);
 execFileSync('espeak-ng',['-v','en-in+m3','-s','150','-p','46','-w',file,text]);
 const seconds=Number(execFileSync('ffprobe',['-v','error','-show_entries','format=duration','-of','default=nw=1:nk=1',file],{encoding:'utf8'}).trim());
 const offset=Date.now()-start;timeline.push({file,offset,text,seconds});
 console.log('CHAPTER',timeline.length,text);await fn();await wait(Math.max(1000,offset+seconds*1000+1200-(Date.now()-start)));
}
async function download(label,filename,checkBytes){
 const pending=p.waitForEvent('download');await click(button(label));const d=await pending;assert.equal(d.suggestedFilename(),filename);
 const bytes=await readFile(await d.path());assert.ok(checkBytes(bytes));await d.saveAs(path.join(raw,filename));
}
try{
 await p.goto(base,{waitUntil:'domcontentloaded'});await visible(button('Enter demo'));
 await chapter('Welcome to RecruitFlow C2C, a recruitment and outreach assessment application. This walkthrough uses synthetic recruitment records and local email simulation. The application is running on its public deployment.',async()=>{await wait(1800);await click(button('Enter demo'));await visible(heading('Overview'));assert.equal((await api('/session')).workspaceMode,'DEMO');});
 await chapter('The job discovery pipeline runs seven keyword searches against the assessment dataset. We then select eligible opportunities, applying the twenty four hour, United States, Java developer and C2C filters.',async()=>{
  await click(nav('Job discovery'));await click(button('Run all 7 keywords'));await enabled(button('Run all 7 keywords'));
  await p.getByRole('combobox',{name:'Decision',exact:true}).selectOption('ELIGIBLE');const filtered=p.waitForResponse(r=>r.url().includes('/api/v1/jobs?')&&new URL(r.url()).searchParams.get('decision')==='ELIGIBLE'&&r.ok());await click(button('Apply filters'));const result=await (await filtered).json();assert.ok(result.items.length>0&&result.items.every(j=>j.decision==='ELIGIBLE'));console.log('ELIGIBLE RECORDS',result.items.length);await visible(p.getByRole('table',{name:'Stored opportunities'}).getByRole('row').nth(1));await wait(1800);
 });
 await chapter('Each opportunity includes source information and decision evidence. The operator can inspect why a record qualifies, rather than trusting an unexplained score. Results can also be exported as CSV.',async()=>{
  await download('Download current page CSV','recruitflow-jobs-page.csv',b=>b.toString().includes('ELIGIBLE'));
  await click(p.getByRole('table',{name:'Stored opportunities'}).getByRole('row').nth(1).getByRole('link',{name:'View evidence'}));await visible(heading('Decision evidence'));await heading('Decision evidence').scrollIntoViewIfNeeded();await wait(1500);
 });
 await chapter('Recruitment contacts are reviewed before outreach. The application links contact records to their source, records the reason for approval, and prevents unreviewed contacts from being used.',async()=>{
  await click(nav('Contacts'));await click(button('Pending review'));const row=p.getByRole('table',{name:'Source-linked application contacts'}).getByRole('row').nth(1);await click(row.getByRole('button',{name:/^Review /}));await fill(p.getByLabel('Review reason',{exact:true}),'Source evidence reviewed for assessment');await click(button('Approve contact'));await visible(p.getByText('Contact review recorded.',{exact:true}));
 });
 await chapter('Next, candidate consent and resume evidence are managed together. I create a sample Java developer profile, grant simulated consent and store the original resume text.',async()=>{
  await click(nav('Candidates'));await fill(p.getByLabel('Display name',{exact:true}),'Assessment Java Developer');await fill(p.getByLabel('Profile summary',{exact:true}),'Synthetic Java backend profile with Spring Boot and SQL');await check(p.getByLabel('This is entirely synthetic assessment data.'));await click(button('Create profile'));await visible(heading('Resume access blocked'));await fill(p.getByLabel('Consent decision reason'),'Synthetic assessment consent');await click(button('Grant simulated consent'));await visible(heading('Resume evidence and customization'));await fill(p.getByLabel('Resume title'),'Java Developer Resume');await fill(p.getByLabel('Synthetic resume text'),'Synthetic Java backend profile\nSkills: Java, Spring Boot, SQL');await check(p.getByLabel('This resume contains only synthetic information.'));await click(button('Save original resume'));await visible(heading('Original · Java Developer Resume'));
 });
 await chapter('The matching engine compares documented skills against the selected job. It produces an evidence report and an approval step. Once reviewed, the resulting document is available in Word and PDF formats.',async()=>{
  await option('Target eligible job');await click(button('Generate evidence match'));await visible(heading('Skill evidence report'));await heading('Skill evidence report').scrollIntoViewIfNeeded();await wait(1800);await check(p.getByLabel('I reviewed the exact output and its evidence.'));await click(button('Approve preview'));await enabled(button('Download approved PDF'));await download('Download approved DOCX','tailored-synthetic-resume.docx',b=>b.subarray(0,2).toString()==='PK');await download('Download approved PDF','tailored-synthetic-resume.pdf',b=>b.subarray(0,4).toString()==='%PDF');
 });
 await chapter('The outreach module combines an approved contact, a consenting candidate and a versioned template into a personalized message draft. The operator must review and approve the exact revision before any dispatch action.',async()=>{
  await click(nav('Outreach'));await option('Approved job / contact');await option('Consenting candidate');await option('Versioned demo template');await click(button('Generate draft'));await visible(heading('Message draft'));await heading('Message draft').scrollIntoViewIfNeeded();await wait(1500);await check(p.getByLabel('I reviewed the exact saved recipient, subject and body.'));await click(button('Approve revision'));await visible(button('Simulate send'));
 });
 await chapter('For this assessment recording, I authorize a local simulated send. The application records the result in its outbox, without delivering email to an external recipient. Conversation and suppression controls are also available.',async()=>{
  await check(p.getByLabel('I authorize this local simulation only.'));await click(button('Simulate send'));await visible(p.getByText('Recorded in the local outbox. No real email delivery.',{exact:true}));await visible(heading('Synthetic conversation'));await heading('Synthetic conversation').scrollIntoViewIfNeeded();await wait(1800);await check(p.getByLabel('I understand these are simulated events; an opt-out suppresses the mailbox across the workspace.'));await click(button('Record simulated opt-out'));await visible(p.getByText('Synthetic opt-out recorded; mailbox suppressed.',{exact:true}));
 });
 await chapter('The dashboard now reflects the recorded workflow results. The application supports HTML and CSV analytics exports, so an operator can review the pipeline and its recorded activity.',async()=>{
  const summary=await api('/analytics/summary');assert.equal(summary.messages.simulated,1);assert.ok(summary.contacts.suppressed>=1);console.log('RESULTS',JSON.stringify({jobs:summary.jobs,contacts:summary.contacts,messages:summary.messages}));await click(nav('Overview'));await wait(1800);await enabled(button('Download HTML analytics'));await download('Download HTML analytics','recruitflow-analytics.html',b=>b.toString().includes('not real email deliveries'));await download('Download analytics CSV','recruitflow-analytics.csv',b=>b.toString().toLowerCase().includes('simulation')||b.toString().includes('SIMULATED'));
 });
 await chapter('Finally, the audit trail records the completed actions. Signing out invalidates the authenticated session. The recorded workflows are operational; live LinkedIn post search and external Gmail delivery are not demonstrated here.',async()=>{
  await click(nav('Activity'));await visible(p.getByRole('table',{name:'Workspace activity, latest first'}));await wait(1800);await click(button('Sign out'));await visible(button('Enter demo'));assert.equal((await ctx.request.get(base+'/api/v1/session')).status(),401);await wait(1000);
 });
 await ctx.close();await browser.close();
 const source=await video.path();
 await writeFile(path.join(raw,'timeline.json'),JSON.stringify(timeline,null,2));
 await writeFile(path.join(output,'Narration.txt'),timeline.map(x=>x.text).join('\n\n'));
 const args=['-y','-i',source];for(const t of timeline)args.push('-i',t.file);
 const filters=timeline.map((t,i)=>'['+(i+1)+':a]adelay='+Math.round(t.offset)+':all=1[a'+i+']');
 filters.push(timeline.map((_,i)=>'[a'+i+']').join('')+'amix=inputs='+timeline.length+':duration=longest:normalize=0,alimiter=limit=0.95,apad[audio]');
 execFileSync('ffmpeg',[...args,'-filter_complex',filters.join(';'),'-map','0:v:0','-map','[audio]','-c:v','libx264','-preset','fast','-crf','23','-pix_fmt','yuv420p','-c:a','aac','-b:a','96k','-movflags','+faststart','-shortest',path.join(output,'RecruitFlow-C2C-Indian-English.mp4')],{stdio:'inherit'});
 execFileSync('ffprobe',['-v','error','-show_entries','format=duration,size:stream=codec_name,width,height','-of','json',path.join(output,'RecruitFlow-C2C-Indian-English.mp4')],{stdio:'inherit'});
 console.log('RECORDING VERIFIED: all asserted results passed; MP4 with narration generated');
}catch(e){await p.screenshot({path:path.join(raw,'failed.png'),fullPage:true}).catch(()=>{});await ctx.close().catch(()=>{});await browser.close().catch(()=>{});throw e;}
