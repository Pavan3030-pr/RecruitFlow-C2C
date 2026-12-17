export function writable(role:string,mode:string){return (mode==='DEMO'&&['OWNER','OPERATOR'].includes(role))||(mode==='AUTHORIZED_TEST'&&role==='OWNER')}
export function canManageTemplates(role:string,mode:string){return ['DEMO','AUTHORIZED_TEST'].includes(mode)&&role==='OWNER'}
export function validText(s:string,max:number,multiline=false){return !!s.trim()&&s.length<=max&&!(multiline?/[\x00-\x08\x0b\x0c\x0e-\x1f\x7f-\x9f]/:/[\x00-\x1f\x7f-\x9f]/).test(s)}
export function auditPath(category:string,cursor:string|null){const p=new URLSearchParams({limit:'25'});if(category)p.set('category',category);if(cursor)p.set('cursor',cursor);return '/api/v1/audit?'+p}
export type ResumeSummary={id:string;title:string;contentHash:string};
export type Resume=ResumeSummary&{originalText:string;layoutSource?:boolean};
export type Match={id:string;jobId:string;policyVersion:string;required:string[];matched:{skill:string;line:number;excerpt:string}[];missing:string[];overlapPercent:number|null;output:string;outputHash:string};
export type ConsentEvent={id:string;event:string;reason:string;candidateVersion:number;occurredAt:string};
export type AuditEvent={id:string;category:string;action:string;referenceId:string;occurredAt:string};

export const DOCUMENT_LIMIT=1024*1024;
export function documentFormat(file:{name:string;size:number}):'docx'|'pdf'|null {
  const ext=file.name.toLowerCase().split('.').pop();
  return file.size>0&&file.size<=DOCUMENT_LIMIT&&(ext==='docx'||ext==='pdf')?ext:null;
}
