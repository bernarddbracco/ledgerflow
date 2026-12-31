import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type FormEvent,
  type ReactNode,
} from 'react'
import { limitDecimalPlaces } from './numberInput'

import {
  LayoutDashboard,
  Wallet,
  ArrowLeftRight,
  History,
  Settings,
  Search,
  Bell,
  Users,
  Activity,
  Plus,
  X,
  CheckCircle2,
  Menu,
  ChevronLeft,
  ChevronRight,
  ArrowDownLeft,
  ArrowUpRight,
  RefreshCw,
  Eye,
  EyeOff,
  LockKeyhole,
  Mail,
  ShieldCheck,
  LogOut,
  BriefcaseBusiness,
  Database,
  Sparkles,
  FileUp,
  UserRound,
  ReceiptText,
  LifeBuoy,
} from 'lucide-react'

import Transfers from './components/Transfers'
import PortfolioWorkspace from './components/PortfolioWorkspace'
import MarketDataImportCenter from './components/MarketDataImportCenter'
import Assistant from './components/Assistant'
import SmartImport from './components/SmartImport'
import FundTaxSection from './components/FundTaxSection'
import Support from './components/Support'
import HistoricalSnapshots from './components/HistoricalSnapshots'
import { apiFetch } from './api'
import { getIntlLocale, useI18n } from './i18n'
import LanguageSwitcher from './components/LanguageSwitcher'
import { profileInitials } from './profileInitials'
import { APP_COMMIT, APP_ENVIRONMENT, APP_VERSION } from './version'

type Account = {
  id: string
  accountNumber: string
  accountHolder: string
  balance: number
  institutionId: string
  institutionName: string
  compeCode: string | null
  ispb: string | null
  currency: string
  accountType: 'CHECKING' | 'SAVINGS' | 'PAYMENT' | 'BROKERAGE' | 'OTHER'
  createdAt: string
}

type FinancialInstitution = {
  id: string
  compeCode: string | null
  ispb: string | null
  shortName: string
  name: string
  participatesCompe: boolean
  catalogSource: string
}

type CreateAccountRequest = {
  accountNumber: string
  accountHolder: string
  initialBalance: number
  institutionId: string
  currency: string
  accountType: 'CHECKING' | 'SAVINGS' | 'PAYMENT' | 'BROKERAGE' | 'OTHER'
}

type Transfer = {
  id: string
  sourceAccountId: string
  sourceAccountNumber: string
  sourceAccountHolder: string
  destinationAccountId: string
  destinationAccountNumber: string
  destinationAccountHolder: string
  amount: number
  createdAt: string
}

type TransferPage = {
  content: Transfer[]
  totalElements: number
  totalPages: number
  number: number
  size: number
  first: boolean
  last: boolean
}

type Section =
  | 'Dashboard'
  | 'Accounts'
  | 'Transfers'
  | 'Portfolios'
  | 'Historical snapshots'
  | 'Market Data'
  | 'Tax & Redemptions'
  | 'Assistant'
  | 'Support'
  | 'Smart Import'
  | 'Transactions'
  | 'Settings'

// Keep browser requests on the Cloudflare origin. The Worker proxies API and OAuth paths to Render,
// so session cookies and CSRF tokens remain same-origin and do not depend on VITE_API_URL.
const API_BASE_URL = ''
const TRANSACTIONS_PAGE_SIZE = 10
const DASHBOARD_PAGE_SIZE = 100

function formatCurrency(value: number): string {
  return new Intl.NumberFormat(getIntlLocale(), {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  }).format(value)
}

function formatDate(value: string): string {
  return new Date(value).toLocaleString(getIntlLocale(), {
    dateStyle: 'medium',
    timeStyle: 'short',
  })
}

function formatShortDate(value: string): string {
  return new Date(value).toLocaleDateString(getIntlLocale(), {
    month: 'short',
    day: 'numeric',
  })
}

type AuthStatus = 'checking' | 'authenticated' | 'unauthenticated'
type AuthScreen = 'login' | 'register' | 'resend' | 'forgot'

async function readApiError(response: Response, fallback: string): Promise<string> {
  try {
    const data = await response.json() as { message?: string }
    return data.message || fallback
  } catch {
    return fallback
  }
}

function LoginScreen({
  onAuthenticated,
  onScreenChange,
}: {
  onAuthenticated: () => void
  onScreenChange: (screen: AuthScreen) => void
}) {
  const { t } = useI18n()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [rememberMe, setRememberMe] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setSubmitting(true)
    setError(null)

    try {
      const response = await apiFetch(`${API_BASE_URL}/api/auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, password }),
      })

      if (!response.ok) {
        throw new Error(await readApiError(
          response,
          'Unable to sign in. Check your credentials and try again.',
        ))
      }

      if (rememberMe) {
        localStorage.setItem('ledgerflow.rememberEmail', email)
      } else {
        localStorage.removeItem('ledgerflow.rememberEmail')
      }
      onAuthenticated()
    } catch (loginError) {
      setError(
        loginError instanceof Error ? t(loginError.message)
          : 'Unable to sign in. Please try again.',
      )
    } finally {
      setSubmitting(false)
    }
  }

  useEffect(() => {
    setEmail(localStorage.getItem('ledgerflow.rememberEmail') ?? '')
  }, [])

  const googleLogin = () => {
    window.location.assign(`${API_BASE_URL}/oauth2/authorization/google`)
  }

  return (
    <main className="relative min-h-screen overflow-hidden bg-slate-950 text-slate-900">
      <div className="absolute inset-0 bg-[radial-gradient(circle_at_15%_20%,rgba(37,99,235,.28),transparent_32%),radial-gradient(circle_at_85%_75%,rgba(14,165,233,.18),transparent_30%)]" />
      <div className="relative mx-auto grid min-h-screen max-w-7xl lg:grid-cols-[1fr_520px]">
        <section className="hidden flex-col justify-between p-12 text-white lg:flex">
          <div className="flex items-center gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-blue-600">
              <Wallet size={24} />
            </div>
            <span className="text-xl font-bold">LedgerFlow</span>
          </div>

          <div className="max-w-2xl">
            <p className="mb-5 text-sm font-semibold uppercase tracking-[0.25em] text-blue-300">{t("Investment management platform")}</p>
            <h1 className="text-5xl font-bold leading-tight">{t("Your investments. One complete view. More control.")}</h1>
            <p className="mt-6 text-lg leading-8 text-slate-300">{t("A unified workspace for portfolios, assets, financial events and tax controls—built around transparency and traceability.")}</p>
            <div className="mt-9 grid grid-cols-3 gap-3">
              <div className="rounded-xl border border-white/10 bg-white/5 p-3">
                <BriefcaseBusiness size={20} className="mb-3 text-blue-300" />
                <p className="text-sm font-semibold text-white">{t("Portfolios & assets")}</p>
              </div>
              <div className="rounded-xl border border-white/10 bg-white/5 p-3">
                <Activity size={20} className="mb-3 text-blue-300" />
                <p className="text-sm font-semibold text-white">{t("Events & proceeds")}</p>
              </div>
              <div className="rounded-xl border border-white/10 bg-white/5 p-3">
                <ReceiptText size={20} className="mb-3 text-blue-300" />
                <p className="text-sm font-semibold text-white">{t("Tax & traceability")}</p>
              </div>
            </div>
          </div>

          <div className="flex items-center gap-2 text-sm text-slate-400">
            <ShieldCheck size={17} />{t("Secure session authentication")}</div>
        </section>

        <section className="flex items-center justify-center bg-slate-50 px-5 py-10 sm:px-10">
          <div className="w-full max-w-md">
            <div className="mb-5 flex justify-end"><LanguageSwitcher /></div>
            <div className="mb-6 flex items-center gap-3 lg:hidden">
              <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-blue-600 text-white">
                <Wallet size={21} />
              </div>
              <span className="text-xl font-bold">LedgerFlow</span>
            </div>
            <div className="mb-8 lg:hidden">
              <p className="text-xs font-semibold uppercase tracking-[0.2em] text-blue-600">{t("Investment management platform")}</p>
              <h1 className="mt-3 text-2xl font-bold leading-tight tracking-tight text-slate-950">{t("Your investments. One complete view. More control.")}</h1>
              <p className="mt-3 text-sm leading-6 text-slate-600">{t("A unified workspace for portfolios, assets, financial events and tax controls—built around transparency and traceability.")}</p>
            </div>

            <div>
              <h2 className="text-3xl font-bold tracking-tight text-slate-950">{t("Welcome back")}</h2>
              <p className="mt-2 text-sm text-slate-500">{t("Sign in to continue to your workspace.")}</p>
            </div>

            <form onSubmit={submit} className="mt-8 space-y-5">
              {error && (
                <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
                  {t(error)}
                </div>
              )}

              <label className="block">
                <span className="mb-2 block text-sm font-medium text-slate-700">{t("Email")}</span>
                <div className="relative">
                  <Mail className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-400" size={19} />
                  <input
                    type="email"
                    autoComplete="email"
                    required
                    value={email}
                    onChange={event => setEmail(event.target.value)}
                    className="h-12 w-full rounded-xl border border-slate-300 bg-white pl-11 pr-4 outline-none transition focus:border-blue-500 focus:ring-4 focus:ring-blue-100"
                    placeholder="you@example.com"
                  />
                </div>
              </label>

              <label className="block">
                <span className="mb-2 block text-sm font-medium text-slate-700">{t("Password")}</span>
                <div className="relative">
                  <LockKeyhole className="absolute left-3.5 top-1/2 -translate-y-1/2 text-slate-400" size={19} />
                  <input
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="current-password"
                    required
                    value={password}
                    onChange={event => setPassword(event.target.value)}
                    className="h-12 w-full rounded-xl border border-slate-300 bg-white pl-11 pr-12 outline-none transition focus:border-blue-500 focus:ring-4 focus:ring-blue-100"
                    placeholder={t("Enter your password")}
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword(value => !value)}
                    className="absolute right-3 top-1/2 -translate-y-1/2 rounded-lg p-1 text-slate-400 hover:text-slate-700"
                    aria-label={showPassword ? t('Hide password') : t('Show password')}
                  >
                    {showPassword ? <EyeOff size={19} /> : <Eye size={19} />}
                  </button>
                </div>
              </label>

              <label className="flex items-center gap-2 text-sm text-slate-600">
                <input
                  type="checkbox"
                  checked={rememberMe}
                  onChange={event => setRememberMe(event.target.checked)}
                  className="h-4 w-4 rounded border-slate-300 accent-blue-600"
                />{t("Remember email")}</label>

              <button
                type="submit"
                disabled={submitting}
                className="h-12 w-full rounded-xl bg-blue-600 font-semibold text-white shadow-lg shadow-blue-600/20 transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {submitting ? t("Signing in...") : t("Sign in")}
              </button>
            </form>

            <div className="mt-5 flex flex-wrap justify-between gap-3 text-sm">
              <button
                type="button"
                onClick={() => onScreenChange('forgot')}
                className="text-slate-500 hover:text-slate-700"
              >{t("Forgot password?")}</button>

              <button
                type="button"
                onClick={() => onScreenChange('register')}
                className="font-semibold text-blue-600 hover:text-blue-700"
              >{t("Create account")}</button>
              <button
                type="button"
                onClick={() => onScreenChange('resend')}
                className="text-slate-500 hover:text-slate-700"
              >{t("Resend verification")}</button>
            </div>

            <div className="my-6 flex items-center gap-3 text-xs uppercase tracking-wider text-slate-400">
              <div className="h-px flex-1 bg-slate-200" />{t("or")}<div className="h-px flex-1 bg-slate-200" />
            </div>

            <button
              type="button"
              onClick={googleLogin}
              className="h-12 w-full rounded-xl border border-slate-300 bg-white font-semibold text-slate-700 transition hover:bg-slate-50"
            >{t("Continue with Google")}</button>
          </div>
        </section>
      </div>
    </main>
  )
}

function ForgotPasswordScreen({ onScreenChange }: { onScreenChange: (screen: AuthScreen) => void }) {
  const { t } = useI18n()
  const [email, setEmail] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setSubmitting(true)
    setError(null)
    setSuccess(null)
    try {
      const response = await apiFetch(`${API_BASE_URL}/api/auth/password/forgot`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email }),
      })
      if (!response.ok) throw new Error(await readApiError(response, 'Unable to request password reset.'))
      const data = await response.json() as { message?: string }
      setSuccess(data.message || 'If a verified account exists, a reset link has been sent.')
    } catch (requestError) {
      setError(requestError instanceof Error ? t(requestError.message) : 'Unable to request password reset.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-950 px-5 py-10">
      <div className="w-full max-w-md rounded-3xl bg-slate-50 p-6 shadow-2xl sm:p-9">
        <h1 className="text-3xl font-bold text-slate-950">{t("Reset your password")}</h1>
        <p className="mt-2 text-sm text-slate-500">{t("Enter your account email. If it is registered and verified, we will send a reset link.")}</p>
        <form onSubmit={submit} className="mt-7 space-y-5">
          {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{t(error)}</div>}
          {success && <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">{t(success)}</div>}
          <label className="block">
            <span className="mb-2 block text-sm font-medium text-slate-700">{t("Email")}</span>
            <input type="email" value={email} onChange={event => setEmail(event.target.value)} required maxLength={320} autoComplete="email"
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" />
          </label>
          <button type="submit" disabled={submitting} className="h-12 w-full rounded-xl bg-blue-600 font-semibold text-white disabled:opacity-60">
            {submitting ? t("Sending...") : t("Send reset link")}
          </button>
        </form>
        <button type="button" onClick={() => onScreenChange('login')} className="mt-6 text-sm font-semibold text-blue-600">{t("Back to sign in")}</button>
      </div>
    </main>
  )
}

function ResetPasswordScreen({ onGoToLogin }: { onGoToLogin: () => void }) {
  const { t } = useI18n()
  const token = useMemo(() => new URLSearchParams(window.location.search).get('token') ?? '', [])
  const [password, setPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setError(null)
    setSuccess(null)
    if (!token) { setError(t("This password reset link is missing its token.")); return }
    if (password !== confirmPassword) { setError(t("The passwords do not match.")); return }
    setSubmitting(true)
    try {
      const response = await apiFetch(`${API_BASE_URL}/api/auth/password/reset`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ token, newPassword: password }),
      })
      if (!response.ok) throw new Error(await readApiError(response, 'This reset link is invalid or expired.'))
      const data = await response.json() as { message?: string }
      setSuccess(data.message || 'Password successfully reset. You can now sign in.')
      setPassword('')
      setConfirmPassword('')
    } catch (resetError) {
      setError(resetError instanceof Error ? t(resetError.message) : 'Unable to reset password.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-950 px-5 py-10">
      <div className="w-full max-w-md rounded-3xl bg-slate-50 p-6 shadow-2xl sm:p-9">
        <h1 className="text-3xl font-bold text-slate-950">{t("Create a new password")}</h1>
        <p className="mt-2 text-sm text-slate-500">{t("Choose a password with at least 12 characters. This link can only be used once and expires after 30 minutes.")}</p>
        <form onSubmit={submit} className="mt-7 space-y-5">
          {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{t(error)}</div>}
          {success && <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">{t(success)}</div>}
          <label className="block">
            <span className="mb-2 block text-sm font-medium text-slate-700">{t("New password")}</span>
            <input type="password" value={password} onChange={event => setPassword(event.target.value)} required minLength={12} maxLength={72} autoComplete="new-password"
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" />
          </label>
          <label className="block">
            <span className="mb-2 block text-sm font-medium text-slate-700">{t("Confirm new password")}</span>
            <input type="password" value={confirmPassword} onChange={event => setConfirmPassword(event.target.value)} required minLength={12} maxLength={72} autoComplete="new-password"
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" />
          </label>
          <button type="submit" disabled={submitting || Boolean(success)} className="h-12 w-full rounded-xl bg-blue-600 font-semibold text-white disabled:opacity-60">
            {submitting ? t("Saving...") : t("Save new password")}
          </button>
        </form>
        <button type="button" onClick={onGoToLogin} className="mt-6 text-sm font-semibold text-blue-600">{t("Back to sign in")}</button>
      </div>
    </main>
  )
}

function ApplicationVersion() {
  const { t } = useI18n()

  return (
    <section aria-label={t("Application version")} className="mt-6 max-w-2xl rounded-2xl border border-slate-200 bg-white px-6 py-5 sm:px-8">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-sm font-semibold text-slate-900">{t("LedgerFlow version")}</h3>
          <p className="mt-1 text-xs text-slate-500">{t("Build and release information")}</p>
        </div>
        <span className="rounded-full bg-blue-50 px-3 py-1 text-sm font-semibold text-blue-700">{APP_VERSION}</span>
      </div>
      <dl className="mt-4 grid gap-3 border-t border-slate-100 pt-4 text-xs sm:grid-cols-2">
        <div>
          <dt className="text-slate-400">{t("Environment")}</dt>
          <dd className="mt-1 font-medium text-slate-700">{t(APP_ENVIRONMENT)}</dd>
        </div>
        <div>
          <dt className="text-slate-400">{t("Commit")}</dt>
          <dd className="mt-1 font-mono font-medium text-slate-700">{APP_COMMIT}</dd>
        </div>
      </dl>
    </section>
  )
}

function PasswordSettings() {
  const { t } = useI18n()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setError(null)
    setSuccess(null)
    if (newPassword !== confirmPassword) { setError(t("The new passwords do not match.")); return }
    setSubmitting(true)
    try {
      const response = await apiFetch(`${API_BASE_URL}/api/auth/password/change`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ currentPassword, newPassword }),
      })
      if (!response.ok) throw new Error(await readApiError(response, 'Unable to change password.'))
      const data = await response.json() as { message?: string }
      setSuccess(data.message || 'Password successfully changed.')
      setCurrentPassword('')
      setNewPassword('')
      setConfirmPassword('')
    } catch (changeError) {
      setError(changeError instanceof Error ? t(changeError.message) : 'Unable to change password.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <section className="max-w-2xl rounded-2xl border border-slate-200 bg-white p-6 sm:p-8">
      <div className="flex items-center gap-3">
        <div className="rounded-xl bg-blue-50 p-3 text-blue-600"><LockKeyhole size={22} /></div>
        <div><h3 className="text-lg font-bold text-slate-900">{t("Password and security")}</h3><p className="text-sm text-slate-500">{t("Change the password for your email and password account.")}</p></div>
      </div>
      <form onSubmit={submit} className="mt-7 space-y-5">
        {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{t(error)}</div>}
        {success && <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">{t(success)}</div>}
        <label className="block"><span className="mb-2 block text-sm font-medium text-slate-700">{t("Current password")}</span>
          <input type="password" value={currentPassword} onChange={event => setCurrentPassword(event.target.value)} required maxLength={72} autoComplete="current-password" className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" /></label>
        <label className="block"><span className="mb-2 block text-sm font-medium text-slate-700">{t("New password")}</span>
          <input type="password" value={newPassword} onChange={event => setNewPassword(event.target.value)} required minLength={12} maxLength={72} autoComplete="new-password" className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" /></label>
        <label className="block"><span className="mb-2 block text-sm font-medium text-slate-700">{t("Confirm new password")}</span>
          <input type="password" value={confirmPassword} onChange={event => setConfirmPassword(event.target.value)} required minLength={12} maxLength={72} autoComplete="new-password" className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" /></label>
        <button type="submit" disabled={submitting} className="h-12 rounded-xl bg-blue-600 px-6 font-semibold text-white disabled:opacity-60">{submitting ? t("Saving...") : t("Change password")}</button>
      </form>
    </section>
  )
}

function RegisterScreen({ onScreenChange }: { onScreenChange: (screen: AuthScreen) => void }) {
  const { t } = useI18n()
  const [name, setName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  const submit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    setSubmitting(true)
    setError(null)
    setSuccess(null)

    try {
      const response = await apiFetch(`${API_BASE_URL}/api/auth/register`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ name, email, password }),
      })

      if (!response.ok) {
        throw new Error(await readApiError(response, 'Unable to create account.'))
      }

      const data = await response.json() as { message?: string }
      setSuccess(data.message || 'Registration received. Check your email.')
      setPassword('')
    } catch (registerError) {
      setError(registerError instanceof Error ? t(registerError.message) : 'Unable to create account.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-950 px-5 py-10">
      <div className="w-full max-w-md rounded-3xl bg-slate-50 p-6 shadow-2xl sm:p-9">
        <div className="mb-8 flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-blue-600 text-white">
            <Wallet size={21} />
          </div>
          <span className="text-xl font-bold">LedgerFlow</span>
        </div>
        <h1 className="text-3xl font-bold text-slate-950">{t("Create account")}</h1>
        <p className="mt-2 text-sm text-slate-500">{t("Register and verify your email to sign in.")}</p>

        <form onSubmit={submit} className="mt-7 space-y-5">
          {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{t(error)}</div>}
          {success && <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">{t(success)}</div>}

          <label className="block">
            <span className="mb-2 block text-sm font-medium text-slate-700">{t("Name")}</span>
            <input value={name} onChange={event => setName(event.target.value)} required maxLength={150} autoComplete="name"
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" />
          </label>
          <label className="block">
            <span className="mb-2 block text-sm font-medium text-slate-700">{t("Email")}</span>
            <input type="email" value={email} onChange={event => setEmail(event.target.value)} required maxLength={320} autoComplete="email"
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" />
          </label>
          <label className="block">
            <span className="mb-2 block text-sm font-medium text-slate-700">{t("Password")}</span>
            <input type="password" value={password} onChange={event => setPassword(event.target.value)} required minLength={12} maxLength={72} autoComplete="new-password"
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" />
          </label>
          <button type="submit" disabled={submitting} className="h-12 w-full rounded-xl bg-blue-600 font-semibold text-white disabled:opacity-60">
            {submitting ? t("Creating account...") : t("Create account")}
          </button>
        </form>
        <button type="button" onClick={() => onScreenChange('login')} className="mt-6 text-sm font-semibold text-blue-600">{t("Back to sign in")}</button>
      </div>
    </main>
  )
}

function ResendVerificationScreen({ onScreenChange }: { onScreenChange: (screen: AuthScreen) => void }) {
  const { t } = useI18n()
  const [email, setEmail] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState<string | null>(null)

  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-950 px-5 py-10">
      <div className="w-full max-w-md rounded-3xl bg-slate-50 p-6 shadow-2xl sm:p-9">
        <h1 className="text-3xl font-bold text-slate-950">{t("Resend verification")}</h1>
        <p className="mt-2 text-sm text-slate-500">{t("Enter your email to receive a new verification link.")}</p>
        <form
          onSubmit={async event => {
            event.preventDefault()
            setSubmitting(true)
            setError(null)
            setSuccess(null)
            try {
              const response = await apiFetch(`${API_BASE_URL}/api/auth/resend-verification`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ email }),
              })
              if (!response.ok) throw new Error(await readApiError(response, 'Unable to resend verification email.'))
              const data = await response.json() as { message?: string }
              setSuccess(data.message || 'If an unverified account exists, a verification email has been sent.')
            } catch (resendError) {
              setError(resendError instanceof Error ? t(resendError.message) : 'Unable to resend verification email.')
            } finally {
              setSubmitting(false)
            }
          }}
          className="mt-7 space-y-5"
        >
          {error && <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">{t(error)}</div>}
          {success && <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">{t(success)}</div>}
          <label className="block">
            <span className="mb-2 block text-sm font-medium text-slate-700">{t("Email")}</span>
            <input type="email" value={email} onChange={event => setEmail(event.target.value)} required maxLength={320} autoComplete="email"
              className="h-12 w-full rounded-xl border border-slate-300 bg-white px-4 outline-none focus:border-blue-500 focus:ring-4 focus:ring-blue-100" />
          </label>
          <button type="submit" disabled={submitting} className="h-12 w-full rounded-xl bg-blue-600 font-semibold text-white disabled:opacity-60">
            {submitting ? t("Sending...") : t("Resend verification")}
          </button>
        </form>
        <button type="button" onClick={() => onScreenChange('login')} className="mt-6 text-sm font-semibold text-blue-600">{t("Back to sign in")}</button>
      </div>
    </main>
  )
}

function VerificationScreen({ onGoToLogin }: { onGoToLogin: () => void }) {
  const { t } = useI18n()
  const [status, setStatus] = useState<'loading' | 'success' | 'error'>('loading')
  const [message, setMessage] = useState('Verifying your email...')
  const token = useMemo(() => new URLSearchParams(window.location.search).get('token') ?? '', [])

  useEffect(() => {
    if (!token) {
      setStatus('error')
      setMessage(t("The verification link is missing its token."))
      return
    }

    let active = true
    apiFetch(`${API_BASE_URL}/api/auth/verify-email`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token }),
    }).then(async response => {
      if (!active) return
      if (response.ok) {
        setStatus('success')
        setMessage(await readApiError(response, 'Email successfully verified.'))
      } else {
        setStatus('error')
        setMessage(await readApiError(response, 'Invalid or expired verification link.'))
      }
    }).catch(() => {
      if (active) {
        setStatus('error')
        setMessage(t("Unable to verify email. Please try again."))
      }
    })

    return () => { active = false }
  }, [token])

  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-950 px-5">
      <div className="w-full max-w-md rounded-3xl bg-slate-50 p-8 text-center shadow-2xl">
        <h1 className="text-2xl font-bold text-slate-950">{t("Email verification")}</h1>
        <p className={`mt-5 text-sm ${status === 'error' ? 'text-red-700' : status === 'success' ? 'text-green-700' : 'text-slate-600'}`}>{status === 'loading' ? message : message}</p>
        {status !== 'loading' && (
          <button type="button" onClick={onGoToLogin} className="mt-7 h-12 w-full rounded-xl bg-blue-600 font-semibold text-white">{t("Go to sign in")}</button>
        )}
      </div>
    </main>
  )
}

function LedgerApp({ onLogout }: { onLogout: () => void }) {
  const { t } = useI18n()
  const [profile, setProfile] = useState<{ name: string | null; email: string | null } | null>(null)
  useEffect(() => {
    let active = true
    apiFetch(`${API_BASE_URL}/api/auth/profile`)
      .then(response => response.ok ? response.json() : null)
      .then(data => { if (active) setProfile(data) })
      .catch(() => { if (active) setProfile(null) })
    return () => { active = false }
  }, [])
  const initials = profileInitials(profile?.name, profile?.email)
  const [accounts, setAccounts] = useState<Account[]>([])
  const [institutions, setInstitutions] = useState<FinancialInstitution[]>([])
  const [loadingAccounts, setLoadingAccounts] = useState(true)
  const [accountsError, setAccountsError] = useState<string | null>(null)

  const [transactions, setTransactions] = useState<Transfer[]>([])
  const [dashboardTransfers, setDashboardTransfers] = useState<Transfer[]>([])
  const [totalTransactions, setTotalTransactions] = useState(0)
  const [totalPages, setTotalPages] = useState(0)
  const [currentPage, setCurrentPage] = useState(0)
  const [loadingTransactions, setLoadingTransactions] = useState(true)
  const [transactionsError, setTransactionsError] = useState<string | null>(null)
  const [dashboardTransactionsError, setDashboardTransactionsError] =
    useState<string | null>(null)
  const [transactionSearch, setTransactionSearch] = useState('')

  const [activeSection, setActiveSection] = useState<Section>('Dashboard')
  const [globalSearch, setGlobalSearch] = useState('')
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)

  const [showCreateAccount, setShowCreateAccount] = useState(false)
  const [creatingAccount, setCreatingAccount] = useState(false)
  const [createAccountError, setCreateAccountError] = useState<string | null>(null)
  const [successMessage, setSuccessMessage] = useState<string | null>(null)

  const [accountNumber, setAccountNumber] = useState('')
  const [accountHolder, setAccountHolder] = useState('')
  const [initialBalance, setInitialBalance] = useState('0.00')
  const [selectedInstitutionId, setSelectedInstitutionId] = useState('')
  const [accountCurrency, setAccountCurrency] = useState('BRL')
  const [accountType, setAccountType] = useState<CreateAccountRequest['accountType']>('CHECKING')

  const refreshInstitutions = useCallback(async () => {
    const response = await apiFetch(API_BASE_URL + '/api/institutions')
    if (!response.ok) throw new Error('Failed to load financial institutions: HTTP ' + response.status)
    const data: FinancialInstitution[] = await response.json()
    setInstitutions(data)
    setSelectedInstitutionId(current => data.some(item => item.id === current) ? current : '')
  }, [])

  const refreshAccounts = useCallback(async () => {
    setLoadingAccounts(true)
    setAccountsError(null)

    try {
      const response = await apiFetch(`${API_BASE_URL}/api/accounts`)

      if (!response.ok) {
        throw new Error(`Failed to load accounts: HTTP ${response.status}`)
      }

      const data: Account[] = await response.json()
      setAccounts(data)
    } catch (error) {
      const message = error instanceof Error ? t(error.message)
        : 'An unexpected error occurred.'

      setAccountsError(message)
      throw error
    } finally {
      setLoadingAccounts(false)
    }
  }, [])

  const loadTransactions = useCallback(async (page: number) => {
    setLoadingTransactions(true)
    setTransactionsError(null)

    try {
      const params = new URLSearchParams({
        page: String(page),
        size: String(TRANSACTIONS_PAGE_SIZE),
        sort: 'createdAt,desc',
      })

      const response = await apiFetch(
        `${API_BASE_URL}/api/transfers?${params.toString()}`,
      )

      if (!response.ok) {
        throw new Error(`Failed to load transactions: HTTP ${response.status}`)
      }

      const data: TransferPage = await response.json()

      setTransactions(data.content ?? [])
      setTotalTransactions(data.totalElements ?? 0)
      setTotalPages(data.totalPages ?? 0)
      setCurrentPage(data.number ?? page)
    } catch (error) {
      setTransactionsError(
        error instanceof Error ? t(error.message)
          : 'An unexpected error occurred.',
      )
    } finally {
      setLoadingTransactions(false)
    }
  }, [])

  const loadDashboardTransfers = useCallback(async () => {
    setDashboardTransactionsError(null)

    try {
      const params = new URLSearchParams({
        page: '0',
        size: String(DASHBOARD_PAGE_SIZE),
        sort: 'createdAt,desc',
      })

      const response = await apiFetch(
        `${API_BASE_URL}/api/transfers?${params.toString()}`,
      )

      if (!response.ok) {
        throw new Error(`Failed to load dashboard transactions: HTTP ${response.status}`)
      }

      const data: TransferPage = await response.json()
      setDashboardTransfers(data.content ?? [])
    } catch (error) {
      setDashboardTransactionsError(
        error instanceof Error ? t(error.message)
          : 'An unexpected error occurred.',
      )
    }
  }, [])

  const refreshTransactionData = useCallback(async () => {
    await Promise.all([
      loadTransactions(0),
      loadDashboardTransfers(),
    ])
  }, [loadTransactions, loadDashboardTransfers])

  useEffect(() => {
    refreshAccounts().catch(() => undefined)
    refreshInstitutions().catch(error => setCreateAccountError(error instanceof Error ? t(error.message) : 'Unable to load institutions.'))
    refreshTransactionData()
  }, [refreshAccounts, refreshInstitutions, refreshTransactionData])

  const totalBalance = useMemo(
    () => accounts.filter(account => account.currency === 'BRL').reduce((total, account) => total + account.balance, 0),
    [accounts],
  )

  const dashboardVolume = useMemo(
    () => dashboardTransfers.reduce(
      (total, transfer) => total + transfer.amount,
      0,
    ),
    [dashboardTransfers],
  )

  const outgoingVolume = useMemo(
    () => dashboardTransfers.reduce(
      (total, transfer) => total + transfer.amount,
      0,
    ),
    [dashboardTransfers],
  )

  const incomingVolume = outgoingVolume

  const dailyTransactions = useMemo(() => {
    const days: { label: string; date: string; total: number }[] = []

    for (let offset = 6; offset >= 0; offset--) {
      const date = new Date()
      date.setHours(0, 0, 0, 0)
      date.setDate(date.getDate() - offset)

      const nextDate = new Date(date)
      nextDate.setDate(nextDate.getDate() + 1)

      const total = dashboardTransfers
        .filter(transfer => {
          const createdAt = new Date(transfer.createdAt)
          return createdAt >= date && createdAt < nextDate
        })
        .reduce((sum, transfer) => sum + transfer.amount, 0)

      days.push({
        label: date.toLocaleDateString(getIntlLocale(), { weekday: 'short' }),
        date: date.toISOString(),
        total,
      })
    }

    return days
  }, [dashboardTransfers])

  const maxDailyVolume = Math.max(
    ...dailyTransactions.map(day => day.total),
    1,
  )

  const filteredTransactions = useMemo(() => {
    const search = transactionSearch.trim().toLowerCase()

    if (!search) return transactions

    return transactions.filter(transfer => [
      transfer.sourceAccountNumber,
      transfer.sourceAccountHolder,
      transfer.destinationAccountNumber,
      transfer.destinationAccountHolder,
      transfer.id,
    ].some(value => value?.toLowerCase().includes(search)))
  }, [transactions, transactionSearch])

  async function handleCreateAccount(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setCreatingAccount(true)
    setCreateAccountError(null)
    setSuccessMessage(null)

    const requestBody: CreateAccountRequest = {
      accountNumber: accountNumber.trim(),
      accountHolder: accountHolder.trim(),
      initialBalance: Number(initialBalance),
      institutionId: selectedInstitutionId,
      currency: accountCurrency,
      accountType,
    }

    try {
      const response = await apiFetch(`${API_BASE_URL}/api/accounts`, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
        },
        body: JSON.stringify(requestBody),
      })

      if (!response.ok) {
        let message = `Unable to create account: HTTP ${response.status}`

        try {
          const errorBody = await response.json()
          if (errorBody.message) {
            message = errorBody.message
          }
        } catch {
          // Keep the HTTP status message.
        }

        throw new Error(message)
      }

      const createdAccount: Account = await response.json()

      setAccounts(currentAccounts => [
        createdAccount,
        ...currentAccounts,
      ])

      setAccountNumber('')
      setAccountHolder('')
      setInitialBalance('0.00')
      setAccountCurrency('BRL')
      setAccountType('CHECKING')
      setShowCreateAccount(false)
      setSuccessMessage('Account created successfully.')
    } catch (error) {
      setCreateAccountError(
        error instanceof Error ? t(error.message)
          : 'An unexpected error occurred.',
      )
    } finally {
      setCreatingAccount(false)
    }
  }

  function openCreateAccountModal() {
    setCreateAccountError(null)
    setSuccessMessage(null)
    setShowCreateAccount(true)
  }

  function closeCreateAccountModal() {
    if (creatingAccount) return

    setShowCreateAccount(false)
    setCreateAccountError(null)
  }

  function navigateTo(section: Section) {
    setActiveSection(section)
    setSuccessMessage(null)
    setMobileMenuOpen(false)
  }

  const navigationItems: {
    label: Section
    icon: ReactNode
  }[] = [
    { label: 'Dashboard', icon: <LayoutDashboard size={19} /> },
    { label: 'Accounts', icon: <Wallet size={19} /> },
    { label: 'Transfers', icon: <ArrowLeftRight size={19} /> },
    { label: 'Portfolios', icon: <BriefcaseBusiness size={19} /> },
    { label: 'Historical snapshots', icon: <History size={19} /> },
    { label: 'Market Data', icon: <Database size={19} /> },
    { label: 'Tax & Redemptions', icon: <ReceiptText size={19} /> },
    { label: 'Transactions', icon: <History size={19} /> },
    { label: 'Support', icon: <LifeBuoy size={19} /> },
  ]

  const intelligenceItems: { label: 'Assistant' | 'Smart Import'; icon: ReactNode }[] = [
    { label: 'Assistant', icon: <Sparkles size={19} /> },
    { label: 'Smart Import', icon: <FileUp size={19} /> },
  ]

  const pageDescriptions: Record<Section, string> = {
    Dashboard: "Welcome back! Here's your financial overview.",
    Accounts: 'Manage accounts registered in LedgerFlow.',
    Transfers: 'Move funds securely between accounts.',
    Portfolios: 'Manage investment portfolios, instruments, operations and positions.',
    'Historical snapshots': 'Review daily position history, inspect data quality and run manual recalculations.',
    'Market Data': 'Import official market data and review provider execution history.',
    'Tax & Redemptions': 'Manage fund tax rules, come-cotas, redemption strategies and tax previews.',
    Assistant: 'Ask questions about your portfolio, market indicators and financial documents.',
    Support: 'Ask the support assistant or send a reviewed email to the LedgerFlow team.',
    'Smart Import': 'Extract and review financial data from statements and documents.',
    Transactions: 'Review financial activities.',
    Settings: 'Manage your platform preferences.',
  }

  const globalSearchSections: Section[] = [
    'Dashboard', 'Accounts', 'Transfers', 'Portfolios', 'Historical snapshots', 'Market Data', 'Tax & Redemptions',
    'Transactions', 'Assistant', 'Support', 'Smart Import', 'Settings',
  ]
  const globalSearchResults = globalSearch.trim()
    ? globalSearchSections.filter(section =>
        `${t(section)} ${t(pageDescriptions[section])}`.toLocaleLowerCase().includes(globalSearch.trim().toLocaleLowerCase()))
    : []
  function submitGlobalSearch(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (globalSearchResults[0]) {
      navigateTo(globalSearchResults[0])
      setGlobalSearch('')
    }
  }

  function renderAccountsTable() {
    return (
      <section className="min-w-0 overflow-hidden rounded-2xl border border-slate-200 bg-white">
        <div className="flex flex-wrap items-center justify-between gap-4 p-4 sm:p-6">
          <div>
            <h3 className="text-lg font-bold">{t("Accounts")}</h3>
            <p className="mt-1 text-sm text-slate-500">{t("Accounts retrieved from the LedgerFlow API")}</p>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <span className="rounded-lg bg-blue-50 px-3 py-2 text-xs font-semibold text-blue-700">{t("Live API data")}</span>

            <button
              onClick={openCreateAccountModal}
              className="flex min-h-11 items-center gap-2 rounded-xl bg-blue-600 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-blue-700"
            >
              <Plus size={17} />{t("New Account")}</button>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-[620px] text-left">
            <thead className="bg-slate-50 text-xs uppercase text-slate-500">
              <tr>
                <th className="px-6 py-4">{t("Account holder")}</th>
                <th className="px-6 py-4">{t("Account number")}</th>
                <th className="px-6 py-4">{t("Institution")}</th>
                <th className="px-6 py-4">{t("Currency")}</th>
                <th className="px-6 py-4">{t("Balance")}</th>
                <th className="px-6 py-4">{t("Created at")}</th>
              </tr>
            </thead>

            <tbody>
              {loadingAccounts && (
                <tr>
                  <td colSpan={6} className="px-6 py-8 text-center text-sm text-slate-500">{t("Loading accounts...")}</td>
                </tr>
              )}

              {accountsError && (
                <tr>
                  <td colSpan={6} className="px-6 py-8 text-center text-sm text-red-600">
                    {t(accountsError)}
                  </td>
                </tr>
              )}

              {!loadingAccounts && !accountsError && accounts.length === 0 && (
                <tr>
                  <td colSpan={6} className="px-6 py-8 text-center text-sm text-slate-500">{t("No accounts registered yet.")}</td>
                </tr>
              )}

              {!loadingAccounts && !accountsError && accounts.map(account => (
                <tr
                  key={account.id}
                  className="border-t border-slate-100 hover:bg-slate-50"
                >
                  <td className="px-6 py-4 text-sm font-semibold">
                    {account.accountHolder}
                  </td>
                  <td className="px-6 py-4 text-sm text-slate-500">
                    {account.accountNumber}
                  </td>
                  <td className="px-6 py-4 text-sm text-slate-600">{account.institutionName}{account.compeCode ? " · " + account.compeCode : ""}</td>
                  <td className="px-6 py-4 text-sm text-slate-600">{account.currency} · {t(account.accountType)}</td>
                  <td className="px-6 py-4 text-sm font-semibold">
                    {formatCurrency(account.balance)}
                  </td>
                  <td className="px-6 py-4 text-sm text-slate-500">
                    {new Date(account.createdAt).toLocaleDateString(getIntlLocale())}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
    )
  }

  function renderTransactionCards(items: Transfer[]) {
    return (
      <div className="space-y-3 md:hidden">
        {items.map(transfer => (
          <article
            key={transfer.id}
            className="rounded-xl border border-slate-200 bg-white p-4"
          >
            <div className="flex items-start justify-between gap-3">
              <div className="min-w-0">
                <p className="text-xs text-slate-400">
                  {formatDate(transfer.createdAt)}
                </p>
                <p className="mt-1 break-all text-sm font-semibold text-slate-900">
                  {transfer.sourceAccountHolder}
                </p>
                <p className="text-xs text-slate-500">{t("Account")} {transfer.sourceAccountNumber}
                </p>
              </div>

              <div className="shrink-0 text-right">
                <p className="text-sm font-bold text-slate-900">
                  {formatCurrency(transfer.amount)}
                </p>
                <span className="mt-1 inline-block rounded-full bg-blue-50 px-2 py-1 text-xs font-medium text-blue-700">{t("Transfer")}</span>
              </div>
            </div>

            <div className="my-3 flex items-center gap-2 border-y border-slate-100 py-3">
              <ArrowDownLeft size={16} className="shrink-0 text-blue-600" />
              <div className="min-w-0">
                <p className="break-words text-sm font-semibold text-slate-800">
                  {transfer.destinationAccountHolder}
                </p>
                <p className="text-xs text-slate-500">{t("Account")} {transfer.destinationAccountNumber}
                </p>
              </div>
            </div>

            <p className="break-all text-[11px] text-slate-400">{t("ID:")} {transfer.id}
            </p>
          </article>
        ))}
      </div>
    )
  }

  function renderTransactionsTable(items: Transfer[]) {
    return (
      <div className="hidden overflow-x-auto md:block">
        <table className="w-full min-w-[850px] text-left">
          <thead className="bg-slate-50 text-xs uppercase text-slate-500">
            <tr>
              <th className="px-5 py-4">{t("Date")}</th>
              <th className="px-5 py-4">{t("From")}</th>
              <th className="px-5 py-4">{t("To")}</th>
              <th className="px-5 py-4 text-right">{t("Amount")}</th>
              <th className="px-5 py-4">{t("Transaction ID")}</th>
            </tr>
          </thead>

          <tbody>
            {items.map(transfer => (
              <tr
                key={transfer.id}
                className="border-t border-slate-100 hover:bg-slate-50"
              >
                <td className="whitespace-nowrap px-5 py-4 text-sm text-slate-500">
                  {formatDate(transfer.createdAt)}
                </td>

                <td className="px-5 py-4">
                  <p className="text-sm font-semibold">
                    {transfer.sourceAccountHolder}
                  </p>
                  <p className="text-xs text-slate-500">
                    {transfer.sourceAccountNumber}
                  </p>
                </td>

                <td className="px-5 py-4">
                  <p className="text-sm font-semibold">
                    {transfer.destinationAccountHolder}
                  </p>
                  <p className="text-xs text-slate-500">
                    {transfer.destinationAccountNumber}
                  </p>
                </td>

                <td className="whitespace-nowrap px-5 py-4 text-right text-sm font-bold">
                  {formatCurrency(transfer.amount)}
                </td>

                <td className="max-w-[180px] truncate px-5 py-4 text-xs text-slate-400">
                  {transfer.id}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    )
  }

  function renderTransactions() {
    return (
      <div className="min-w-0 space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h3 className="text-xl font-bold">{t("Transaction History")}</h3>
            <p className="mt-1 text-sm text-slate-500">{t("All transfers recorded by LedgerFlow.")}</p>
          </div>

          <button
            onClick={() => {
              loadTransactions(currentPage)
              loadDashboardTransfers()
            }}
            disabled={loadingTransactions}
            className="flex min-h-10 items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-semibold text-slate-600 transition hover:bg-slate-50 disabled:opacity-50"
          >
            <RefreshCw size={16} className={loadingTransactions ? 'animate-spin' : ''} />{t("Refresh")}</button>
        </div>

        <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
          <div className="flex flex-col gap-4 border-b border-slate-100 p-4 sm:flex-row sm:items-center sm:justify-between sm:p-6">
            <div>
              <h4 className="font-bold">{t("Transfers")}</h4>
              <p className="mt-1 text-xs text-slate-500">
                {totalTransactions} {t("transaction(s) recorded")}</p>
            </div>

            <div className="relative w-full sm:max-w-xs">
              <Search
                size={17}
                className="absolute left-3 top-1/2 -translate-y-1/2 text-slate-400"
              />
              <input
                type="search"
                value={transactionSearch}
                onChange={event => setTransactionSearch(event.target.value)}
                placeholder={t("Search accounts or holders...")}
                className="min-h-11 w-full rounded-xl border border-slate-200 bg-white py-2 pl-10 pr-3 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
              />
            </div>
          </div>

          {loadingTransactions && (
            <div className="flex min-h-48 items-center justify-center gap-3 text-sm text-slate-500">
              <RefreshCw size={18} className="animate-spin" />{t("Loading transactions...")}</div>
          )}

          {!loadingTransactions && transactionsError && (
            <div className="p-8 text-center">
              <p className="font-semibold text-red-600">{t("Unable to load transactions")}</p>
              <p className="mt-2 break-words text-sm text-slate-500">
                {t(transactionsError)}
              </p>
              <button
                onClick={() => loadTransactions(currentPage)}
                className="mt-4 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-700"
              >{t("Try again")}</button>
            </div>
          )}

          {!loadingTransactions && !transactionsError && filteredTransactions.length === 0 && (
            <div className="flex min-h-48 flex-col items-center justify-center p-6 text-center">
              <History size={32} className="text-slate-300" />
              <p className="mt-3 font-semibold text-slate-700">
                {transactions.length === 0
                  ? t("No transactions yet")
                  : t("No matching transactions")}
              </p>
              <p className="mt-1 text-sm text-slate-500">
                {transactions.length === 0
                  ? t("Transfers will appear here after they are created.")
                  : t("Try another account number or holder name.")}
              </p>
            </div>
          )}

          {!loadingTransactions && !transactionsError && filteredTransactions.length > 0 && (
            <>
              {renderTransactionCards(filteredTransactions)}
              {renderTransactionsTable(filteredTransactions)}
            </>
          )}

          {!loadingTransactions && !transactionsError && totalTransactions > 0 && (
            <div className="flex flex-col gap-3 border-t border-slate-100 p-4 sm:flex-row sm:items-center sm:justify-between sm:px-6">
              <p className="text-center text-xs text-slate-500 sm:text-left">{t("Page")} {currentPage + 1} {t("of")} {Math.max(totalPages, 1)}
                {' · '}
                {totalTransactions} {t("total transactions")}</p>

              <div className="flex items-center justify-center gap-2">
                <button
                  onClick={() => loadTransactions(currentPage - 1)}
                  disabled={currentPage <= 0 || loadingTransactions}
                  className="flex min-h-10 items-center gap-1 rounded-lg border border-slate-200 px-3 text-sm font-medium text-slate-600 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40"
                >
                  <ChevronLeft size={16} />{t("Previous")}</button>

                <button
                  onClick={() => loadTransactions(currentPage + 1)}
                  disabled={currentPage + 1 >= totalPages || loadingTransactions}
                  className="flex min-h-10 items-center gap-1 rounded-lg border border-slate-200 px-3 text-sm font-medium text-slate-600 hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40"
                >{t("Next")}<ChevronRight size={16} />
                </button>
              </div>
            </div>
          )}
        </section>
      </div>
    )
  }

  function renderDashboard() {
    return (
      <div className="min-w-0 space-y-6 sm:space-y-8">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h3 className="text-xl font-bold">{t("Financial Overview")}</h3>
            <p className="mt-1 text-sm text-slate-500">{t("Monitor your platform's performance.")}</p>
          </div>

          <ApiStatus
            loading={loadingAccounts || loadingTransactions}
            error={accountsError || dashboardTransactionsError}
          />
        </div>

        <section className="grid min-w-0 grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
          <MetricCard
            title={t("Total Balance")}
            value={
              loadingAccounts
                ? t('Loading...')
                : accountsError
                  ? t('Unavailable')
                  : formatCurrency(totalBalance)
            }
            description={t("BRL accounts only")}
            icon={<Wallet size={21} />}
          />

          <MetricCard
            title={t("Total Accounts")}
            value={
              loadingAccounts
                  ? t('Loading...')
                : accountsError
                    ? t('Unavailable')
                  : String(accounts.length)
            }
            description={t("Registered accounts")}
            icon={<Users size={21} />}
          />

          <MetricCard
            title={t("Transactions")}
            value={
              loadingTransactions
                ? t('Loading...')
                : transactionsError
                  ? t('Unavailable')
                  : String(totalTransactions)
            }
            description={t("Total recorded transfers")}
            icon={<ArrowLeftRight size={21} />}
          />

          <MetricCard
            title={t("Processed Volume")}
            value={
              dashboardTransactionsError
                ? t('Unavailable')
                : formatCurrency(dashboardVolume)
            }
            description={t("Latest {{count}} transfers loaded")}
            descriptionValues={{ count: DASHBOARD_PAGE_SIZE }}
            icon={<Activity size={21} />}
          />
        </section>

        <section className="grid min-w-0 grid-cols-1 gap-4 xl:grid-cols-3 sm:gap-6">
          <div className="min-w-0 rounded-2xl border border-slate-200 bg-white p-4 sm:p-6 xl:col-span-2">
            <div className="mb-6">
              <h3 className="text-lg font-bold">{t("Transaction Overview")}</h3>
              <p className="mt-1 text-sm text-slate-500">{t("Transfer volume over the last seven days.")}</p>
            </div>

            {dashboardTransactionsError ? (
              <div className="flex min-h-48 items-center justify-center text-center text-sm text-red-600">
                {t(dashboardTransactionsError)}
              </div>
            ) : dashboardTransfers.length === 0 ? (
              <div className="flex min-h-48 flex-col items-center justify-center rounded-xl bg-slate-50">
                <Activity size={32} className="text-slate-300" />
                <p className="mt-3 text-sm font-medium text-slate-500">{t("No transaction data available")}</p>
                <p className="mt-1 text-xs text-slate-400">{t("Create a transfer to see your activity.")}</p>
              </div>
            ) : (
              <div className="flex h-52 items-end justify-around gap-2 border-b border-slate-100 px-1 pt-4">
                {dailyTransactions.map(day => (
                  <div
                    key={day.date}
                    className="flex h-full min-w-0 flex-1 flex-col items-center justify-end gap-2"
                    title={`${day.label}: ${formatCurrency(day.total)}`}
                  >
                    <div className="flex h-full w-full items-end justify-center">
                      <div
                        className="w-full max-w-10 rounded-t-lg bg-blue-500 transition-all"
                        style={{
                          height: `${Math.max(
                            day.total > 0 ? (day.total / maxDailyVolume) * 100 : 0,
                            day.total > 0 ? 5 : 0,
                          )}%`,
                        }}
                      />
                    </div>
                    <span className="text-xs text-slate-500">
                      {day.label}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="min-w-0 rounded-2xl bg-slate-950 p-4 text-white sm:p-6">
            <div className="flex items-center justify-between">
              <h3 className="font-semibold">{t("Cash Flow")}</h3>
              <ArrowLeftRight size={21} className="text-slate-400" />
            </div>

            <div className="mt-7 space-y-5">
              <div>
                <div className="flex items-center gap-2 text-sm text-slate-300">
                  <ArrowUpRight size={17} className="text-red-400" />{t("Outgoing transfers")}</div>
                <p className="mt-2 break-words text-xl font-bold sm:text-2xl">
                  {formatCurrency(outgoingVolume)}
                </p>
              </div>

              <div className="border-t border-slate-800 pt-5">
                <div className="flex items-center gap-2 text-sm text-slate-300">
                  <ArrowDownLeft size={17} className="text-green-400" />{t("Incoming transfers")}</div>
                <p className="mt-2 break-words text-xl font-bold sm:text-2xl">
                  {formatCurrency(incomingVolume)}
                </p>
              </div>

              <p className="border-t border-slate-800 pt-4 text-xs leading-relaxed text-slate-400">{t("Based on the latest")} {DASHBOARD_PAGE_SIZE} {t("transfers loaded. Each transfer is counted once in each direction.")}</p>
            </div>
          </div>
        </section>

        {renderAccountsTable()}

        <section className="min-w-0 overflow-hidden rounded-2xl border border-slate-200 bg-white">
          <div className="flex flex-wrap items-center justify-between gap-3 p-4 sm:p-6">
            <div>
              <h3 className="text-lg font-bold">{t("Recent Transactions")}</h3>
              <p className="mt-1 text-sm text-slate-500">{t("Latest financial activities")}</p>
            </div>

            <button
              onClick={() => navigateTo('Transactions')}
              className="text-sm font-semibold text-blue-600 hover:text-blue-700"
            >{t("View all")}</button>
          </div>

          {transactionsError ? (
            <p className="border-t border-slate-100 p-6 text-center text-sm text-red-600">
              {t(transactionsError)}
            </p>
          ) : transactions.length === 0 && !loadingTransactions ? (
            <div className="flex flex-col items-center justify-center border-t border-slate-100 py-10">
              <History size={30} className="text-slate-300" />
              <p className="mt-3 text-sm font-medium text-slate-500">{t("No transactions available")}</p>
              <p className="mt-1 text-xs text-slate-400">{t("New transfers will appear here.")}</p>
            </div>
          ) : (
            <div className="divide-y divide-slate-100">
              {transactions.slice(0, 5).map(transfer => (
                <div
                  key={transfer.id}
                  className="flex flex-wrap items-center justify-between gap-3 px-4 py-4 sm:px-6"
                >
                  <div className="flex min-w-0 items-center gap-3">
                    <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-blue-50 text-blue-600">
                      <ArrowLeftRight size={19} />
                    </div>
                    <div className="min-w-0">
                      <p className="truncate text-sm font-semibold">
                        {transfer.sourceAccountHolder}
                        {' → '}
                        {transfer.destinationAccountHolder}
                      </p>
                      <p className="mt-1 text-xs text-slate-500">
                        {formatShortDate(transfer.createdAt)}
                      </p>
                    </div>
                  </div>

                  <p className="shrink-0 text-sm font-bold">
                    {formatCurrency(transfer.amount)}
                  </p>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>
    )
  }

  function renderContent() {
    switch (activeSection) {
      case 'Dashboard':
        return renderDashboard()

      case 'Accounts':
        return (
          <div className="space-y-6">
            <div>
              <h3 className="text-xl font-bold">{t("Accounts")}</h3>
              <p className="mt-1 text-sm text-slate-500">{t("View and create LedgerFlow accounts.")}</p>
            </div>
            <ApiStatus loading={loadingAccounts} error={accountsError} />
            {renderAccountsTable()}
          </div>
        )

      case 'Transfers':
        return (
          <Transfers
            accounts={accounts}
            apiBaseUrl={API_BASE_URL}
            onTransferSuccess={async () => {
              await Promise.all([
                refreshAccounts(),
                refreshTransactionData(),
              ])
            }}
          />
        )

      case 'Portfolios':
        return <PortfolioWorkspace apiBaseUrl={API_BASE_URL} onSuccess={setSuccessMessage} />

      case 'Historical snapshots':
        return <HistoricalSnapshots apiBaseUrl={API_BASE_URL} />

      case 'Market Data':
        return <MarketDataImportCenter />

      case 'Tax & Redemptions':
        return <FundTaxSection apiBaseUrl={API_BASE_URL} />

      case 'Assistant':
        return <Assistant apiBaseUrl={API_BASE_URL} />

      case 'Support':
        return <Support apiBaseUrl={API_BASE_URL} />

      case 'Smart Import':
        return <SmartImport apiBaseUrl={API_BASE_URL} />

      case 'Transactions':
        return renderTransactions()

      case 'Settings':
        return <><PasswordSettings /><ApplicationVersion /></>
    }
  }

  return (
    <div className="flex min-h-screen w-full overflow-x-hidden bg-slate-100 text-slate-900">
      {mobileMenuOpen && (
        <button
          type="button"
          aria-label={t("Close navigation menu")}
          className="fixed inset-0 z-40 bg-slate-950/60 md:hidden"
          onClick={() => setMobileMenuOpen(false)}
        />
      )}

      <aside
        id="main-navigation"
        className={`fixed inset-y-0 left-0 z-50 flex min-h-screen w-72 shrink-0 flex-col bg-slate-950 text-white shadow-2xl transition-transform duration-300 md:static md:z-auto md:min-h-screen md:w-64 md:translate-x-0 md:shadow-none ${
          mobileMenuOpen ? 'translate-x-0' : '-translate-x-full'
        }`}
      >
        <div className="border-b border-slate-800 p-5 sm:p-7">
          <div className="flex items-center justify-between gap-3">
            <div className="flex min-w-0 items-center gap-3">
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-blue-600">
                <Wallet size={22} />
              </div>
              <div className="min-w-0">
                <h1 className="text-xl font-bold">LedgerFlow</h1>
                <p className="text-xs text-slate-400">{t("Financial Platform")}</p>
              </div>
            </div>

            <button
              type="button"
              onClick={() => setMobileMenuOpen(false)}
              className="rounded-lg p-2 text-slate-400 hover:bg-slate-800 hover:text-white md:hidden"
              aria-label={t("Close menu")}
            >
              <X size={21} />
            </button>
          </div>
        </div>

        <nav className="flex-1 overflow-y-auto p-4">
          <p className="mb-3 px-3 text-xs uppercase tracking-wider text-slate-500">{t("Workspace")}</p>

          <div className="space-y-2">
            {navigationItems.map(item => (
              <button
                key={item.label}
                onClick={() => navigateTo(item.label)}
                className={`flex min-h-11 w-full items-center gap-3 rounded-xl px-4 py-3 text-left transition ${
                  activeSection === item.label
                    ? 'bg-blue-600 text-white'
                    : 'text-slate-400 hover:bg-slate-800 hover:text-white'
                }`}
              >
                {item.icon}
                {t(item.label)}
              </button>
            ))}
          </div>

          <p className="mb-3 mt-8 px-3 text-xs uppercase tracking-wider text-slate-500">{t("Intelligence")}</p>
          <div className="space-y-2">
            {intelligenceItems.map(item => (
              <button
                key={item.label}
                onClick={() => navigateTo(item.label)}
                className={`flex min-h-11 w-full items-center gap-3 rounded-xl px-4 py-3 text-left transition ${
                  activeSection === item.label
                    ? 'bg-blue-600 text-white'
                    : 'text-slate-400 hover:bg-slate-800 hover:text-white'
                }`}
              >
                {item.icon}
                {t(item.label)}
              </button>
            ))}
          </div>

          <p className="mb-3 mt-10 px-3 text-xs uppercase tracking-wider text-slate-500">{t("System")}</p>

          <button
            onClick={() => navigateTo('Settings')}
            className={`flex min-h-11 w-full items-center gap-3 rounded-xl px-4 py-3 text-left transition ${
              activeSection === 'Settings'
                ? 'bg-blue-600 text-white'
                : 'text-slate-400 hover:bg-slate-800 hover:text-white'
            }`}
          >
            <Settings size={19} />{t("Settings")}</button>
        </nav>

        <div className="border-t border-slate-800 p-5">
          <p className="text-sm font-medium">{t("LedgerFlow Demo")}</p>
          <p className="mt-1 text-xs text-slate-500">{t("Development environment")}</p>
          <button
            type="button"
            onClick={onLogout}
            className="mt-4 flex min-h-11 w-full items-center gap-3 rounded-xl px-4 py-3 text-left text-slate-400 transition hover:bg-slate-800 hover:text-white"
          >
            <LogOut size={19} />{t("Log out")}</button>
        </div>
      </aside>

      <main className="min-w-0 flex-1">
        <header className="flex min-w-0 items-center justify-between gap-3 border-b border-slate-200 bg-white px-4 py-4 sm:px-6 lg:px-8">
          <div className="flex min-w-0 items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              className="shrink-0 rounded-xl border border-slate-200 p-2 text-slate-600 transition hover:bg-slate-100 md:hidden"
              aria-label={t("Open navigation menu")}
              aria-expanded={mobileMenuOpen}
              aria-controls="main-navigation"
            >
              <Menu size={21} />
            </button>

            <div className="min-w-0">
              <h2 className="truncate text-xl font-bold sm:text-2xl">
                {t(activeSection)}
              </h2>
              <p className="mt-1 hidden text-sm text-slate-500 sm:block">
                {t(pageDescriptions[activeSection])}
              </p>
            </div>
          </div>

          <div className="flex shrink-0 items-center gap-2 sm:gap-5">
            <div className="relative hidden lg:block">
              <form onSubmit={submitGlobalSearch} className="flex items-center gap-2 rounded-xl bg-slate-100 px-4 py-2.5">
                <Search size={18} className="text-slate-400" />
                <input
                  value={globalSearch}
                  onChange={event => setGlobalSearch(event.target.value)}
                  placeholder={t("Search...")}
                  aria-label={t("Search sections")}
                  className="w-36 bg-transparent text-sm outline-none"
                />
              </form>
              {globalSearch.trim() && (
                <div className="absolute right-0 top-full z-50 mt-2 max-h-80 w-72 overflow-y-auto rounded-xl border border-slate-200 bg-white p-2 shadow-xl">
                  {globalSearchResults.length > 0 ? globalSearchResults.map(section => (
                    <button
                      key={section}
                      type="button"
                      onClick={() => { navigateTo(section); setGlobalSearch('') }}
                      className="block w-full rounded-lg px-3 py-2 text-left text-sm text-slate-700 hover:bg-blue-50 hover:text-blue-700"
                    >
                      <span className="font-medium">{t(section)}</span>
                      <span className="mt-0.5 block truncate text-xs text-slate-400">{t(pageDescriptions[section])}</span>
                    </button>
                  )) : (
                    <p className="px-3 py-2 text-sm text-slate-500">{t("No sections found.")}</p>
                  )}
                </div>
              )}
            </div>

            <LanguageSwitcher />
            <div className="relative hidden rounded-lg p-2 text-slate-500 sm:block">
              <Bell size={21} />
            </div>

            <div aria-label={t("Account profile")} className="flex h-9 w-9 items-center justify-center rounded-full bg-blue-100 text-sm font-bold text-blue-700 sm:h-10 sm:w-10">
              {initials || <UserRound size={18} />}
          </div>
          </div>
        </header>

        <div className="min-w-0 space-y-6 p-4 sm:space-y-8 sm:p-6 lg:p-8">
          {successMessage && (
            <div className="flex items-center justify-between gap-3 rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800 sm:px-5">
              <span className="flex min-w-0 items-center gap-2">
                <CheckCircle2 size={18} className="shrink-0" />
                {t(successMessage)}
              </span>

              <button
                onClick={() => setSuccessMessage(null)}
                className="shrink-0 rounded-lg p-1 hover:bg-green-100"
                aria-label={t("Dismiss message")}
              >
                <X size={17} />
              </button>
            </div>
          )}

          {renderContent()}

          <p className="pb-4 text-center text-xs text-slate-400">{t("LedgerFlow · Investment Management Platform")}</p>
        </div>
      </main>

      {showCreateAccount && (
        <div
          className="fixed inset-0 z-[60] flex items-end justify-center bg-slate-950/60 p-2 sm:items-center sm:p-4"
          onMouseDown={event => {
            if (event.target === event.currentTarget) {
              closeCreateAccountModal()
            }
          }}
        >
          <div className="max-h-[90dvh] w-full max-w-lg overflow-y-auto rounded-2xl bg-white p-5 shadow-2xl sm:p-7">
            <div className="mb-6 flex items-start justify-between gap-3">
              <div>
                <h2 className="text-xl font-bold text-slate-900">{t("Create Account")}</h2>
                <p className="mt-1 text-sm text-slate-500">{t("Register a new account in LedgerFlow.")}</p>
              </div>

              <button
                onClick={closeCreateAccountModal}
                disabled={creatingAccount}
                className="shrink-0 rounded-lg p-2 text-slate-400 transition hover:bg-slate-100 hover:text-slate-700 disabled:opacity-50"
                aria-label={t("Close modal")}
              >
                <X size={20} />
              </button>
            </div>

            <form onSubmit={handleCreateAccount} className="space-y-5">
              <div>
                <label
                  htmlFor="accountHolder"
                  className="mb-2 block text-sm font-semibold text-slate-700"
                >{t("Account holder")}</label>
                <input
                  id="accountHolder"
                  type="text"
                  required
                  maxLength={150}
                  value={accountHolder}
                  onChange={event => setAccountHolder(event.target.value)}
                  placeholder={t("Enter account holder name")}
                  className="min-h-11 w-full rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                />
              </div>

              <div>
                <label
                  htmlFor="accountNumber"
                  className="mb-2 block text-sm font-semibold text-slate-700"
                >{t("Account number")}</label>
                <input
                  id="accountNumber"
                  type="text"
                  required
                  maxLength={50}
                  value={accountNumber}
                  onChange={event => setAccountNumber(event.target.value)}
                  placeholder={t("Enter a unique account number")}
                  className="min-h-11 w-full rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                />
              </div>

              <div>
                <label htmlFor="institutionId" className="mb-2 block text-sm font-semibold text-slate-700">{t("Financial institution (BCB / STR / COMPE)")}</label>
                <select id="institutionId" required value={selectedInstitutionId} onChange={event => setSelectedInstitutionId(event.target.value)}
                  className="min-h-11 w-full rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100">
                  <option value="">{t("Select institution")}</option>
                  {institutions.map(item => <option key={item.id} value={item.id}>{item.shortName}{item.compeCode ? " · " + item.compeCode : ""}{item.ispb ? " · ISPB " + item.ispb : ""}</option>)}
                </select>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label htmlFor="accountCurrency" className="mb-2 block text-sm font-semibold text-slate-700">{t("Currency")}</label>
                  <select id="accountCurrency" value={accountCurrency} onChange={event => setAccountCurrency(event.target.value)} className="min-h-11 w-full rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"><option>BRL</option><option>USD</option><option>EUR</option></select>
                </div>
                <div>
                  <label htmlFor="accountType" className="mb-2 block text-sm font-semibold text-slate-700">{t("Account type")}</label>
                  <select id="accountType" value={accountType} onChange={event => setAccountType(event.target.value as CreateAccountRequest["accountType"])} className="min-h-11 w-full rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"><option value="CHECKING">{t("Checking")}</option><option value="SAVINGS">{t("Savings")}</option><option value="PAYMENT">{t("Payment")}</option><option value="BROKERAGE">{t("Brokerage")}</option><option value="OTHER">{t("Other")}</option></select>
                </div>
              </div>
              <div>
                <label
                  htmlFor="initialBalance"
                  className="mb-2 block text-sm font-semibold text-slate-700"
                >{t("Initial balance")}</label>
                <input
                  id="initialBalance"
                  type="number"
                  required
                  min="0"
                  step="0.01"
                  value={initialBalance}
                  onChange={event => setInitialBalance(limitDecimalPlaces(event.target.value))}
                  className="min-h-11 w-full rounded-xl border border-slate-300 px-4 py-3 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                />
                <p className="mt-2 text-xs text-slate-400">{t("Use a non-negative amount with up to two decimal places.")}</p>
              </div>

              {createAccountError && (
                <div className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
                  {t(createAccountError)}
                </div>
              )}

              <div className="flex flex-col-reverse gap-3 border-t border-slate-100 pt-5 sm:flex-row sm:justify-end">
                <button
                  type="button"
                  onClick={closeCreateAccountModal}
                  disabled={creatingAccount}
                  className="min-h-11 rounded-xl border border-slate-300 px-5 py-2.5 text-sm font-semibold text-slate-600 transition hover:bg-slate-50 disabled:opacity-50"
                >{t("Cancel")}</button>

                <button
                  type="submit"
                  disabled={creatingAccount}
                  className="flex min-h-11 items-center justify-center gap-2 rounded-xl bg-blue-600 px-5 py-2.5 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {creatingAccount ? t("Creating...") : t("Create Account")}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  )
}

function ApiStatus({
  loading,
  error,
}: {
  loading: boolean
  error: string | null
}) {
  const { t } = useI18n()
  return (
    <div
      className={`flex items-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold ${
        loading
          ? 'bg-amber-50 text-amber-700'
          : error
            ? 'bg-red-50 text-red-700'
            : 'bg-green-50 text-green-700'
      }`}
    >
      <Activity size={17} />
      {loading ? t('Connecting...') : error ? t('API Unavailable') : t('API Connected')}
    </div>
  )
}

function MetricCard({
  title,
  value,
  description,
  descriptionValues,
  icon,
}: {
  title: string
  value: string
  description: string
  descriptionValues?: Record<string, string | number>
  icon: ReactNode
}) {
  const { t } = useI18n()
  return (
    <div className="min-w-0 rounded-2xl border border-slate-200 bg-white p-4 sm:p-6">
      <div className="flex items-center justify-between gap-3">
        <p className="text-sm text-slate-500">{t(title)}</p>
        <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-blue-50 text-blue-600">
          {icon}
        </div>
      </div>

      <h3 className="mt-4 break-words text-xl font-bold sm:mt-5 sm:text-2xl">
        {value}
      </h3>

      <p className="mt-2 text-xs text-slate-500">
        {t(description, descriptionValues)}
      </p>
    </div>
  )
}

function App() {
  const [authStatus, setAuthStatus] = useState<AuthStatus>('checking')
  const [authScreen, setAuthScreen] = useState<AuthScreen>('login')
  const isVerificationRoute = window.location.pathname === '/verify-email'
  const isPasswordResetRoute = window.location.pathname === '/reset-password'

  useEffect(() => {
    if (isVerificationRoute || isPasswordResetRoute) return
    let active = true

    apiFetch(`${API_BASE_URL}/api/accounts`)
      .then(response => {
        if (active) {
          setAuthStatus(response.ok ? 'authenticated' : 'unauthenticated')
        }
      })
      .catch(() => {
        if (active) setAuthStatus('unauthenticated')
      })

    return () => {
      active = false
    }
  }, [isVerificationRoute, isPasswordResetRoute])

  const logout = async () => {
    try {
      await apiFetch(`${API_BASE_URL}/api/auth/logout`, { method: 'POST' })
    } finally {
      setAuthStatus('unauthenticated')
      setAuthScreen('login')
    }
  }

  if (isPasswordResetRoute) {
    return (
      <ResetPasswordScreen
        onGoToLogin={() => {
          window.history.replaceState({}, '', '/')
          setAuthStatus('unauthenticated')
          setAuthScreen('login')
        }}
      />
    )
  }

  if (isVerificationRoute) {
    return (
      <VerificationScreen
        onGoToLogin={() => {
          window.history.replaceState({}, '', '/')
          setAuthStatus('unauthenticated')
          setAuthScreen('login')
        }}
      />
    )
  }

  if (authStatus === 'checking') {
    return (
      <main className="flex min-h-screen items-center justify-center bg-slate-950">
        <div className="h-10 w-10 animate-spin rounded-full border-4 border-slate-700 border-t-blue-500" />
      </main>
    )
  }

  if (authStatus === 'unauthenticated') {
    if (authScreen === 'register') {
      return <RegisterScreen onScreenChange={setAuthScreen} />
    }
    if (authScreen === 'resend') {
      return <ResendVerificationScreen onScreenChange={setAuthScreen} />
    }
    if (authScreen === 'forgot') {
      return <ForgotPasswordScreen onScreenChange={setAuthScreen} />
    }
    return (
      <LoginScreen
        onAuthenticated={() => setAuthStatus('authenticated')}
        onScreenChange={setAuthScreen}
      />
    )
  }

  return <LedgerApp onLogout={logout} />
}

export default App
