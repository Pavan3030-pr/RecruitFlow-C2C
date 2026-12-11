import {useEffect,useState} from 'react';
import type {Session} from '../../lib/api/auth';
import {request} from '../../lib/api/client';
import {Panel,State,DataTable} from '../../components/WorkspaceComponents';
import type {Template} from '../outreach/model';
import {canManageTemplates,validText} from './model';
import {useOperation} from './useOperation';
export default function TemplateWorkspace({session,onExpired}:{session:Session;onExpired:()=>void}){
 const op=useOperation(onExpired),canWrite=canManageTemplates(session.role,session.workspaceMode);
 const [items,setItems]=useState<Template[]>([]),[selected,setSelected]=useState<Template|null>(null),[name,setName]=useState(''),[subject,setSubject]=useState(''),[body,setBody]=useState(''),[revision,setRevision]=useState(0),[loading,setLoading]=useState(true);
 function choose(t:Template|null){setSelected(t);setName(t?.name??'');setSubject(t?.subject??'');setBody(t?.body??'')}
 useEffect(()=>{let active=true;const c=new AbortController();setLoading(true);request<Template[]>('/api/v1/templates',{signal:AbortSignal.any([c.signal,AbortSignal.timeout(12000)])}).then(t=>{if(active)setItems(t)}).catch(e=>{if(active)op.fail(e)}).finally(()=>{if(active)setLoading(false)});return()=>{active=false;c.abort()}},[revision,onExpired]);
 function save(){if(!canWrite||!validText(name,120)||!validText(subject,250)||!validText(body,12000,true))return;void op.run(async signal=>{choose(await request<Template>('/api/v1/templates',{method:'POST',body:{name,subject,body},signal}));op.setNotice('Immutable template revision created. Existing drafts retain their original revision.');setRevision(n=>n+1)})}
 return <>{op.error&&<State title={op.error} error/>}{op.notice&&<p role="status">{op.notice}</p>}<div className="operations-grid"><Panel title="Versioned templates" action={<button className="secondary-action" disabled={loading||op.busy} onClick={()=>setRevision(n=>n+1)}>Refresh</button>}>{loading?<State title="Loading templates…" loading/>:items.length?<DataTable caption="Available template revisions (up to 100)" columns={['Name','Revision','Action']} rows={items.map(t=>({id:t.id,cells:[t.name,t.revision,<button className="secondary-action" disabled={op.busy} onClick={()=>choose(t)}>View</button>]}))}/>:<State title="No templates"/>}{canWrite&&<button disabled={op.busy} onClick={()=>choose(null)}>New template</button>}</Panel><Panel title={selected?'Template revision '+selected.revision:'Template details'}>
 <p className="small">{canWrite?'Paste the employer-provided subject and body exactly. Saving creates a new immutable revision.':'Only a demo workspace owner can publish template revisions; operators may edit message drafts.'}</p>
 <form className="operations-form" onSubmit={e=>{e.preventDefault();save()}}><label className="field">Name<input maxLength={120} value={name} disabled={!canWrite||op.busy} onChange={e=>setName(e.target.value)}/></label><label className="field">Subject<input maxLength={250} value={subject} disabled={!canWrite||op.busy} onChange={e=>setSubject(e.target.value)}/></label><label className="field">Body<textarea maxLength={12000} value={body} disabled={!canWrite||op.busy} onChange={e=>setBody(e.target.value)}/></label><p className="small">Supported placeholders: {['role','contact_name','candidate_name','candidate_summary','source_url'].map(s=>'{{'+s+'}}').join(', ')}</p>{canWrite&&<button disabled={op.busy||!validText(name,120)||!validText(subject,250)||!validText(body,12000,true)}>Publish new revision</button>}</form>
 </Panel></div></>;
}
