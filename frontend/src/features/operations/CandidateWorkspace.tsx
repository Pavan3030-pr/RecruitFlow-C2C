import {useEffect,useState} from 'react';
import type {ReactNode} from 'react';
import type {Session} from '../../lib/api/auth';
import {request,type Page} from '../../lib/api/client';
import {Panel,State,Pill,DataTable} from '../../components/WorkspaceComponents';
import type {Candidate} from '../outreach/model';
import {pagePath} from '../outreach/model';
import {formatDate} from '../dashboard/model';
import {writable,validText,type ConsentEvent} from './model';
import {useOperation} from './useOperation';
import ResumeWorkspace from './ResumeWorkspace';
type Props={session:Session;onExpired:()=>void;link:(target:string,label:string,primary?:boolean)=>ReactNode};
export default function CandidateWorkspace({session,onExpired,link}:Props){
 const op=useOperation(onExpired),canWrite=writable(session.role,session.workspaceMode);
 const [page,setPage]=useState<Page<Candidate>|null>(null),[cursor,setCursor]=useState<string|null>(null),[revision,setRevision]=useState(0),[loading,setLoading]=useState(true);
 const [selected,setSelected]=useState<Candidate|null>(null),[name,setName]=useState(''),[summary,setSummary]=useState(''),[ack,setAck]=useState(false),[reason,setReason]=useState(''),[removeAck,setRemoveAck]=useState(false),[events,setEvents]=useState<ConsentEvent[]>([]);
 function select(c:Candidate|null){setSelected(c);setName(c?.name??'');setSummary(c?.summary??'');setAck(false);setReason('');setRemoveAck(false);setEvents([])}
 function refresh(){setCursor(null);setRevision(x=>x+1)}
 useEffect(()=>{const c=new AbortController();let active=true;setLoading(true);request<Page<Candidate>>(pagePath('/api/v1/candidates',cursor),{signal:AbortSignal.any([c.signal,AbortSignal.timeout(12000)])}).then(p=>{if(active)setPage(p)}).catch(e=>{if(active)op.fail(e)}).finally(()=>{if(active)setLoading(false)});return()=>{active=false;c.abort()}},[cursor,revision,onExpired]);
 useEffect(()=>{if(!selected)return;const c=new AbortController();let active=true;request<ConsentEvent[]>('/api/v1/candidates/'+selected.id+'/consent-history',{signal:AbortSignal.any([c.signal,AbortSignal.timeout(12000)])}).then(e=>{if(active)setEvents(e)}).catch(e=>{if(active)op.fail(e)});return()=>{active=false;c.abort()}},[selected?.id,selected?.version,onExpired]);
 function save(){if(!canWrite||!validText(name,160)||!validText(summary,2000,true)||(!selected&&!ack))return;const current=selected;void op.run(async signal=>{
   const c=await request<Candidate>(current?'/api/v1/candidates/'+current.id:'/api/v1/candidates',{method:current?'PUT':'POST',body:current?{version:current.version,name,summary}:{name,summary,syntheticAcknowledged:ack},signal});
   select(c);op.setNotice(current?'Profile saved. Existing unsent approvals may need renewal.':'Synthetic profile created with consent revoked.');refresh()
 })}
 function consent(state:string){if(!canWrite||!selected||!validText(reason,250))return;const c=selected;void op.run(async signal=>{select(await request<Candidate>('/api/v1/candidates/'+c.id+'/consent',{method:'PUT',body:{version:c.version,state,reason},signal}));op.setNotice('Synthetic consent state recorded.');refresh()})}
 function remove(){if(!canWrite||!selected||!removeAck)return;const c=selected;void op.run(async signal=>{await request<void>('/api/v1/candidates/'+c.id+'?version='+c.version,{method:'DELETE',signal});select(null);op.setNotice('Active profile removed, resumes purged, simulated historical evidence retained.');refresh()})}
 function open(id:string){void op.run(async signal=>select(await request<Candidate>('/api/v1/candidates/'+id,{signal})))}
 return <>
 <div className="outreach-notice"><strong>SYNTHETIC CANDIDATES ONLY</strong><p>Do not enter real personal details or resumes. Consent changes invalidate unsent approvals; removing a profile retains simulated historical evidence.</p></div>
 {op.error&&<State title={op.error} error/>}{op.notice&&<p role="status" className="dashboard-note">{op.notice}</p>}
 <div className="operations-grid"><Panel title="Candidate profiles" action={<button className="secondary-action" disabled={op.busy||loading} onClick={refresh}>Refresh</button>}>
 {loading?<State title="Loading candidates…" loading/>:!page?.items.length?<State title="No active candidates"/>:<DataTable caption="Active candidate records" columns={['Name','Consent','Action']} rows={page.items.map(c=>({id:c.id,cells:[c.name,<Pill value={c.consentState}/>,<button className="secondary-action" disabled={op.busy} onClick={()=>open(c.id)}>Open</button>]}))}/>}
 <div className="card-actions"><button className="secondary-action" disabled={op.busy||loading||!page?.nextCursor} onClick={()=>setCursor(page?.nextCursor??null)}>Next page</button>{canWrite&&<button disabled={op.busy} onClick={()=>select(null)}>New synthetic candidate</button>}</div>
 </Panel><Panel title={selected?'Candidate profile':'Create candidate'} action={selected?<Pill value={selected.consentState}/>:undefined}>
 <form className="operations-form" onSubmit={e=>{e.preventDefault();save()}}>
 <label className="field">Display name<input maxLength={160} value={name} disabled={!canWrite||op.busy} onChange={e=>setName(e.target.value)}/></label>
 <label className="field">Profile summary<textarea maxLength={2000} value={summary} disabled={!canWrite||op.busy} onChange={e=>setSummary(e.target.value)}/></label>
 {!selected&&canWrite&&<label className="check-field"><input type="checkbox" checked={ack} onChange={e=>setAck(e.target.checked)}/>This is entirely synthetic assessment data.</label>}
 {canWrite&&<button disabled={op.busy||!validText(name,160)||!validText(summary,2000,true)||(!selected&&!ack)}>{selected?'Save profile':'Create profile'}</button>}
 </form>
 {selected&&<><p className="small">Version {selected.version} · {selected.synthetic?'Synthetic':'Non-synthetic record'}</p>
 {canWrite&&<><label className="field">Consent decision reason<input maxLength={250} value={reason} disabled={op.busy} onChange={e=>setReason(e.target.value)}/></label><div className="card-actions"><button disabled={op.busy||!validText(reason,250)||selected.consentState==='GRANTED'} onClick={()=>consent('GRANTED')}>Grant simulated consent</button><button className="secondary-action" disabled={op.busy||!validText(reason,250)||selected.consentState==='REVOKED'} onClick={()=>consent('REVOKED')}>Withdraw consent</button></div>
 <label className="check-field"><input type="checkbox" checked={removeAck} disabled={op.busy} onChange={e=>setRemoveAck(e.target.checked)}/>Remove active profile and all stored resumes; preserve simulated historical records.</label><button className="danger-action" disabled={op.busy||!removeAck} onClick={remove}>Remove candidate</button></>}
 </>}
 </Panel></div>
 {selected&&<><Panel title="Consent history">{events.length?<DataTable caption="Recorded consent events" columns={['Event','Reason','Version','Time']} rows={events.map(e=>({id:e.id,cells:[e.event,e.reason,e.candidateVersion,formatDate(e.occurredAt)]}))}/>:<p className="small">No consent events loaded.</p>}</Panel>
 {selected.consentState==='GRANTED'&&selected.synthetic?<ResumeWorkspace key={selected.id+':'+selected.version} candidate={selected} canWrite={canWrite} canUseAi={session.workspaceMode==='AUTHORIZED_TEST'&&session.role==='OWNER'} onExpired={onExpired} link={link}/>:<State title="Resume access blocked" description="Current synthetic consent is required."/>}</>}
 </>;
}
