// The icons' Scala source is what ember-icons/icons.json gives (docs/RIBBON-PLAN.md, 5.7).
import { execFileSync } from 'node:child_process'
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { fileURLToPath } from 'node:url'

test('EmberIconPaths.scala is generated from icons.json', () => {
  const script = fileURLToPath(new URL('../../ember-icons/generate.mjs', import.meta.url))
  const output = execFileSync(process.execPath, [script, '--check'], { encoding: 'utf8' })
  assert.match(output, /138 icons/)
})
