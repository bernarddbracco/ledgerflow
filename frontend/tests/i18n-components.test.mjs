import test from 'node:test'
import assert from 'node:assert/strict'
import { createElement } from 'react'
import { renderToStaticMarkup } from 'react-dom/server'
import { createServer } from 'vite'

test('language selector and index workspace render localized labels', async () => {
  const server = await createServer({
    configFile: false,
    server: { middlewareMode: true, watch: null },
    appType: 'custom',
  })
  try {
    const { setLocale } = await server.ssrLoadModule('/src/i18n/index.ts')
    const { default: LanguageSwitcher } = await server.ssrLoadModule('/src/components/LanguageSwitcher.tsx')
    const { default: ReferenceIndices } = await server.ssrLoadModule('/src/components/ReferenceIndices.tsx')
    for (const [locale, language, heading] of [
      ['en', 'Language', 'Reference indices'],
      ['pt-BR', 'Idioma', 'Índices de referência'],
      ['fr-FR', 'Langue', 'Indices de référence'],
    ]) {
      setLocale(locale)
      const selector = renderToStaticMarkup(createElement(LanguageSwitcher))
      const indices = renderToStaticMarkup(createElement(ReferenceIndices, {
        apiBaseUrl: '',
        onIndicesChanged: () => {},
      }))
      assert.ok(selector.includes('aria-label="' + language + '"'))
      assert.ok(indices.includes(heading))
    }
  } finally {
    await server.close()
  }
})
