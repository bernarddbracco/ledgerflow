import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
import test from 'node:test'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const assistantSource = await readFile(path.join(root, 'src/components/Assistant.tsx'), 'utf8')
const translations = await readFile(path.join(root, 'src/i18n/index.ts'), 'utf8')
const service = await readFile(path.join(root, '../src/main/java/com/bracco/ledgerflow/assistant/AiAssistantService.java'), 'utf8')
const request = await readFile(path.join(root, '../src/main/java/com/bracco/ledgerflow/assistant/dto/AssistantChatRequest.java'), 'utf8')

test('Assistant interface uses the selected application locale', () => {
  assert.match(assistantSource, /useI18n/)
  assert.match(assistantSource, /locale,/)
  assert.match(assistantSource, /t\('LedgerFlow Financial Assistant'\)/)
  assert.match(assistantSource, /t\('Portfolio context'\)/)
  assert.match(assistantSource, /t\('Data and security'\)/)
  assert.match(assistantSource, /t\('Start a new conversation'\)/)
  assert.match(assistantSource, /locale,/)
  assert.match(translations, /"Risk and concentration": "Risco e concentração"/)
  assert.match(translations, /"Risk and concentration": "Risque et concentration"/)
  assert.match(translations, /"Market intelligence": "Inteligência de mercado"/)
  assert.match(translations, /"Market intelligence": "Intelligence de marché"/)
})

test('Assistant response language follows the selected locale and defaults to Brazilian Portuguese', () => {
  assert.match(request, /@Pattern\(regexp = "en\|pt-BR\|fr-FR"/)
  assert.match(request, /locale = "pt-BR"/)
  assert.match(service, /case "en" -> "Respond exclusively in English/)
  assert.match(service, /case "fr-FR" -> "Répondez exclusivement en français/)
  assert.match(service, /Responda sempre e exclusivamente em português brasileiro/)
})
