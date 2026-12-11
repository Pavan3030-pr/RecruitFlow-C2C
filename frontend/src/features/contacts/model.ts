import type {Contact} from '../discovery/model.ts';
export const states=['','PENDING','APPROVED','REJECTED','BLOCKED','SUPPRESSED'] as const;
export type EffectiveState=typeof states[number];
export function contactsPath(keyword:string,state:EffectiveState,cursor:string|null):string{
 const params=new URLSearchParams({limit:'25'});
 if(keyword.trim())params.set('keyword',keyword.trim());
 if(state)params.set('effectiveState',state);
 if(cursor)params.set('cursor',cursor);
 return '/api/v1/contacts?'+params.toString().replaceAll('.','%2E');
}
export function canSuppress(c:Contact,role:string):boolean{return ['OWNER','OPERATOR'].includes(role)&&!c.suppressed}
export function canReject(c:Contact,role:string):boolean{return ['OWNER','OPERATOR'].includes(role)&&!c.suppressed&&c.reviewState!=='REJECTED'}
export function isOutreachReady(c:Contact):boolean{return c.sourceMode==='DEMO'&&c.active&&c.permitted&&!c.suppressed&&c.effectiveState==='APPROVED'&&c.email.endsWith('@example.invalid')}
