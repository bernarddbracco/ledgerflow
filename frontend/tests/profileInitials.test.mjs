import test from 'node:test'
import assert from 'node:assert/strict'
import { profileInitials } from '../src/profileInitials.ts'

test('uses first and last name initials', () => {
  assert.equal(profileInitials('  Ana Maria Silva  ', 'other@example.com'), 'AS')
  assert.equal(profileInitials('João Ávila', null), 'JÁ')
})

test('falls back to the first two email letters', () => {
  assert.equal(profileInitials(null, 'bruno@example.com'), 'BR')
  assert.equal(profileInitials('bruno@example.com', 'bruno@example.com'), 'BR')
  assert.equal(profileInitials('', null), '')
})
