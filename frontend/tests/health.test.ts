import { test } from 'node:test';
import assert from 'node:assert/strict';
import { parseHealth } from '../src/lib/api/health.ts';
test('valid health', () => assert.equal(parseHealth({ status: 'UP' }), 'UP'));
test('unknown payloads fail closed', () => {
  for (const value of [null, undefined, {}, {status:'DOWN'}, 'UP', 42]) {
    assert.equal(parseHealth(value), 'UNAVAILABLE');
  }
});
