import { useEffect, useState, type FormEvent } from 'react'
import { AlertTriangle, FileText, MessageCircle, Send, Sparkles, TrendingUp, ShieldCheck, LoaderCircle } from 'lucide-react'
import { apiFetch } from '../api'
import { useI18n } from '../i18n'

type Portfolio = {
  id: string
  name: string
  baseCurrency: string
  status: 'ACTIVE' | 'ARCHIVED'
}

type ChatMessage = {
  role: 'user' | 'assistant'
  content: string
}

const suggestions = [
  {
    icon: <TrendingUp size={18} />,
    title: 'Risk and concentration',
    prompt: 'Analyze the risk and concentration of my portfolio. Review the distribution by asset class, issuer, and indexer, and highlight data limitations.',
  },
  {
    icon: <Sparkles size={18} />,
    title: 'Market intelligence',
    prompt: 'What has happened to CDI and IPCA, and how might this affect my investments? Use the latest available observations and include their dates and sources.',
  },
  {
    icon: <FileText size={18} />,
    title: 'Document analysis',
    prompt: 'Analyze my imported financial documents and identify assets, fees, maturities, and relevant transactions.',
  },
]

export default function Assistant({ apiBaseUrl = '' }: { apiBaseUrl?: string }) {
  const { t, locale } = useI18n()
  const [portfolios, setPortfolios] = useState<Portfolio[]>([])
  const [portfolioId, setPortfolioId] = useState('')
  const [portfolioError, setPortfolioError] = useState('')
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [message, setMessage] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [dataConsent, setDataConsent] = useState(false)

  useEffect(() => {
    let active = true
    apiFetch(`${apiBaseUrl}/api/portfolios`)
      .then(async response => {
        if (!response.ok) throw new Error('Unable to load your portfolios.')
        return await response.json() as Portfolio[]
      })
      .then(data => {
        if (!active) return
        const activePortfolios = data.filter(item => item.status === 'ACTIVE')
        setPortfolios(activePortfolios)
        if (activePortfolios.length === 1) setPortfolioId(activePortfolios[0].id)
      })
      .catch(loadError => {
        if (active) setPortfolioError(loadError instanceof Error ? loadError.message : 'Unable to load portfolios.')
      })
    return () => { active = false }
  }, [apiBaseUrl])

  async function sendMessage(text: string) {
    const trimmed = text.trim()
    if (!trimmed || loading) return
    if (!dataConsent) {
      setError(t('Please confirm that you understand your question and aggregated financial context will be processed by Google Gemini.'))
      return
    }

    setMessage('')
    setError('')
    setMessages(current => [...current, { role: 'user', content: trimmed }])
    setLoading(true)

    try {
      const response = await apiFetch(`${apiBaseUrl}/api/assistant/chat`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          message: trimmed,
          portfolioId: portfolioId || null,
          dataProcessingConsent: dataConsent,
          locale,
          history: messages.slice(-8).map(item => ({ role: item.role.toUpperCase(), content: item.content })),
        }),
      })

      if (!response.ok) {
        throw new Error(t('Unable to contact the assistant (HTTP {{status}}).', { status: response.status }))
      }

      const result = await response.json() as { answer: string }
      setMessages(current => [...current, { role: 'assistant', content: result.answer }])
    } catch (sendError) {
      setError(sendError instanceof Error ? t(sendError.message) : t('An unexpected error occurred.'))
    } finally {
      setLoading(false)
    }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    void sendMessage(message)
  }

  return (
    <div className="mx-auto grid w-full max-w-6xl gap-5 xl:grid-cols-[minmax(0,1fr)_300px]">
      <section className="min-w-0 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="flex items-center gap-3 border-b border-slate-100 p-5 sm:p-6">
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white">
            <Sparkles size={22} />
          </div>
          <div className="min-w-0">
            <h3 className="font-bold text-slate-950">{t('LedgerFlow Financial Assistant')}</h3>
            <p className="mt-1 text-xs text-slate-500">{t('Ask questions about your portfolio and the market.')}</p>
          </div>
          <span className="ml-auto shrink-0 rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-blue-700">Gemini</span>
        </div>

        <div role="alert" className="mx-4 mt-4 flex items-start gap-2 rounded-xl border border-amber-300 bg-amber-50 p-3 text-amber-950 sm:mx-5">
          <AlertTriangle size={18} className="mt-0.5 shrink-0 text-amber-700" />
          <div>
            <p className="text-xs font-bold">{t('Do not use AI with real data')}</p>
            <p className="mt-1 text-xs leading-5">{t('If you have entered or imported real personal, banking or financial data into LedgerFlow, do not use this AI assistant. Your prompts and selected portfolio context are sent to Google Gemini. Stop using AI and contact support to request a version specifically designed and approved for real-data use. Until then, use only synthetic or fully anonymized data.')}</p>
          </div>
        </div>

        <div className="min-h-[360px] space-y-4 p-4 sm:p-6">
          {messages.length === 0 ? (
            <div className="mx-auto max-w-2xl py-8 text-center">
              <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-blue-50 text-blue-600">
                <MessageCircle size={27} />
              </div>
              <h4 className="mt-4 text-lg font-bold text-slate-900">{t('How can I help with your investments?')}</h4>
              <p className="mx-auto mt-2 max-w-lg text-sm leading-6 text-slate-500">
                {t('Ask in natural language. Answers use available LedgerFlow data and identify when information is missing.')}
              </p>
              <div className="mt-7 grid gap-3 text-left md:grid-cols-3">
                {suggestions.map(item => (
                  <button
                    key={item.title}
                    type="button"
                    onClick={() => void sendMessage(t(item.prompt))}
                    disabled={loading || !dataConsent}
                    className="rounded-xl border border-slate-200 p-4 text-left transition hover:border-blue-300 hover:bg-blue-50/50 disabled:opacity-50"
                  >
                    <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-blue-50 text-blue-600">{item.icon}</span>
                    <span className="mt-3 block text-sm font-semibold text-slate-800">{t(item.title)}</span>
                    {item.title === 'Document analysis' && <span className="mt-1 inline-block text-[10px] font-semibold uppercase tracking-wide text-amber-700">{t('In development')}</span>}
                    <span className="mt-1 block text-xs leading-5 text-slate-500">{t(item.prompt)}</span>
                  </button>
                ))}
              </div>
            </div>
          ) : (
            <div className="space-y-4">
              {messages.map((item, index) => (
                <div key={index} className={item.role === 'user' ? 'flex justify-end' : 'flex justify-start'}>
                  <div className={item.role === 'user'
                    ? 'max-w-[90%] whitespace-pre-wrap rounded-2xl rounded-br-md bg-blue-600 px-4 py-3 text-sm leading-6 text-white'
                    : 'max-w-[95%] whitespace-pre-wrap rounded-2xl rounded-bl-md bg-slate-100 px-4 py-3 text-sm leading-6 text-slate-800'}>
                    {item.content}
                  </div>
                </div>
              ))}
              {loading && (
                <div className="flex items-center gap-2 text-sm text-slate-500">
                  <LoaderCircle size={17} className="animate-spin" />{t('Analyzing your question...')}
                </div>
              )}
            </div>
          )}
          {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
        </div>

        <form onSubmit={submit} className="border-t border-slate-100 p-4 sm:p-5">
          <div className="flex items-end gap-2 rounded-xl border border-slate-300 bg-white p-2 focus-within:border-blue-500 focus-within:ring-2 focus-within:ring-blue-100">
            <textarea
              value={message}
              onChange={event => setMessage(event.target.value)}
              onKeyDown={event => {
                if (event.key === 'Enter' && !event.shiftKey) {
                  event.preventDefault()
                  void sendMessage(message)
                }
              }}
              maxLength={4000}
              rows={2}
              placeholder={t('Write your question...')}
              aria-label={t('Write your question')}
              className="max-h-36 min-h-12 flex-1 resize-y bg-transparent px-2 py-2 text-sm outline-none"
            />
            <button type="submit" disabled={loading || !message.trim() || !dataConsent} aria-label={t('Send question')}
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg bg-blue-600 text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50">
              <Send size={18} />
            </button>
          </div>
          <label className="mt-3 flex cursor-pointer items-start gap-2 text-xs leading-5 text-slate-600">
            <input type="checkbox" checked={dataConsent} onChange={event => setDataConsent(event.target.checked)}
              className="mt-0.5 h-4 w-4 shrink-0 accent-blue-600" />
            <span>{t('I understand that my question and aggregated portfolio data are sent to Google Gemini to generate the answer. LedgerFlow does not add account identifiers to the portfolio context; I will not include passwords, CPF or account numbers in my message.')}</span>
          </label>
        </form>
      </section>

      <aside className="space-y-4">
        <section className="rounded-2xl border border-slate-200 bg-white p-5">
          <h4 className="font-semibold text-slate-900">{t('Portfolio context')}</h4>
          <p className="mt-1 text-xs leading-5 text-slate-500">{t('Choose which portfolio the assistant should analyze.')}</p>
          {portfolios.length > 1 ? (
            <select value={portfolioId} onChange={event => { setPortfolioId(event.target.value); setDataConsent(false); setMessages([]); setError('') }}
              className="mt-4 min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3 text-sm outline-none focus:border-blue-500">
              <option value="">{t('Select a portfolio')}</option>
              {portfolios.map(portfolio => <option key={portfolio.id} value={portfolio.id}>{portfolio.name} · {portfolio.baseCurrency}</option>)}
            </select>
          ) : portfolios.length === 1 ? (
            <p className="mt-4 rounded-lg bg-slate-50 px-3 py-2 text-sm font-medium text-slate-700">{portfolios[0].name} · {portfolios[0].baseCurrency}</p>
          ) : (
            <p className="mt-4 text-sm text-slate-500">{portfolioError ? t(portfolioError) : t('No active portfolio found.')}</p>
          )}
          {portfolioError && <p role="alert" className="mt-2 text-xs text-red-600">{t(portfolioError)}</p>}
        </section>

        <section className="rounded-2xl border border-blue-100 bg-blue-50/60 p-5">
          <div className="flex items-center gap-2 text-blue-800"><ShieldCheck size={18} /><h4 className="text-sm font-semibold">{t('Data and security')}</h4></div>
          <p className="mt-2 text-xs leading-5 text-blue-900/75">{t('Financial calculations remain in LedgerFlow. Gemini interprets the available results and does not execute transactions.')}</p>
        </section>

        {messages.length > 0 && (
          <button type="button" onClick={() => { setMessages([]); setError('') }}
            className="w-full rounded-xl border border-slate-200 bg-white px-4 py-3 text-sm font-semibold text-slate-600 transition hover:bg-slate-50">
            {t('Start a new conversation')}
          </button>
        )}
      </aside>
    </div>
  )
}
