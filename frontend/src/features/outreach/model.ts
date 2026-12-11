export type Template={id:string;name:string;revision:number;subject:string;body:string;demo:boolean};
export type Candidate={id:string;name:string;summary:string;consentState:string;synthetic:boolean;version:number};
export type Draft={id:string;jobId:string;contactId:string;candidateId:string;templateId:string;revision:number;state:string;recipient:string;subject:string;body:string;candidateName:string;candidateSummary:string;sourceUrl:string;contentHash:string;kind:string;parentAttemptId:string|null};
export type DraftSummary=Pick<Draft,'id'|'recipient'|'subject'|'candidateName'|'revision'|'state'|'kind'>&{createdAt:string};
export type Attempt={id:string;draftId:string;revision:number;mode:string;state:string;createdAt:string;finishedAt:string|null;kind:string};
export type Thread={rootAttemptId:string;state:string;followupDueAt:string;followupDraftExists:boolean;simulated:boolean;events:{id:string;observedAttemptId:string;type:string;occurredAt:string}[]};
export function confirmation(d:Draft){return {revision:d.revision,contentHash:d.contentHash}}
export function submitKey(d:Draft){return 'simulation-'+d.id+'-r'+d.revision}
export function dirty(d:Draft,subject:string,body:string){return d.subject!==subject||d.body!==body}
export function canSubmit(d:Draft,subject:string,body:string,confirmed:boolean,canWrite:boolean){
 return canWrite&&confirmed&&d.state==='APPROVED'&&!dirty(d,subject,body)&&d.recipient.endsWith('@example.invalid');
}
export function validMessage(subject:string,body:string){return !!subject.trim()&&subject.length<=250&&!/[\x00-\x1f\x7f-\x9f]/.test(subject)&&!!body.trim()&&body.length<=12000&&!/\{\{|\}\}/.test(subject+body)}
export function eligibleCandidate(c:Candidate){return c.synthetic&&c.consentState==='GRANTED'}
export function pagePath(path:string,cursor:string|null,limit=25){const q=new URLSearchParams({limit:String(limit)});if(cursor)q.set('cursor',cursor);return path+'?'+q.toString()}
