import {test} from 'node:test';
import assert from 'node:assert/strict';
import {keywords,jobsPath,jobIdFromPath,age,safeSource,canApprove,type Contact} from '../src/features/discovery/model.ts';
import {resolveRoute} from '../src/app/routes.ts';
test('seven distinct searches and safe encoded filters',()=>{
 assert.equal(new Set(keywords).size,7);
 const p=jobsPath('Java & C2C','ELIGIBLE','abc+==');
 const u=new URL(p,'https://example.invalid');
 assert.equal(u.searchParams.get('keyword'),'Java & C2C');
 assert.equal(u.searchParams.get('cursor'),'abc+==');
 assert.equal(u.searchParams.get('decision'),'ELIGIBLE');
});
test('job detail routes only accept UUIDs',()=>{
 const id='12345678-1234-1234-1234-123456789abc';
 assert.equal(jobIdFromPath('/jobs/'+id),id);
 assert.equal(resolveRoute('/jobs/'+id)?.path,'/jobs');
 assert.equal(jobIdFromPath('/jobs/invalid'),null);
 assert.equal(resolveRoute('/jobs/invalid'),undefined);
});
test('age, safe provenance and review guards',()=>{
 assert.equal(age(null,'2026-12-11T10:00:00Z'),'Unknown');
 assert.equal(age('2026-12-11T11:00:00Z','2026-12-11T10:00:00Z'),'Future dated');
 assert.equal(age('2026-12-11T08:30:00Z','2026-12-11T10:00:00Z'),'1h 30m');
 assert.equal(safeSource('javascript:alert(1)'),null);
 assert.equal(safeSource('https://example.invalid/fixture'),null);
 assert.equal(safeSource('https://user:pass@example.com'),null);
 const c={active:true,permitted:true,suppressed:false,effectiveState:'PENDING'} as Contact;
 assert.equal(canApprove(c,'OPERATOR'),true);
 assert.equal(canApprove(c,'REVIEWER'),false);
 assert.equal(canApprove({...c,suppressed:true},'OWNER'),false);
 assert.equal(canApprove({...c,effectiveState:'BLOCKED'},'OWNER'),false);
});
