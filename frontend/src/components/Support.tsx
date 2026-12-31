import { useState, type FormEvent } from 'react'
import { AlertTriangle, CheckCircle2, LifeBuoy, LoaderCircle, Mail, MessageCircle, Send, Sparkles } from 'lucide-react'
import { apiFetch } from '../api'
import { useI18n } from '../i18n'

type Role = 'user' | 'assistant'
type ChatMessage = { role: Role; content: string }
type SupportCategory = 'QUESTION' | 'BUG_REPORT' | 'FEATURE_REQUEST'

const categories: { value: SupportCategory; label: string }[] = [
  { value: 'QUESTION', label: 'Unresolved question' },
  { value: 'BUG_REPORT', label: 'Bug report' },
  { value: 'FEATURE_REQUEST', label: 'Feature suggestion' },
]

async function responseError(response: Response, fallback: string): Promise<string> {
  try {
    const body = await response.json() as { message?: string; detail?: string }
    return body.message || body.detail || fallback
  } catch {
    return fallback
  }
}

export default function Support({ apiBaseUrl = '' }: { apiBaseUrl?: string }) {
  const { t, locale } = useI18n()
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [message, setMessage] = useState('')
  const [category, setCategory] = useState<SupportCategory>('QUESTION')
  const [aiConsent, setAiConsent] = useState(false)
  const [chatLoading, setChatLoading] = useState(false)
  const [draftLoading, setDraftLoading] = useState(false)
  const [emailSending, setEmailSending] = useState(false)
  const [subject, setSubject] = useState('')
  const [emailBody, setEmailBody] = useState('')
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')

  async function sendQuestion(text: string) {
    const trimmed = text.trim()
    if (!trimmed || chatLoading) return
    if (!aiConsent) {
      setError(t('Please confirm AI processing before continuing.'))
      return
    }

    setMessage('')
    setError('')
    setSuccess('')
    setMessages(current => [...current, { role: 'user', content: trimmed }])
    setChatLoading(true)
    try {
      const history = messages.slice(-8).map(item => ({
        role: item.role.toUpperCase(),
        content: item.content,
      }))
      const response = await apiFetch(`${apiBaseUrl}/api/support/chat`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ message: trimmed, history, locale, dataProcessingConsent: aiConsent }),
      })
      if (!response.ok) throw new Error(await responseError(response, 'Unable to contact the support assistant.'))
      const result = await response.json() as { answer: string }
      setMessages(current => [...current, { role: 'assistant', content: result.answer }])
    } catch (sendError) {
      setError(sendError instanceof Error ? t(sendError.message) : t('An unexpected error occurred.'))
    } finally {
      setChatLoading(false)
    }
  }

  function submitQuestion(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    void sendQuestion(message)
  }

  async function generateDraft() {
    if (!aiConsent) {
      setError(t('Please confirm AI processing before continuing.'))
      return
    }
    if (messages.length === 0) {
      setError(t('Describe your question or suggestion first.'))
      return
    }

    setDraftLoading(true)
    setError('')
    setSuccess('')
    try {
      const conversation = messages.slice(-8).map(item =>
        `${item.role === 'user' ? 'USER' : 'ASSISTANT'}: ${item.content}`,
      ).join('\n\n').slice(-12000)
      const response = await apiFetch(`${apiBaseUrl}/api/support/draft-email`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ category, conversation, locale, dataProcessingConsent: aiConsent }),
      })
      if (!response.ok) throw new Error(await responseError(response, 'Unable to generate an email draft.'))
      const draft = await response.json() as { subject: string; body: string }
      setSubject(draft.subject)
      setEmailBody(draft.body)
    } catch (draftError) {
      setError(draftError instanceof Error ? t(draftError.message) : t('Unable to generate an email draft.'))
    } finally {
      setDraftLoading(false)
    }
  }

  async function sendEmail(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!subject.trim() || !emailBody.trim() || emailSending) return
    setEmailSending(true)
    setError('')
    setSuccess('')
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/support/email`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          category,
          subject: subject.trim(),
          body: emailBody.trim(),
        }),
      })
      if (!response.ok) throw new Error(await responseError(response, 'Unable to send support email.'))
      setSuccess(t('Email sent successfully.'))
      setSubject('')
      setEmailBody('')
    } catch (sendError) {
      setError(sendError instanceof Error ? t(sendError.message) : t('Unable to send support email.'))
    } finally {
      setEmailSending(false)
    }
  }

  return (
    <div className="mx-auto grid w-full max-w-6xl gap-5 xl:grid-cols-[minmax(0,1fr)_340px]">
      <section className="min-w-0 overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
        <div className="flex items-center gap-3 border-b border-slate-100 p-5 sm:p-6">
          <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white">
            <LifeBuoy size={22} />
          </div>
          <div className="min-w-0">
            <h3 className="font-bold text-slate-950">{t('LedgerFlow Support')}</h3>
            <p className="mt-1 text-xs text-slate-500">{t('Ask how to use the application, report a problem or suggest an improvement.')}</p>
          </div>
          <span className="ml-auto shrink-0 rounded-full bg-blue-50 px-3 py-1 text-xs font-semibold text-blue-700">Gemini</span>
        </div>

        <div role="alert" className="mx-4 mt-4 flex items-start gap-2 rounded-xl border border-amber-300 bg-amber-50 p-3 text-amber-950 sm:mx-5">
          <AlertTriangle size={18} className="mt-0.5 shrink-0 text-amber-700" />
          <div>
            <p className="text-xs font-bold">{t('Support AI privacy warning')}</p>
            <p className="mt-1 text-xs leading-5">{t('Do not share real personal, banking or financial data, passwords, CPF, account numbers or sensitive documents. Your question is sent to Google Gemini.')}</p>
          </div>
        </div>

        <div className="min-h-[340px] space-y-4 p-4 sm:p-6">
          {messages.length === 0 ? (
            <div className="mx-auto max-w-xl py-10 text-center">
              <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-blue-50 text-blue-600">
                <MessageCircle size={27} />
              </div>
              <h4 className="mt-4 text-lg font-bold text-slate-900">{t('Support assistant')}</h4>
              <p className="mx-auto mt-2 max-w-lg text-sm leading-6 text-slate-500">{t('Ask how to use the application, report a problem or suggest an improvement.')}</p>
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
              {chatLoading && (
                <div className="flex items-center gap-2 text-sm text-slate-500">
                  <LoaderCircle size={17} className="animate-spin" />{t('The support assistant is thinking...')}
                </div>
              )}
            </div>
          )}
          {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{error}</div>}
          {success && <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800"><CheckCircle2 size={16} className="mr-2 inline" />{success}</div>}
        </div>

        <form onSubmit={submitQuestion} className="border-t border-slate-100 p-4 sm:p-5">
          <div className="flex items-end gap-2 rounded-xl border border-slate-300 bg-white p-2 focus-within:border-blue-500 focus-within:ring-2 focus-within:ring-blue-100">
            <textarea
              value={message}
              onChange={event => setMessage(event.target.value)}
              onKeyDown={event => {
                if (event.key === 'Enter' && !event.shiftKey) {
                  event.preventDefault()
                  void sendQuestion(message)
                }
              }}
              maxLength={4000}
              rows={2}
              placeholder={t('Write your support question...')}
              aria-label={t('Write your support question...')}
              className="max-h-36 min-h-12 flex-1 resize-y bg-transparent px-2 py-2 text-sm outline-none"
            />
            <button type="submit" disabled={chatLoading || !message.trim() || !aiConsent}
              className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg bg-blue-600 text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50">
              <Send size={18} />
            </button>
          </div>
          <label className="mt-3 flex cursor-pointer items-start gap-2 text-xs leading-5 text-slate-600">
            <input type="checkbox" checked={aiConsent} onChange={event => setAiConsent(event.target.checked)}
              className="mt-0.5 h-4 w-4 shrink-0 accent-blue-600" />
            <span>{t('I understand that my support question is processed by Google Gemini.')}</span>
          </label>
        </form>
      </section>

      <aside className="space-y-4">
        <section className="rounded-2xl border border-slate-200 bg-white p-5">
          <div className="flex items-center gap-2 text-slate-900">
            <Mail size={19} className="text-blue-600" />
            <h4 className="font-semibold">{t('Prepare an email for support')}</h4>
          </div>
          <p className="mt-2 text-xs leading-5 text-slate-500">{t('The assistant could not resolve your request?')}</p>
          <p className="mt-1 text-xs leading-5 text-slate-500">{t('Want to report an error or suggest a change?')}</p>

          <label className="mt-4 block">
            <span className="mb-2 block text-xs font-semibold text-slate-700">{t('Choose the reason for contacting support')}</span>
            <select value={category} onChange={event => {
              setCategory(event.target.value as SupportCategory)
              setSubject('')
              setEmailBody('')
            }} className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3 text-sm outline-none focus:border-blue-500">
              {categories.map(item => <option key={item.value} value={item.value}>{t(item.label)}</option>)}
            </select>
          </label>

          <button type="button" onClick={() => void generateDraft()} disabled={draftLoading || messages.length === 0 || !aiConsent}
            className="mt-4 flex min-h-11 w-full items-center justify-center gap-2 rounded-xl bg-blue-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50">
            {draftLoading ? <LoaderCircle size={16} className="animate-spin" /> : <Sparkles size={16} />}
            {draftLoading ? t('Drafting email...') : t('Generate email draft')}
          </button>
          <button type="button" onClick={() => {
            setSubject(t('Support request - LedgerFlow'))
            setEmailBody('')
            setError('')
          }} className="mt-2 min-h-10 w-full rounded-xl border border-slate-200 px-4 py-2 text-sm font-semibold text-slate-600 transition hover:bg-slate-50">
            {t('Write email manually')}
          </button>
          <p className="mt-3 text-xs leading-5 text-slate-500">{t('Your email will be sent to the support address configured by LedgerFlow.')}</p>
        </section>

        {(subject || emailBody) && (
          <section className="rounded-2xl border border-blue-100 bg-white p-5">
            <h4 className="font-semibold text-slate-900">{t('AI email suggestion')}</h4>
            <p className="mt-1 text-xs leading-5 text-slate-500">{t('Edit the suggested subject and message before sending.')}</p>
            <form onSubmit={sendEmail} className="mt-4 space-y-3">
              <label className="block">
                <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Email subject')}</span>
                <input value={subject} onChange={event => setSubject(event.target.value)} required maxLength={180}
                  className="min-h-11 w-full rounded-xl border border-slate-300 px-3 text-sm outline-none focus:border-blue-500" />
              </label>
              <label className="block">
                <span className="mb-1.5 block text-xs font-semibold text-slate-700">{t('Email message')}</span>
                <textarea value={emailBody} onChange={event => setEmailBody(event.target.value)} required maxLength={12000} rows={9}
                  className="w-full resize-y rounded-xl border border-slate-300 px-3 py-2 text-sm leading-6 outline-none focus:border-blue-500" />
              </label>
              <button type="submit" disabled={emailSending || !subject.trim() || !emailBody.trim()}
                className="flex min-h-11 w-full items-center justify-center gap-2 rounded-xl bg-slate-900 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-slate-800 disabled:cursor-not-allowed disabled:opacity-50">
                {emailSending ? <LoaderCircle size={16} className="animate-spin" /> : <Send size={16} />}
                {emailSending ? t('Sending email...') : t('Send email')}
              </button>
            </form>
            <p className="mt-3 text-xs leading-5 text-slate-500">{t('The email will only be sent after you click Send email.')}</p>
          </section>
        )}

        {messages.length > 0 && (
          <button type="button" onClick={() => {
            setMessages([])
            setError('')
            setSuccess('')
            setSubject('')
            setEmailBody('')
          }} className="w-full rounded-xl border border-slate-200 bg-white px-4 py-3 text-sm font-semibold text-slate-600 transition hover:bg-slate-50">
            {t('Start a new support conversation')}
          </button>
        )}
      </aside>
    </div>
  )
}
