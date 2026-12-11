import {test} from 'node:test';
import assert from 'node:assert/strict';
import {writable,canManageTemplates,validText,auditPath} from '../src/features/operations/model.ts';
test('synthetic write and owner template guards',()=>{
 assert.equal(writable('OPERATOR','DEMO'),true);assert.equal(writable('REVIEWER','DEMO'),false);assert.equal(writable('OWNER','AUTHORIZED_TEST'),true);assert.equal(writable('OPERATOR','AUTHORIZED_TEST'),false);
 assert.equal(canManageTemplates('OPERATOR','DEMO'),false);assert.equal(canManageTemplates('OWNER','DEMO'),true);
 assert.equal(validText('Skills: Java\nSQL',20000,true),true);assert.equal(validText('name\nheader',160),false);assert.equal(validText('   ',120),false);
 const u=new URL(auditPath('CONSENT','abc+=='),'https://example.invalid');assert.equal(u.searchParams.get('category'),'CONSENT');assert.equal(u.searchParams.get('cursor'),'abc+==');
});
