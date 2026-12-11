import {useEffect,useRef,useState} from 'react';
import type {ReactNode} from 'react';
import type {Session} from '../../lib/api/auth';
import {ApiError,request,type Page} from '../../lib/api/client';
import {Panel,State,Pill,DataTable} from '../../components/WorkspaceComponents';
import {canApprove,safeSource,type Contact} from '../discovery/model';
import {states,contactsPath,canSuppress,canReject,isOutreachReady,type EffectiveState} from './model';
type Props={session:Session;onExpired:()=>void;link:(target:string,label:string,primary?:boolean)=>ReactNode};
export default function ContactsWorkspace({session,onExpired,link}:Props){
 const [keyword,setKeyword]=useState(''),[state,setState]=useState<EffectiveState>(''),[applied,setApplied]=useState({keyword:'',state:'' as EffectiveState});
 const [cursor,setCursor]=useState<string|null>(null),[history,setHistory]=useState<(string|null)[]>([]),[page,setPage]=useState<Page<Contact>|null>(null),[revision,setRevision]=useState(0);
 const [selected,setSelected]=useState<string|null>(null),[reason,setReason]=useState(''),[suppressReason,setSuppressReason]=useState(''),[confirm,setConfirm]=useState(false),[confirmed,setConfirmed]=useState(false);
 const [loading,setLoading]=useState(true),[busy,setBusy]=useState(false),[error,setError]=useState(''),[mutationError,setMutationError]=useState(''),[notice,setNotice]=useState('');
 const mutation=useRef<AbortController|null>(null),detailHeading=useRef<HTMLHeadingElement>(null);
 const items=page?.items??[],contact=items.find(c=>c.associationId===selected);
 useEffect(()=>()=>mutation.current?.abort(),[]);
 useEffect(()=>{
  let active=true;const c=new AbortController();const t=window.setTimeout(()=>c.abort(),12000);
  setLoading(true);setError('');setPage(null);
  request<Page<Contact>>(contactsPath(applied.keyword,applied.state,cursor),{signal:c.signal}).then(p=>{if(active){if(!Array.isArray(p.items))throw Error('Invalid response');setPage(p);setSelected(old=>p.items.some(x=>x.associationId===old)?old:null)}}).catch(e=>{if(active){if(e instanceof ApiError&&e.status===401)onExpired();else setError(e instanceof ApiError?e.message:'Unable to load contacts.')}}).finally(()=>{window.clearTimeout(t);if(active)setLoading(false)});
  return()=>{active=false;c.abort();window.clearTimeout(t)};
 },[applied,cursor,revision,onExpired]);
 function clearSelection(){setSelected(null);setReason('');setSuppressReason('');setConfirm(false);setConfirmed(false);setMutationError('')}
 function apply(k:string,s:EffectiveState){clearSelection();setKeyword(k);setState(s);setApplied({keyword:k,state:s});setCursor(null);setHistory([])}
 function choose(c:Contact){clearSelection();setSelected(c.associationId);setNotice('')}
 useEffect(()=>{if(selected&&contact)detailHeading.current?.focus({preventScroll:true})},[selected]);
 async function mutate(action:'APPROVED'|'REJECTED'|'SUPPRESS'){
  if(!contact||mutation.current)return;
  const c=contact;
  if(action==='APPROVED'&&!canApprove(c,session.role)||action==='REJECTED'&&!canReject(c,session.role)||action==='SUPPRESS'&&(!canSuppress(c,session.role)||!confirm||!confirmed))return;
  const note=(action==='SUPPRESS'?suppressReason:reason).trim();if(!note)return;
  const controller=new AbortController();mutation.current=controller;setBusy(true);setMutationError('');setNotice('');
  try{
   const signal=AbortSignal.any([controller.signal,AbortSignal.timeout(12000)]);
   if(action==='SUPPRESS')await request<void>('/api/v1/suppressions/'+c.contactId,{method:'PUT',body:{reason:note},signal});
   else await request<Contact>('/api/v1/jobs/'+c.jobId+'/contacts/'+c.contactId+'/review',{method:'POST',body:{state:action,version:c.version,reason:note},signal});
   if(!controller.signal.aborted){setNotice(action==='SUPPRESS'?'Contact suppressed across this workspace.':'Contact review recorded.');clearSelection();setCursor(null);setHistory([]);setRevision(n=>n+1);}
  }catch(e){if(!controller.signal.aborted){if(e instanceof ApiError&&e.status===401)onExpired();else setMutationError(e instanceof ApiError&&e.status===409?'Evidence changed. Refresh before reviewing again.':'Action not confirmed. Refresh current records before retrying.');}}
  finally{if(!controller.signal.aborted)setBusy(false);mutation.current=null;}
 }
 return <>
 <Panel title="Contact review queue" action={<button className="secondary-action" disabled={loading||busy} onClick={()=>{clearSelection();setRevision(n=>n+1)}}>Refresh</button>}>
  <p className="muted">Approved contacts must be linked to a currently eligible opportunity. Suppression always wins.</p>
  <form className="filter-grid" onSubmit={e=>{e.preventDefault();apply(keyword,state)}}>
   <label className="field">Find contacts<input value={keyword} maxLength={120} onChange={e=>setKeyword(e.target.value)} placeholder="Name, application email or job" disabled={busy}/></label>
   <label className="field">Current status<select aria-label="Current status" value={state} onChange={e=>setState(e.target.value as EffectiveState)} disabled={busy}>{states.map(s=><option key={s} value={s}>{s||'All statuses'}</option>)}</select></label>
   <div className="card-actions"><button disabled={loading||busy}>Apply filters</button><button type="button" className="secondary-action" disabled={busy} onClick={()=>apply('','')}>Reset</button></div>
  </form>
  <div className="contact-toolbar"><button className="secondary-action" disabled={busy} onClick={()=>apply('','PENDING')}>Pending review</button><button className="secondary-action" disabled={busy} onClick={()=>apply('','APPROVED')}>Approved contacts</button><button className="secondary-action" disabled={busy} onClick={()=>apply('','SUPPRESSED')}>View suppression</button></div>
  {session.role==='REVIEWER'&&<p className="small">Reviewer access is read-only.</p>}
  {notice&&<p role="status" className="dashboard-note">{notice}</p>}
  {loading?<State title="Loading application contacts…" loading/>:error?<State title={error} error action={<button onClick={()=>setRevision(n=>n+1)}>Retry</button>}/>:items.length===0?<State title="No matching contacts" description="Discover jobs or change the current filters." action={link('/jobs','View job discovery')}/>:<>
   <p className="small">Showing {items.length} job/contact associations. One mailbox may be linked to multiple jobs.</p>
   <div className="contact-table"><DataTable caption="Source-linked application contacts" columns={['Contact','Application email','Source job','Current status','Action']} rows={items.map(c=>({id:c.associationId,cells:[c.name,c.email,c.jobTitle,<Pill value={c.effectiveState}/>,<button aria-label={'Review '+c.name+' for '+c.jobTitle} className="secondary-action" disabled={busy} onClick={()=>choose(c)}>Review</button>]}))}/></div>
   <div className="contact-cards">{items.map(c=><article className="job-card" key={c.associationId}><div className="section-head"><strong>{c.name}</strong><Pill value={c.effectiveState}/></div><p className="source-text">{c.email}</p><p className="muted">{c.jobTitle}</p><button className="secondary-action" disabled={busy} onClick={()=>choose(c)}>Review contact</button></article>)}</div>
  </>}
  <div className="pagination"><p className="small">Page {history.length+1}</p><div className="card-actions"><button className="secondary-action" disabled={loading||busy||history.length===0} onClick={()=>{clearSelection();setCursor(history.at(-1)??null);setHistory(old=>old.slice(0,-1))}}>Previous</button><button className="secondary-action" disabled={loading||busy||!page?.nextCursor} onClick={()=>{if(page?.nextCursor){clearSelection();setHistory(old=>[...old,cursor]);setCursor(page.nextCursor)}}}>Next page</button></div></div>
 </Panel>
 {contact&&!loading&&<Panel title="Contact evidence" action={<button className="secondary-action" disabled={busy} onClick={clearSelection}>Close review</button>}>
  <div className="contact-selection"><div className="section-head"><h3 ref={detailHeading} tabIndex={-1} className="section-title">{contact.name}</h3><Pill value={contact.effectiveState}/></div>
   <div className="contact-detail-grid"><div><dl><dt>Application email</dt><dd>{contact.email}</dd><dt>Role</dt><dd>{contact.role}</dd><dt>Source job</dt><dd>{contact.jobTitle}</dd><dt>Source provenance</dt><dd>{safeSource(contact.sourceUrl)?<a className="table-link" href={safeSource(contact.sourceUrl)!} target="_blank" rel="noopener noreferrer">{contact.sourceUrl}</a>:contact.sourceUrl}</dd></dl>{link('/jobs/'+contact.jobId,'Inspect source job')}</div>
   <div><dl><dt>Stored review</dt><dd><Pill value={contact.reviewState}/></dd><dt>Source permission</dt><dd>{contact.active&&contact.permitted?'Active and permitted':'Inactive or not permitted'}</dd><dt>Review reason</dt><dd>{contact.reviewReason??'Not recorded'}</dd><dt>Suppression</dt><dd>{contact.suppressed?contact.suppressionReason??'Suppressed':'Not suppressed'}</dd></dl></div></div>
   {mutationError&&<State title={mutationError} error/>}
   {isOutreachReady(contact)&&<div className="dashboard-note"><p><strong>Eligible for simulated outreach preparation</strong></p><p className="small">Contact approval is not message approval. Candidate consent, exact draft approval and final eligibility checks remain mandatory. Choose this contact and its source job in the outreach composer.</p>{link('/outreach','Prepare outreach')}</div>}
   {session.role!=='REVIEWER'&&!contact.suppressed&&<>
    <label className="field">Review reason<textarea value={reason} maxLength={250} disabled={busy||confirm} onChange={e=>setReason(e.target.value)}/></label>
    <div className="card-actions"><button disabled={busy||confirm||!reason.trim()||!canApprove(contact,session.role)} onClick={()=>void mutate('APPROVED')}>Approve contact</button><button className="secondary-action" disabled={busy||confirm||!reason.trim()||!canReject(contact,session.role)} onClick={()=>void mutate('REJECTED')}>Reject contact</button>{canSuppress(contact,session.role)&&!confirm&&<button className="secondary-action" disabled={busy} onClick={()=>setConfirm(true)}>Suppress mailbox</button>}</div>
    {confirm&&<div className="contact-confirm"><h3 className="section-title">Confirm workspace-wide suppression</h3><p>All job associations for this mailbox will be blocked, including previously approved contacts. This cannot be undone from the application.</p><label className="field">Suppression reason<input value={suppressReason} maxLength={250} disabled={busy} onChange={e=>setSuppressReason(e.target.value)}/></label><label className="check-field"><input type="checkbox" checked={confirmed} disabled={busy} onChange={e=>setConfirmed(e.target.checked)}/>I understand this blocks future outreach to this mailbox.</label><div className="card-actions"><button className="danger-action" disabled={busy||!confirmed||!suppressReason.trim()} onClick={()=>void mutate('SUPPRESS')}>Confirm suppression</button><button className="secondary-action" disabled={busy} onClick={()=>{setConfirm(false);setConfirmed(false);setSuppressReason('')}}>Cancel</button></div></div>}
   </>}
  </div>
 </Panel>}
 </>;
}
