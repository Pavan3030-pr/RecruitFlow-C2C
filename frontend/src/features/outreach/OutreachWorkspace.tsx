import {useEffect,useRef,useState} from 'react';
import type {ReactNode} from 'react';
import type {Session} from '../../lib/api/auth';
import {ApiError,request,type Page} from '../../lib/api/client';
import {Panel,State,Pill,DataTable} from '../../components/WorkspaceComponents';
import type {Contact} from '../discovery/model';
import {isOutreachReady} from '../contacts/model';
import {formatDate} from '../dashboard/model';
import {confirmation,submitKey,dirty,canSubmit,validMessage,eligibleCandidate,pagePath,type Template,type Candidate,type Draft,type DraftSummary,type Attempt,type Thread} from './model';
type Props={session:Session;onExpired:()=>void;link:(target:string,label:string,primary?:boolean)=>ReactNode};
export default function OutreachWorkspace({session,onExpired,link}:Props){
 const canWrite=session.workspaceMode==='DEMO'&&['OWNER','OPERATOR'].includes(session.role);
 const [contacts,setContacts]=useState<Contact[]>([]),[candidates,setCandidates]=useState<Candidate[]>([]),[templates,setTemplates]=useState<Template[]>([]);
 const [contactCursor,setContactCursor]=useState<string|null>(null),[candidateCursor,setCandidateCursor]=useState<string|null>(null);
 const [contactId,setContactId]=useState(''),[candidateId,setCandidateId]=useState(''),[templateId,setTemplateId]=useState('');
 const [batchIds,setBatchIds]=useState<string[]>([]);
 const [drafts,setDrafts]=useState<Page<DraftSummary>|null>(null),[attempts,setAttempts]=useState<Page<Attempt>|null>(null),[dc,setDc]=useState<string|null>(null),[ac,setAc]=useState<string|null>(null);
 const [draft,setDraft]=useState<Draft|null>(null),[subject,setSubject]=useState(''),[body,setBody]=useState(''),[approveAck,setApproveAck]=useState(false),[sendAck,setSendAck]=useState(false);
 const [attempt,setAttempt]=useState<Attempt|null>(null),[thread,setThread]=useState<Thread|null>(null),[eventAck,setEventAck]=useState(false);
 const [loading,setLoading]=useState(true),[busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState(''),[revision,setRevision]=useState(0);
 const mutation=useRef<AbortController|null>(null),eventKeys=useRef<Record<string,string>>({});
 const changed=draft?dirty(draft,subject,body):false;
 function fail(e:unknown){if(e instanceof ApiError&&e.status===401)onExpired();else setError(e instanceof ApiError&&e.status===409?'Conflict or duplicate: refresh the saved draft and history before continuing.':e instanceof ApiError&&e.status===422?'Current eligibility, consent, suppression or follow-up requirements are not satisfied.':'Request not confirmed. Refresh stored records before retrying.')}
 function showDraft(d:Draft){setDraft(d);setSubject(d.subject);setBody(d.body);setApproveAck(false);setSendAck(false)}
 function editField(setter:(s:string)=>void,value:string){setter(value);setApproveAck(false);setSendAck(false)}
 useEffect(()=>()=>mutation.current?.abort(),[]);
 useEffect(()=>{
  let active=true;const c=new AbortController();const signal=AbortSignal.any([c.signal,AbortSignal.timeout(15000)]);setLoading(true);setError('');
  Promise.all([request<Page<Contact>>('/api/v1/contacts?effectiveState=APPROVED&limit=100',{signal}),request<Page<Candidate>>('/api/v1/candidates?consentState=GRANTED&limit=100',{signal}),request<Template[]>('/api/v1/templates',{signal}),request<Page<DraftSummary>>(pagePath('/api/v1/drafts',dc),{signal}),request<Page<Attempt>>(pagePath('/api/v1/outreach/attempts',ac),{signal})]).then(([co,ca,t,d,a])=>{
   if(!active)return;setContacts(co.items.filter(isOutreachReady));setCandidates(ca.items.filter(eligibleCandidate));setTemplates(t.filter(x=>x.demo));setContactCursor(co.nextCursor);setCandidateCursor(ca.nextCursor);setDrafts(d);setAttempts(a);
  }).catch(e=>{if(active)fail(e)}).finally(()=>{if(active)setLoading(false)});
  return()=>{active=false;c.abort()};
 },[revision,dc,ac,onExpired]);
 async function perform(work:(signal:AbortSignal)=>Promise<void>){
  if(mutation.current)return;
  const c=new AbortController();mutation.current=c;setBusy(true);setError('');setNotice('');
  try{await work(AbortSignal.any([c.signal,AbortSignal.timeout(15000)]))}
  catch(e){if(!c.signal.aborted)fail(e)}
  finally{if(!c.signal.aborted)setBusy(false);mutation.current=null}
 }
 function refreshLists(){setDc(null);setAc(null);setRevision(x=>x+1)}
 function loadDraft(id:string){if(changed&&!window.confirm('Discard unsaved changes to this draft?'))return;void perform(async signal=>{showDraft(await request<Draft>('/api/v1/drafts/'+id,{signal}));setNotice('Saved revision loaded. Current evidence is rechecked on approval and submission.')})}
 function create(){if(!canWrite||changed&&!window.confirm('Discard unsaved changes to the current draft?'))return;const c=contacts.find(x=>x.associationId===contactId);if(!c||!candidates.some(x=>x.id===candidateId)||!templates.some(x=>x.id===templateId))return;
  void perform(async signal=>{showDraft(await request<Draft>('/api/v1/drafts',{method:'POST',body:{jobId:c.jobId,contactId:c.contactId,candidateId,templateId},signal}));setNotice('Draft created. Review the exact message before approval.');refreshLists()})
 }
 function batch(){
  const c=contacts.find(x=>x.associationId===contactId);if(!canWrite||!c||!templateId||!batchIds.length||batchIds.length>10||changed&&!window.confirm('Discard unsaved changes?'))return;
  void perform(async signal=>{const result=await request<Draft[]>('/api/v1/drafts/batch',{method:'POST',body:{jobId:c.jobId,contactId:c.contactId,candidateIds:batchIds,templateId},signal});if(result.length)showDraft(result[0]);setNotice(result.length+' synthetic drafts prepared or reused. Review every draft individually; nothing sent.');setBatchIds([]);refreshLists()});
 }
 function save(){if(!draft||!canWrite||!validMessage(subject,body))return;const d=draft;void perform(async signal=>{showDraft(await request<Draft>('/api/v1/drafts/'+d.id,{method:'PUT',body:{...confirmation(d),subject,body},signal}));setNotice('New revision saved. Prior approval is no longer valid.');refreshLists()})}
 function approve(){if(!draft||!canWrite||changed||!approveAck||draft.state!=='DRAFT')return;const d=draft;void perform(async signal=>{showDraft(await request<Draft>('/api/v1/drafts/'+d.id+'/approve',{method:'POST',body:confirmation(d),signal}));setNotice('Exact saved revision approved. Nothing has been sent.');refreshLists()})}
 async function loadThread(a:Attempt,signal:AbortSignal){setAttempt(a);setThread(null);setEventAck(false);setThread(await request<Thread>('/api/v1/outreach/attempts/'+a.id+'/conversation',{signal}))}
 function send(){if(!draft||!canSubmit(draft,subject,body,sendAck,canWrite))return;const d=draft;void perform(async signal=>{
  const a=await request<Attempt>('/api/v1/drafts/'+d.id+'/send',{method:'POST',body:confirmation(d),idempotencyKey:submitKey(d),signal});
  setNotice(a.state==='SIMULATED'?'Local simulation recorded. No email was sent.':'Attempt recorded: '+a.state);
  setSendAck(false);refreshLists();showDraft(await request<Draft>('/api/v1/drafts/'+d.id,{signal}));await loadThread(a,signal)
 })}
 function recordEvent(type:'REPLIED'|'OPT_OUT'){if(!attempt||!canWrite||!eventAck||!thread)return;const a=attempt;const k=a.id+'-'+type;eventKeys.current[k]??=crypto.randomUUID();void perform(async signal=>{
  setThread(await request<Thread>('/api/v1/outreach/attempts/'+a.id+'/events',{method:'POST',body:{type},idempotencyKey:eventKeys.current[k],signal}));
  setEventAck(false);setNotice(type==='OPT_OUT'?'Synthetic opt-out recorded; mailbox suppressed.':'Synthetic reply recorded; follow-up blocked.');
  if(draft)showDraft(await request<Draft>('/api/v1/drafts/'+draft.id,{signal}));refreshLists()
 })}
 function followup(){if(!attempt||!thread||!canWrite||attempt.kind!=='INITIAL'||!['DUE_FOR_REVIEW','FOLLOW_UP_DRAFT'].includes(thread.state))return;if(changed&&!window.confirm('Discard unsaved changes?'))return;const a=attempt;void perform(async signal=>{showDraft(await request<Draft>('/api/v1/drafts/'+a.draftId+'/follow-up',{method:'POST',signal}));setNotice('Synthetic follow-up draft loaded; explicit approval is required.');await loadThread(a,signal);refreshLists()})}
 return <>
 <div className="outreach-notice"><strong>LOCAL OUTBOX · SIMULATION ONLY</strong><p>No actual Gmail message is sent. All recipients are synthetic and all actions require explicit review.</p></div>
 {error&&<State title={error} error action={<button className="secondary-action" disabled={busy} onClick={refreshLists}>Refresh records</button>}/>}
 {notice&&<p role="status" className="dashboard-note">{notice}</p>}
 <Panel title="Prepare outreach" action={<button className="secondary-action" disabled={busy||loading} onClick={refreshLists}>Refresh evidence</button>}>
 {loading?<State title="Loading approved contacts and candidates…" loading/>:!canWrite?<State title="Read-only workspace" description="Demo operator or owner access is required to prepare or simulate messages."/>:<>
 <form className="outreach-form" onSubmit={e=>{e.preventDefault();create()}}>
 <label className="field">Approved job / contact<select aria-label="Approved job / contact" required value={contactId} disabled={busy} onChange={e=>setContactId(e.target.value)}><option value="">Choose association</option>{contacts.map(c=><option key={c.associationId} value={c.associationId}>{c.jobTitle} · {c.name} · {c.sourceUrl.split('/').at(-1)}</option>)}</select></label>
 <label className="field">Consenting candidate<select aria-label="Consenting candidate" required value={candidateId} disabled={busy} onChange={e=>setCandidateId(e.target.value)}><option value="">Choose candidate</option>{candidates.map(c=><option key={c.id} value={c.id}>{c.name}</option>)}</select></label>
 <label className="field">Versioned demo template<select aria-label="Versioned demo template" required value={templateId} disabled={busy} onChange={e=>setTemplateId(e.target.value)}><option value="">Choose template</option>{templates.map(t=><option key={t.id} value={t.id}>{t.name} · v{t.revision}</option>)}</select></label>
 <button type="submit" disabled={busy||!contactId||!candidateId||!templateId}>Generate draft</button>
 </form>
 <details><summary>Prepare multiple candidate drafts (simulation only)</summary><div className="operations-form"><p className="small">Choose up to ten consenting synthetic candidates for the selected contact and template. No batch sending.</p>{candidates.map(c=><label className="check-field" key={c.id}><input type="checkbox" checked={batchIds.includes(c.id)} disabled={busy||(!batchIds.includes(c.id)&&batchIds.length>=10)} onChange={e=>setBatchIds(old=>e.target.checked?[...old,c.id]:old.filter(id=>id!==c.id))}/>{c.name}</label>)}<button type="button" disabled={busy||!contactId||!templateId||!batchIds.length} onClick={batch}>Prepare selected candidate drafts</button></div></details>
 {!contacts.length&&<p className="small">No currently approved contacts. {link('/contacts','Review contacts')}</p>}
 {!candidates.length&&<p className="small">No consenting synthetic candidates. {link('/candidates','View candidates')}</p>}
 {contactCursor&&<button className="secondary-action" disabled={busy} onClick={()=>void perform(async signal=>{const p=await request<Page<Contact>>('/api/v1/contacts?effectiveState=APPROVED&limit=100&cursor='+encodeURIComponent(contactCursor),{signal});setContacts(old=>[...old,...p.items.filter(isOutreachReady)]);setContactCursor(p.nextCursor)})}>Load more approved contacts</button>}
 {candidateCursor&&<button className="secondary-action" disabled={busy} onClick={()=>void perform(async signal=>{const p=await request<Page<Candidate>>('/api/v1/candidates?consentState=GRANTED&limit=100&cursor='+encodeURIComponent(candidateCursor),{signal});setCandidates(old=>[...old,...p.items.filter(eligibleCandidate)]);setCandidateCursor(p.nextCursor)})}>Load more candidates</button>}
 </>}
 </Panel>
 {draft&&<div className="outreach-editor">
 <Panel title="Message draft" action={<Pill value={changed?'UNSAVED':draft.state}/>}>
 <p className="small">{draft.kind} · Revision {draft.revision} · Candidate: {draft.candidateName}</p>
 <div className="field">Recipient (source-bound)<div className="readonly-value">{draft.recipient}</div></div>
 <label className="field">Subject<input value={subject} maxLength={250} disabled={busy||!canWrite||draft.state==='SUBMITTED'} onChange={e=>editField(setSubject,e.target.value)}/></label>
 <label className="field message-field">Message preview<textarea value={body} maxLength={12000} disabled={busy||!canWrite||draft.state==='SUBMITTED'} onChange={e=>editField(setBody,e.target.value)}/></label>
 <p className="small">{body.length.toLocaleString()} / 12,000 characters</p>
 <div className="card-actions"><button className="secondary-action" disabled={busy||!canWrite||draft.state==='SUBMITTED'||!validMessage(subject,body)} onClick={save}>{changed?'Save revision':'Revalidate as new revision'}</button><button className="secondary-action" disabled={busy} onClick={()=>loadDraft(draft.id)}>Reload saved draft</button>{link('/jobs/'+draft.jobId,'Inspect source job')}</div>
 </Panel>
 <Panel title="Approval checklist">
 <ul className="approval-list">{['Job and contact eligibility','Candidate consent and profile version','Template and exact content hash','Suppression and duplicate checks'].map(x=><li key={x}><span aria-hidden="true">•</span><span>{x} — checked by server on approval / submission</span></li>)}</ul>
 <p className="small">Stored revision hash</p><p className="hash-value">{draft.contentHash}</p>
 {changed&&<p className="auth-error" role="status">Unsaved changes. Save and approve the new revision before simulation.</p>}
 {draft.state==='DRAFT'&&<><label className="check-field"><input type="checkbox" checked={approveAck} disabled={busy||changed||!canWrite} onChange={e=>setApproveAck(e.target.checked)}/>I reviewed the exact saved recipient, subject and body.</label><button disabled={busy||changed||!approveAck||!canWrite} onClick={approve}>Approve revision</button></>}
 {draft.state==='APPROVED'&&<><p><strong>Revision {draft.revision} approved</strong></p><label className="check-field"><input type="checkbox" checked={sendAck} disabled={busy||changed||!canWrite} onChange={e=>setSendAck(e.target.checked)}/>I authorize this local simulation only.</label><button disabled={busy||!canSubmit(draft,subject,body,sendAck,canWrite)} onClick={send}>Simulate send</button></>}
 {draft.state==='SUBMITTED'&&<p role="status">Recorded in the local outbox. No real email delivery.</p>}
 <div className="outreach-notice"><strong>LOCAL OUTBOX</strong><p>Simulated submission only. Approval does not send email. Editing invalidates approval.</p></div>
 </Panel>
 </div>}
 <Panel title="Saved drafts" action={<button className="secondary-action" disabled={busy||loading} onClick={()=>{setDc(null);setRevision(x=>x+1)}}>First page / refresh</button>}>
 {!drafts?.items.length?<State title={loading?'Loading drafts…':'No drafts recorded'} loading={loading}/>:<DataTable caption="Saved draft revisions" columns={['Subject','Recipient','Revision','State','Action']} rows={drafts.items.map(d=>({id:d.id,cells:[d.subject,d.recipient,d.revision,<Pill value={d.state}/>,<button className="secondary-action" disabled={busy} onClick={()=>loadDraft(d.id)}>Open</button>]}))}/>}
 <button className="secondary-action" disabled={busy||loading||!drafts?.nextCursor} onClick={()=>setDc(drafts?.nextCursor??null)}>Next drafts page</button>
 </Panel>
 <Panel title="Simulated submission history" action={<button className="secondary-action" disabled={busy||loading} onClick={()=>{setAc(null);setRevision(x=>x+1)}}>First page / refresh</button>}>
 {!attempts?.items.length?<State title={loading?'Loading attempts…':'No simulations recorded'} loading={loading}/>:<DataTable caption="Local outbox attempts" columns={['Kind','Revision','State','Recorded','Conversation']} rows={attempts.items.map(a=>({id:a.id,cells:[a.kind,a.revision,<Pill value={a.state}/>,formatDate(a.createdAt),<button className="secondary-action" disabled={busy} onClick={()=>void perform(signal=>loadThread(a,signal))}>View conversation</button>]}))}/>}
 <button className="secondary-action" disabled={busy||loading||!attempts?.nextCursor} onClick={()=>setAc(attempts?.nextCursor??null)}>Next attempts page</button>
 </Panel>
 {attempt&&<Panel title="Synthetic conversation" action={<button className="secondary-action" disabled={busy} onClick={()=>void perform(signal=>loadThread(attempt,signal))}>Refresh conversation</button>}>
 {thread?<><div className="section-head"><p>Root attempt: {thread.rootAttemptId}</p><Pill value={thread.state}/></div><p className="small">Follow-up review due: {formatDate(thread.followupDueAt)} · Demo interval only</p>
 {thread.events.length?<DataTable caption="Recorded synthetic events" columns={['Event','Observed at']} rows={thread.events.map(e=>({id:e.id,cells:[e.type,formatDate(e.occurredAt)]}))}/>:<p className="small">No synthetic replies recorded.</p>}
 {canWrite&&<><label className="check-field"><input type="checkbox" checked={eventAck} disabled={busy} onChange={e=>setEventAck(e.target.checked)}/>I understand these are simulated events; an opt-out suppresses the mailbox across the workspace.</label><div className="card-actions"><button className="secondary-action" disabled={busy||!eventAck||thread.state==='SUPPRESSED'||thread.events.some(e=>e.type==='REPLIED')} onClick={()=>recordEvent('REPLIED')}>Record simulated reply</button><button className="danger-action" disabled={busy||!eventAck||thread.state==='SUPPRESSED'} onClick={()=>recordEvent('OPT_OUT')}>Record simulated opt-out</button><button disabled={busy||attempt.kind!=='INITIAL'||!['DUE_FOR_REVIEW','FOLLOW_UP_DRAFT'].includes(thread.state)} onClick={followup}>Prepare follow-up</button></div></>}
 </>:<State title={busy?'Loading conversation…':'Conversation unavailable'} loading={busy}/>}
 </Panel>}
 </>;
}
