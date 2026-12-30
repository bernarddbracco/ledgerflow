import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
import test from 'node:test'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const assistantSource = await readFile(path.join(root, 'src/components/Assistant.tsx'), 'utf8')

test('Assistant interface stays in Brazilian Portuguese regardless of application locale', () => {
  assert.doesNotMatch(assistantSource, /useI18n|\bt\(/)
  for (const text of [
    'Assistente Financeiro do LedgerFlow',
    'Como posso ajudar com seus investimentos?',
    'Analisando sua pergunta...',
    'Digite sua pergunta...',
    'Contexto da carteira',
    'Dados e segurança',
    'Iniciar nova conversa',
    'Inteligência de mercado',
    'Confirme que você entende que sua pergunta e o contexto financeiro agregado serão processados pelo Google Gemini.',
  ]) {
    assert.ok(assistantSource.includes(text), `Assistant is missing Portuguese text: ${text}`)
  }
  for (const text of [
    'LedgerFlow Financial Assistant',
    'How can I help with your investments?',
    'Analyzing your question...',
    'Write your question...',
    'Portfolio context',
    'Data and security',
    'Start a new conversation',
    'Market Intelligence',
    'Please confirm that you understand your question and aggregated financial context will be processed by Google Gemini.',
  ]) {
    assert.ok(!assistantSource.includes(text), `Assistant still contains English UI text: ${text}`)
  }
})
