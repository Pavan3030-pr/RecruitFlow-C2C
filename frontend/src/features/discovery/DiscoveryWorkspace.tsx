import {csv,downloadFile} from '../../lib/exports';
import {useEffect,useRef,useState} from 'react';
import type {FormEvent,ReactNode} from 'react';
import type {Session,Capabilities} from '../../lib/api/auth';
import {ApiError,request} from '../../lib/api/client';
import {Panel,State,Pill,DataTable} from '../../components/WorkspaceComponents';
import {keywords,decisions,countKeys,jobsPath,age,type Decision,type JobPage,type Run} from './model';
type Props={session:Session;capabilities:Capabilities|null;onExpired:()=>void;link:(target:string,label:string,primary?:boolean)=>ReactNode};
export default function DiscoveryWorkspace({session,capabilities,onExpired,link}:Props){
 const [keyword,setKeyword]=useState('Java Developer'),[filter,setFilter]=useState(''),[applied,setApplied]=useState({keyword:'',decision:'' as Decision}),[decision,setDecision]=useState<Decision>('');
 const [cursor,setCursor]=useState<string|null>(null),[history,setHistory]=useState<(string|null)[]>([]),[page,setPage]=useState<JobPage|null>(null),[revision,setRevision]=useState(0);
 const [loading,setLoading]=useState(true),[running,setRunning]=useState(false),[error,setError]=useState(''),[runError,setRunError]=useState(''),[runs,setRuns]=useState<{keyword:string;run:Run}[]>([]),[progress,setProgress]=useState('');
 const mutation=useRef<AbortController|null>(null);
 const [importText,setImportText]=useState(''),[permission,setPermission]=useState(false),[importBusy,setImportBusy]=useState(false),[importNotice,setImportNotice]=useState('');
 const [single,setSingle]=useState({externalId:'',sourceUrl:'',title:'',description:'',publishedAt:'',country:'',region:'',contractEvidence:''});
 const [singlePermission,setSinglePermission]=useState(false),[extract,setExtract]=useState(false);
 const setField=(key:keyof typeof single,value:string)=>setSingle(old=>({...old,[key]:value}));
 const source=session.workspaceMode==='DEMO'?'DEMO':'APPROVED';
 const canRun=session.role!=='REVIEWER'&&(source==='DEMO'||capabilities?.approvedJobSearch===true);
 useEffect(()=>()=>mutation.current?.abort(),[]);
 useEffect(()=>{
  let active=true;const c=new AbortController();const t=window.setTimeout(()=>c.abort(),12000);
  setLoading(true);setError('');setPage(null);
  request<JobPage>(jobsPath(applied.keyword,applied.decision,cursor),{signal:c.signal}).then(result=>{if(active){if(!Array.isArray(result.items))throw Error('Invalid job page');setPage(result)}}).catch(e=>{if(active){if(e instanceof ApiError&&e.status===401)onExpired();else setError(e instanceof ApiError?e.message:'Could not load jobs.')}}).finally(()=>{window.clearTimeout(t);if(active)setLoading(false)});
  return()=>{active=false;c.abort();window.clearTimeout(t)};
 },[applied,cursor,revision,onExpired]);
 function apply(k:string,d:Decision){setApplied({keyword:k,decision:d});setCursor(null);setHistory([]);setRevision(n=>n+1)}
 async function discover(all:boolean){
  if(!canRun||mutation.current)return;
  const queue=all?[...keywords]:[keyword.trim()];if(!queue[0])return;
  const c=new AbortController();mutation.current=c;setRunning(true);setRunError('');setRuns([]);
  try{
   for(let i=0;i<queue.length;i++){
    setProgress('Searching '+queue[i]+' ('+(i+1)+'/'+queue.length+')');
    const run=await request<Run>('/api/v1/discovery/runs',{method:'POST',body:{source,keyword:queue[i],limit:50},signal:AbortSignal.any([c.signal,AbortSignal.timeout(15000)])});
    if(c.signal.aborted)return;
    setRuns(old=>[...old,{keyword:queue[i],run}]);
    if(run.status==='FAILED'){setRunError('Source returned '+(run.errorCode??'FAILED')+'. Remaining searches stopped; no fallback source used.');break}
   }
  }catch(e){if(!c.signal.aborted){if(e instanceof ApiError&&e.status===401)onExpired();else setRunError('Search could not be confirmed. Refresh stored results before retrying. No automatic retry was made.');}}
  finally{if(!c.signal.aborted){setRunning(false);setProgress('');setFilter('');setDecision('');apply('','');}mutation.current=null;}
 }
 async function importRecords(){
  if(importBusy||!permission||session.workspaceMode!=='AUTHORIZED_TEST'||session.role!=='OWNER')return;
  setImportNotice('');let records:unknown;
  try{records=JSON.parse(importText);if(!Array.isArray(records)||records.length===0||records.length>50)throw Error('Invalid records');}
  catch{setImportNotice('Provide a valid JSON array containing 1–50 source-authorized records.');return;}
  setImportBusy(true);
  try{
   const run=await request<Run>('/api/v1/discovery/import',{method:'POST',body:{permissionConfirmed:true,records}});
   setRuns([{keyword:'Authorized record import',run}]);setImportNotice('Import recorded. Review source evidence and eligibility before using contacts.');setImportText('');setPermission(false);apply('','');
  }catch(e){if(e instanceof ApiError&&e.status===401)onExpired();else setImportNotice('Import rejected or unavailable. Check source permission and the record format; no automatic retry.');}
  finally{setImportBusy(false);}
 }
 async function importSingle(){
  if(importBusy||!singlePermission||session.workspaceMode!=='AUTHORIZED_TEST'||session.role!=='OWNER')return;
  if(!single.externalId.trim()||!single.sourceUrl.trim()||!single.title.trim()||!single.description.trim()||!single.publishedAt)return;
  setImportBusy(true);setImportNotice('');
  try{
   const publishedAt=new Date(single.publishedAt).toISOString();
   const run=await request<Run>('/api/v1/discovery/import-text',{method:'POST',body:{...single,country:single.country.trim()||null,publishedAt,permissionConfirmed:true,contactExtractionPermitted:extract}});
   setRuns([{keyword:'Authorized record import',run}]);setImportNotice('Record imported. Inspect eligibility and application-contact evidence before review.');apply('','');
   setSingle({externalId:'',sourceUrl:'',title:'',description:'',publishedAt:'',country:'',region:'',contractEvidence:''});setSinglePermission(false);setExtract(false);
  }catch(e){if(e instanceof ApiError&&e.status===401)onExpired();else setImportNotice('Import rejected or unavailable. Check original source details.');}
  finally{setImportBusy(false);}
 }
 function reset(){setKeyword('Java Developer');setFilter('');setDecision('');apply('','')}
 const items=page?.items??[];
 return <>
  <Panel title="Search opportunity posts">
   <form className="search-grid" onSubmit={(e:FormEvent)=>{e.preventDefault();void discover(false)}}>
    <label className="field">Search keyword<input value={keyword} maxLength={120} required onChange={e=>setKeyword(e.target.value)} disabled={running}/></label>
    <button type="submit" disabled={!canRun||running||!keyword.trim()}>{running?'Searching…':'Run search'}</button>
    <button type="button" className="secondary-action" disabled={!canRun||running} onClick={()=>void discover(true)}>Run all 7 keywords</button>
   </form>
   <div className="keyword-row" aria-label="Suggested search keywords">{keywords.map(k=><button type="button" className="keyword-button" key={k} aria-pressed={keyword===k} disabled={running} onClick={()=>setKeyword(k)}>{k}</button>)}</div>
   <p className="rule-note">Source: {source==='DEMO'?'Synthetic demo fixture':'Authorized provider feed'} · Eligibility: rolling 24 hours · United States · Java developer · C2C. Rejected and review results remain visible for transparency.</p>
   {!canRun&&<p className="auth-error" role="status">{session.role==='REVIEWER'?'Reviewer access is read-only.':'Approved job search is not configured; no synthetic fallback is used.'}</p>}
   {progress&&<p role="status">{progress}</p>}
   {runError&&<State title={runError} error/>}
   {runs.map(({keyword,run})=><div className="dashboard-note" key={run.id}><div className="section-head"><strong>{keyword}</strong><Pill value={run.status}/></div><div className="run-summary">{countKeys.map(k=><div key={k}><span className="small">{k}</span><strong>{run.counts[k]??0}</strong></div>)}</div>{run.errorCode&&<p className="small">{run.errorCode}</p>}</div>)}
   {runs.length>1&&<p className="small">Individual run counts may overlap; the stored inventory deduplicates jobs.</p>}
  </Panel>
  {session.workspaceMode==='AUTHORIZED_TEST'&&session.role==='OWNER'&&<Panel title="Import authorized job records">
   <p className="small">Import a JSON export you are permitted to process. This is not automated LinkedIn search. Use the original publication timestamp and source URL; include only explicitly published application contacts with permission for this purpose.</p>
   <form className="operations-form" onSubmit={e=>{e.preventDefault();void importSingle()}}>
   <h3>Import one authorized post</h3>
   <label className="field">Source record ID<input required maxLength={160} value={single.externalId} onChange={e=>setField('externalId',e.target.value)}/></label>
   <label className="field">Original source URL<input required type="url" maxLength={2048} value={single.sourceUrl} onChange={e=>setField('sourceUrl',e.target.value)}/></label>
   <label className="field">Job title<input required maxLength={250} value={single.title} onChange={e=>setField('title',e.target.value)}/></label>
   <label className="field">Original publication time (your local timezone)<input required type="datetime-local" value={single.publishedAt} onChange={e=>setField('publishedAt',e.target.value)}/></label>
   <label className="field">Country code (two letters, blank if unknown)<input maxLength={2} value={single.country} onChange={e=>setField('country',e.target.value.toUpperCase())}/></label>
   <label className="field">Original location evidence<input maxLength={160} value={single.region} onChange={e=>setField('region',e.target.value)}/></label>
   <label className="field">Original contract evidence<input maxLength={250} value={single.contractEvidence} onChange={e=>setField('contractEvidence',e.target.value)}/></label>
   <label className="field">Original post text<textarea required rows={6} maxLength={12000} value={single.description} onChange={e=>setField('description',e.target.value)}/></label>
   <label className="check-field"><input type="checkbox" checked={singlePermission} onChange={e=>setSinglePermission(e.target.checked)}/>I am authorized to process this exact source record.</label>
   <label className="check-field"><input type="checkbox" checked={extract} disabled={!singlePermission} onChange={e=>setExtract(e.target.checked)}/>I am also authorized to process the expressly designated application mailbox in the post.</label>
   <button disabled={importBusy||!singlePermission}>Import post and evaluate</button>
   </form><details><summary>Advanced JSON import</summary>
   <label className="field">Authorized JSON records<textarea rows={8} maxLength={180000} value={importText} onChange={e=>setImportText(e.target.value)} disabled={importBusy} placeholder='[{"externalId":"source-id","sourceUrl":"https://your-approved-source.org/job","title":"Java Developer","description":"Original job text","publishedAt":"2026-12-11T06:00:00Z","country":"US","region":"Dallas, TX","contractEvidence":"C2C","applicationContacts":[]}]'/></label>
   <label className="check-field"><input type="checkbox" checked={permission} onChange={e=>setPermission(e.target.checked)} disabled={importBusy}/>I have authorization to process these source records and any included application contacts.</label>
   <button type="button" disabled={!permission||!importText.trim()||importBusy} onClick={()=>void importRecords()}>{importBusy?'Importing…':'Import authorized records'}</button>
   </details>{importNotice&&<p role="status">{importNotice}</p>}
  </Panel>}
  <Panel title="Discovered opportunities" action={<button className="secondary-action" disabled={loading||running} onClick={()=>setRevision(n=>n+1)}>Refresh</button>}>
   <form className="filter-grid" onSubmit={e=>{e.preventDefault();apply(filter,decision)}}>
    <label className="field">Filter stored records<input maxLength={120} value={filter} onChange={e=>setFilter(e.target.value)} placeholder="Role, contract or keyword"/></label>
    <label className="field">Decision<select aria-label="Decision" value={decision} onChange={e=>setDecision(e.target.value as Decision)}>{decisions.map(d=><option key={d} value={d}>{d||'All decisions'}</option>)}</select></label>
    <div className="card-actions"><button type="submit" disabled={loading||running}>Apply filters</button><button type="button" className="secondary-action" disabled={running} onClick={reset}>Reset filters</button></div>
   </form>
   {loading?<State title="Loading opportunities…" loading/>:error?<State title={error} error action={<button onClick={()=>setRevision(n=>n+1)}>Retry</button>}/>:items.length===0?<State title="No matching jobs" description="Run a search or reset the filters to view stored records."/>:<>
   <div className="card-actions"><button className="secondary-action" disabled={loading||running} onClick={()=>downloadFile(csv([['Mode','Source ID','Title','Source URL','Published UTC','Country','Region','Contract','Decision','Reasons','Contact capture'],...items.map(j=>[j.sourceMode,j.externalId,j.title,j.sourceUrl,j.publishedAt,j.country,j.region,j.contractEvidence,j.decision,j.reasons.join('; '),j.contactCaptureState])]),'text/csv;charset=utf-8','recruitflow-jobs-page.csv')}>Download current page CSV</button></div>
   <p className="small">Showing {items.length} records on this page · {items.filter(j=>j.decision==='ELIGIBLE').length} eligible on this page</p>
   <div className="discovery-table"><DataTable caption="Stored opportunities" columns={['Role / opportunity','Location','Age','Contract','Decision','Contact capture','Review']} rows={items.map(j=>({id:j.id,cells:[j.title,j.region??'Unknown',age(j.publishedAt,page!.asOf),j.contractEvidence,<Pill value={j.decision}/>,j.contactCaptureState.replaceAll('_',' '),link('/jobs/'+j.id,'View evidence')]}))}/></div>
   <div className="job-cards">{items.map(j=><article key={j.id} className="job-card"><div className="section-head"><strong>{j.title}</strong><Pill value={j.decision}/></div><dl><div><dt>Location</dt><dd>{j.region??'Unknown'}</dd></div><div><dt>Age</dt><dd>{age(j.publishedAt,page!.asOf)}</dd></div><div><dt>Contract</dt><dd>{j.contractEvidence}</dd></div><div><dt>Contact capture</dt><dd>{j.contactCaptureState}</dd></div></dl>{link('/jobs/'+j.id,'View evidence')}</article>)}</div>
   </>}
   <div className="pagination"><p className="small">Page {history.length+1}{page?.nextCursor?' · More results available':''}</p><div className="card-actions"><button className="secondary-action" disabled={loading||running||!history.length} onClick={()=>{setCursor(history.at(-1)??null);setHistory(old=>old.slice(0,-1))}}>Previous</button><button className="secondary-action" disabled={loading||running||!page?.nextCursor} onClick={()=>{if(page?.nextCursor){setHistory(old=>[...old,cursor]);setCursor(page.nextCursor)}}}>Next page</button></div></div>
   <p className="small">Contact capture indicates source evidence availability, not contact approval. Open a job to inspect current contact status.</p>
  </Panel>
 </>;
}
