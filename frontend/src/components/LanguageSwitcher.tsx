import { Globe } from 'lucide-react'
import { useI18n, type Locale } from '../i18n'

export default function LanguageSwitcher() {
  const { locale, setLocale, t } = useI18n()
  return (
    <label className="inline-flex min-w-0 items-center gap-2 rounded-lg border border-slate-200 bg-white px-2.5 py-2 text-sm text-slate-600 shadow-sm">
      <Globe size={16} aria-hidden="true" />
      <span className="sr-only">{t('Language')}</span>
      <select aria-label={t('Language')} className="min-w-0 bg-transparent font-medium outline-none" value={locale} onChange={event => setLocale(event.target.value as Locale)}>
        <option value="en">English</option>
        <option value="pt-BR">Português (Brasil)</option>
        <option value="fr-FR">Français</option>
      </select>
    </label>
  )
}
