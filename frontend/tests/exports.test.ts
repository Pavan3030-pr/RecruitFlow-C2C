import {test} from 'node:test';
import assert from 'node:assert/strict';
import {csv,escapeHtml,reportHtml} from '../src/lib/exports.ts';
test('CSV escapes data and formula prefixes',()=>{assert.equal(csv([['=2+2','  @x','a"b']]),'\uFEFF"\'=2+2","\'  @x","a""b"\r\n')});
test('HTML report escapes source strings and labels simulations',()=>{const html=reportHtml('Test','DEMO','2026-12-11',[{heading:'Jobs',headers:['Title'],rows:[['<script>alert(1)</script>']]}]);assert.ok(!html.includes('<script>'));assert.ok(html.includes('&lt;script&gt;'));assert.ok(html.includes('not real email deliveries'));assert.equal(escapeHtml('a&b'),'a&amp;b')});
