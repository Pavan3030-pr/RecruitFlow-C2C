import {test} from 'node:test';
import assert from 'node:assert/strict';
import {contactsPath,canSuppress,canReject,isOutreachReady} from '../src/features/contacts/model.ts';
import type {Contact} from '../src/features/discovery/model.ts';
test('effective status query is encoded and preserved',()=>{
 const u=new URL(contactsPath(' Demo & Co. ','SUPPRESSED','abc+=='),'https://example.invalid');
 assert.equal(u.searchParams.get('keyword'),'Demo & Co.');
 assert.equal(u.searchParams.get('effectiveState'),'SUPPRESSED');
 assert.equal(u.searchParams.get('cursor'),'abc+==');
});
test('current state, permission and role gate controls',()=>{
 const c={active:true,permitted:true,suppressed:false,reviewState:'APPROVED',effectiveState:'APPROVED',sourceMode:'DEMO',email:'recruiting@example.invalid'} as Contact;
 assert.equal(isOutreachReady(c),true);
 assert.equal(isOutreachReady({...c,effectiveState:'BLOCKED'}),false);
 assert.equal(isOutreachReady({...c,email:'person@example.com'}),false);
 assert.equal(isOutreachReady({...c,suppressed:true}),false);
 assert.equal(canSuppress(c,'REVIEWER'),false);
 assert.equal(canSuppress(c,'OWNER'),true);
 assert.equal(canReject({...c,suppressed:true},'OPERATOR'),false);
 assert.equal(canReject(c,'OPERATOR'),true);
});
