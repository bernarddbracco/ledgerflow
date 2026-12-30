import test from 'node:test'
import assert from 'node:assert/strict'
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import ts from 'typescript'

const storage = new Map([['ledgerflow.locale', 'pt-BR']])
globalThis.window = {
  localStorage: {
    getItem: key => storage.get(key) ?? null,
    setItem: (key, value) => storage.set(key, value),
  },
}
globalThis.document = { documentElement: { lang: '' } }

const { messages, getLocale, getIntlLocale, setLocale, translate } = await import('../src/i18n/index.ts')

test('restores the saved language and updates the document and formatting locale', () => {
  assert.equal(getLocale(), 'pt-BR')
  assert.equal(document.documentElement.lang, 'pt-BR')
  assert.equal(translate('Language'), 'Idioma')
  setLocale('fr-FR')
  assert.equal(storage.get('ledgerflow.locale'), 'fr-FR')
  assert.equal(document.documentElement.lang, 'fr-FR')
  assert.equal(getIntlLocale(), 'fr-FR')
  assert.equal(translate('Language'), 'Langue')
  setLocale('en')
  assert.equal(getIntlLocale(), 'en-US')
  assert.equal(translate('Language'), 'Language')
})

test('interpolates values without changing the supplied data', () => {
  for (const locale of ['en', 'pt-BR', 'fr-FR']) {
    setLocale(locale)
    assert.match(translate('Payment {{number}} saved.', { number: 42 }), /42/)
    assert.equal(translate('Uncatalogued value'), 'Uncatalogued value')
  }
  setLocale('en')
})

test('Portuguese and French catalogs have matching keys and interpolation parameters', () => {
  const portuguese = messages['pt-BR']
  const french = messages['fr-FR']
  assert.deepEqual(Object.keys(portuguese).sort(), Object.keys(french).sort())
  const parameters = text => [...text.matchAll(/{{(\w+)}}/g)].map(match => match[1]).sort()
  for (const [key, value] of Object.entries(portuguese)) {
    assert.ok(value.trim(), key)
    assert.ok(french[key].trim(), key)
    assert.deepEqual(parameters(value), parameters(key), 'Portuguese: ' + key)
    assert.deepEqual(parameters(french[key]), parameters(key), 'French: ' + key)
  }
})

test('literal translation calls have entries in both catalogs', () => {
  const src = fileURLToPath(new URL('../src/', import.meta.url))
  const files = readdirSync(src, { recursive: true })
    .filter(file => /\.tsx?$/.test(file) && !file.startsWith('i18n'))
  const missing = []
  for (const file of files) {
    const source = readFileSync(join(src, file), 'utf8')
    const ast = ts.createSourceFile(file, source, ts.ScriptTarget.Latest, true)
    function visit(node) {
      if (ts.isCallExpression(node) && node.expression.getText(ast) === 't' &&
          node.arguments[0] && ts.isStringLiteral(node.arguments[0])) {
        const key = node.arguments[0].text
        if (!(key in messages['pt-BR']) || !(key in messages['fr-FR'])) {
          missing.push(file + ': ' + key)
        }
      }
      ts.forEachChild(node, visit)
    }
    visit(ast)
  }
  assert.deepEqual(missing, [])
})

test('all application navigation labels have translations in every supported locale', () => {
  const navigationLabels = [
    'Dashboard',
    'Accounts',
    'Transfers',
    'Portfolios',
    'Market Data',
    'Assistant',
    'Smart Import',
    'Transactions',
    'Settings',
  ]
  for (const locale of ['pt-BR', 'fr-FR']) {
    for (const label of navigationLabels) {
      assert.ok(messages[locale][label]?.trim(), locale + ': missing navigation translation for ' + label)
    }
  }
})
