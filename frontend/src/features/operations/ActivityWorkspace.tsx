import {useEffect,useState} from 'react';
import type {ReactNode} from 'react';
import {request,type Page} from '../../lib/api/client';
import {Panel,State,Pill,DataTable} from '../../components/WorkspaceComponents';
import {formatDate} from '../dashboard/model';
import {auditPath,type AuditEvent} from './model';
import {useOperation} from './useOperation';
export default function ActivityWorkspace({onExpired,link}:{onExpired:()=>void;link:(target:string,label:string,primary?:boolean)=>ReactNode}){
 const op=useOperation(onExpired),[category,setCategory]=useState(''),[cursor,setCursor]=useState<string|null>(null),[history,setHistory]=useState<(string|null)[]>([]),[page,setPage]=useState<Page<AuditEvent>|null>(null),[loading,setLoading]=useState(true),[revision,setRevision]=useState(0);
 useEffect(()=>{let active=true;const c=new AbortController();setLoading(true);setPage(null);op.setError('');request<Page<AuditEvent>>(auditPath(category,cursor),{signal:AbortSignal.any([c.signal,AbortSignal.timeout(12000)])}).then(p=>{if(active)setPage(p)}).catch(e=>{if(active)op.fail(e)}).finally(()=>{if(active)setLoading(false)});return()=>{active=false;c.abort()}},[category,cursor,revision,onExpired]);
 return <><Panel title="Recorded operational activity" action={<button className="secondary-action" disabled={loading} onClick={()=>setRevision(n=>n+1)}>Refresh</button>}><p className="small">Read-only projection of persisted discovery, consent, suppression, approval, template, simulated submission and conversation records. No message body, credentials or free-text reasons. Not a complete immutable security audit.</p><label className="field">Activity category<select value={category} onChange={e=>{setCategory(e.target.value);setCursor(null);setHistory([])}}>{['','DISCOVERY','CONSENT','CONTACT','APPROVAL','OUTREACH','CONVERSATION','TEMPLATE'].map(c=><option key={c} value={c}>{c||'All activity'}</option>)}</select></label>
 {loading?<State title="Loading activity…" loading/>:op.error?<State title={op.error} error/>:!page?.items.length?<State title="No matching recorded events"/>:<DataTable caption="Workspace activity, latest first" columns={['Category','Event','Reference','Time']} rows={page.items.map(e=>({id:e.id,cells:[<Pill value={e.category}/>,e.action.replaceAll('_',' '),<span className="audit-ref">{e.referenceId}</span>,formatDate(e.occurredAt)]}))}/>}
 <div className="pagination"><p className="small">Page {history.length+1}</p><div className="card-actions"><button className="secondary-action" disabled={loading||!history.length} onClick={()=>{setCursor(history.at(-1)??null);setHistory(x=>x.slice(0,-1))}}>Previous</button><button className="secondary-action" disabled={loading||!page?.nextCursor} onClick={()=>{if(page?.nextCursor){setHistory(x=>[...x,cursor]);setCursor(page.nextCursor)}}}>Next</button></div></div>
 <div className="card-actions">{link('/overview','View analytics')}{link('/settings','Integration settings')}</div></Panel></>;
}
