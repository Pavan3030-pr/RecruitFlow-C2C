import {useEffect,useRef,useState} from 'react';
import type {ReactNode} from 'react';
import type {Session} from '../../lib/api/auth';
import {ApiError,request,type Page} from '../../lib/api/client';
import {Panel,State,Pill} from '../../components/WorkspaceComponents';
import {age,safeSource,canApprove,reasonLabels,type Job,type Contact} from './model';
import {formatDate} from '../dashboard/model';
type Props={id:string;session:Session;onExpired:()=>void;link:(target:string,label:string,primary?:boolean)=>ReactNode};
export default function JobDetail({id,session,onExpired,link}:Props){
 const [job,setJob]=useState<Job|null>(null),[contacts,setContacts]=useState<Contact[]>([]),[loading,setLoading]=useState(true),[error,setError]=useState(''),[reviewError,setReviewError]=useState(''),[revision,setRevision]=useState(0),[reasons,setReasons]=useState<Record<string,string>>({}),[busy,setBusy]=useState<string|null>(null);
 const mutation=useRef<AbortController|null>(null);
 useEffect(()=>()=>mutation.current?.abort(),[]);
 useEffect(()=>{
  let active=true;const c=new AbortController();const t=window.setTimeout(()=>c.abort(),12000);setLoading(true);setError('');
  Promise.all([request<Job>('/api/v1/jobs/'+id,{signal:c.signal}),request<Page<Contact>>('/api/v1/contacts?jobId='+id+'&limit=100',{signal:c.signal})]).then(([j,p])=>{if(active){setJob(j);setContacts(p.items)}}).catch(e=>{if(active){if(e instanceof ApiError&&e.status===401)onExpired();else setError(e instanceof ApiError&&e.status===404?'Job not found in this workspace.':'Unable to load job evidence.')}}).finally(()=>{window.clearTimeout(t);if(active)setLoading(false)});
  return()=>{active=false;c.abort();window.clearTimeout(t)};
 },[id,revision,onExpired]);
 async function review(c:Contact,state:'APPROVED'|'REJECTED'){
  const reason=reasons[c.associationId]?.trim();
  if(!reason||mutation.current||session.role==='REVIEWER'||(state==='APPROVED'&&!canApprove(c,session.role)))return;
  const controller=new AbortController();mutation.current=controller;setBusy(c.associationId);setReviewError('');
  try{const updated=await request<Contact>('/api/v1/jobs/'+id+'/contacts/'+c.contactId+'/review',{method:'POST',body:{state,version:c.version,reason},signal:AbortSignal.any([controller.signal,AbortSignal.timeout(12000)])});if(!controller.signal.aborted){setContacts(old=>old.map(x=>x.associationId===updated.associationId?updated:x));setReasons(old=>({...old,[c.associationId]:''}));}}
  catch(e){if(!controller.signal.aborted){if(e instanceof ApiError&&e.status===401)onExpired();else setReviewError('Review not confirmed. Contact or job eligibility may have changed; refresh evidence before retrying.');}}
  finally{if(!controller.signal.aborted)setBusy(null);mutation.current=null;}
 }
 return <><div className="card-actions">{link('/jobs','Back to discovery')}<button className="secondary-action" disabled={loading||!!busy} onClick={()=>setRevision(n=>n+1)}>Refresh evidence</button></div>
 {loading?<State title="Loading opportunity evidence…" loading/>:error||!job?<State title={error||'Job unavailable'} error action={<button onClick={()=>setRevision(n=>n+1)}>Retry</button>}/>:<div className="evidence-split">
  <Panel title={job.title} action={<Pill value={job.decision}/>}>
   <dl className="evidence-grid"><div><dt>Location</dt><dd>{job.region??'Unknown'} ({job.country??'Unknown country'})</dd></div><div><dt>Contract evidence</dt><dd>{job.contractEvidence}</dd></div><div><dt>Publication</dt><dd>{job.publishedAt?formatDate(job.publishedAt):'Unknown'} · {age(job.publishedAt,job.evaluatedAt)}</dd></div><div><dt>Evaluation time</dt><dd>{formatDate(job.evaluatedAt)}</dd></div></dl>
   <h3 className="section-title">Source and provenance</h3><p className="muted">{job.source} · {job.externalId}</p>
   {job.sourceUrl&&<p className="source-text">{safeSource(job.sourceUrl)?<a href={safeSource(job.sourceUrl)!} target="_blank" rel="noopener noreferrer">{job.sourceUrl}</a>:job.sourceUrl}</p>}
   {job.sourceMode==='DEMO'&&<p className="small">Synthetic fixture. Not a real LinkedIn listing.</p>}
   <h3 className="section-title">Description</h3><p className="evidence-copy">{job.description}</p>
   <h3 className="section-title">Decision evidence</h3>
   {job.reasons.length?<ul className="evidence-list">{job.reasons.map(r=><li key={r}><strong>{r.replaceAll('_',' ')}</strong><p className="small">{reasonLabels[r]??'Source classification reason'}</p></li>)}</ul>:<p className="small">No classification evidence yet; rediscovery is required.</p>}
   <p className="small">Classification is server-controlled. A rejected or uncertain job cannot be manually made eligible here.</p>
  </Panel>
  <Panel title="Application contacts" action={<Pill value={job.contactCaptureState}/>}>
   <p className="small">Only source-provided application contacts with explicit permission are captured. Approval applies to this exact job/contact association.</p>
   {reviewError&&<State title={reviewError} error/>}
   {!contacts.length?<State title="No permitted application contacts" description="No validated contact association is available for this job."/>:contacts.map(c=><article className="contact-evidence" key={c.associationId}><div className="section-head"><h3>{c.name}</h3><Pill value={c.effectiveState}/></div><p className="muted">{c.email}</p><p className="small">{c.role} · {c.permitted&&c.active?'Permitted source evidence':'Inactive or not permitted'}</p><p className="source-text">{c.sourceUrl}</p>{c.reviewReason&&<p className="small">Previous review: {c.reviewReason}</p>}
    {session.role!=='REVIEWER'&&<><label className="field">Review reason<textarea maxLength={250} value={reasons[c.associationId]??''} onChange={e=>setReasons(old=>({...old,[c.associationId]:e.target.value}))} disabled={!!busy}/></label><div className="card-actions"><button disabled={!!busy||!reasons[c.associationId]?.trim()||!canApprove(c,session.role)||job.decision!=='ELIGIBLE'} onClick={()=>void review(c,'APPROVED')}>Approve contact</button><button className="secondary-action" disabled={!!busy||!reasons[c.associationId]?.trim()||c.reviewState==='REJECTED'||c.suppressed} onClick={()=>void review(c,'REJECTED')}>Reject contact</button></div></>}
   </article>)}
   {link('/contacts','View contact workspace')}
  </Panel>
 </div>}</>;
}
