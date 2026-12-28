import { useSyncExternalStore } from 'react'

export type Locale = 'en' | 'pt-BR' | 'fr-FR'
const STORAGE_KEY = 'ledgerflow.locale'
const listeners = new Set<() => void>()
const messages: Record<Exclude<Locale, 'en'>, Record<string, string>> = {
  "pt-BR": {
    "Language": "Idioma",
    "Financial Platform": "Plataforma financeira",
    "Workspace": "Área de trabalho",
    "System": "Sistema",
    "Settings": "Configurações",
    "LedgerFlow Demo": "Demonstração LedgerFlow",
    "Development environment": "Ambiente de desenvolvimento",
    "Log out": "Sair",
    "Search...": "Pesquisar...",
    "Dashboard": "Painel",
    "Accounts": "Contas",
    "Transfers": "Transferências",
    "Portfolios": "Carteiras",
    "Transactions": "Transações",
    "Welcome back": "Bem-vindo de volta",
    "Sign in": "Entrar",
    "Email": "E-mail",
    "Password": "Senha",
    "Remember email": "Lembrar e-mail",
    "Forgot password?": "Esqueceu a senha?",
    "Create account": "Criar conta",
    "Resend verification": "Reenviar verificação",
    "Continue with Google": "Continuar com Google",
    "Financial Overview": "Visão geral financeira",
    "Monitor your platform's performance.": "Acompanhe o desempenho da plataforma.",
    "Total Balance": "Saldo total",
    "Total Accounts": "Total de contas",
    "Processed Volume": "Volume processado",
    "New Account": "Nova conta",
    "Account holder": "Titular da conta",
    "Account number": "Número da conta",
    "Institution": "Instituição",
    "Currency": "Moeda",
    "Balance": "Saldo",
    "Created at": "Criada em",
    "Loading accounts...": "Carregando contas...",
    "No accounts registered yet.": "Nenhuma conta cadastrada.",
    "Transaction History": "Histórico de transações",
    "Refresh": "Atualizar",
    "Previous": "Anterior",
    "Next": "Próxima",
    "Cancel": "Cancelar",
    "Name": "Nome",
    "Investor": "Investidor",
    "Base currency": "Moeda-base",
    "Country / calendar": "País / calendário",
    "Status": "Status",
    "Create portfolio": "Criar carteira",
    "Create investor": "Criar investidor",
    "Individual": "Pessoa física",
    "Institutional": "Pessoa jurídica",
    "Search instruments": "Buscar instrumentos",
    "Instrument": "Instrumento",
    "Asset class": "Classe de ativo",
    "Fixed income": "Renda fixa",
    "Equity": "Ações",
    "Bond identification": "Identificação do título",
    "Code": "Código",
    "ISIN": "ISIN",
    "Issuer": "Emissor",
    "Exchange": "Bolsa",
    "Maturity date": "Data de vencimento",
    "Issue date": "Data de emissão",
    "Accrual start date": "Início da rentabilidade",
    "Coupon payments per year": "Pagamentos de cupom por ano",
    "Generate / regenerate schedule": "Gerar / regenerar cronograma",
    "Payment date": "Data de pagamento",
    "Market reference data": "Dados de referência de mercado",
    "Reference indices": "Índices de referência",
    "Register an index": "Cadastrar índice",
    "Periodicity": "Periodicidade",
    "Daily": "Diária",
    "Monthly": "Mensal",
    "Save observation": "Salvar observação",
    "From account": "Conta de origem",
    "To account": "Conta de destino",
    "Transfer amount": "Valor da transferência",
    "New Transfer": "Nova transferência",
    "Select source account": "Selecione a conta de origem",
    "Select destination account": "Selecione a conta de destino"
  },
  "fr-FR": {
    "Language": "Langue",
    "Financial Platform": "Plateforme financière",
    "Workspace": "Espace de travail",
    "System": "Système",
    "Settings": "Paramètres",
    "LedgerFlow Demo": "Démo LedgerFlow",
    "Development environment": "Environnement de développement",
    "Log out": "Se déconnecter",
    "Search...": "Rechercher...",
    "Dashboard": "Tableau de bord",
    "Accounts": "Comptes",
    "Transfers": "Virements",
    "Portfolios": "Portefeuilles",
    "Transactions": "Transactions",
    "Welcome back": "Bon retour",
    "Sign in": "Se connecter",
    "Email": "E-mail",
    "Password": "Mot de passe",
    "Remember email": "Mémoriser l’e-mail",
    "Forgot password?": "Mot de passe oublié ?",
    "Create account": "Créer un compte",
    "Resend verification": "Renvoyer la vérification",
    "Continue with Google": "Continuer avec Google",
    "Financial Overview": "Vue d’ensemble financière",
    "Monitor your platform's performance.": "Suivez les performances de votre plateforme.",
    "Total Balance": "Solde total",
    "Total Accounts": "Nombre de comptes",
    "Processed Volume": "Volume traité",
    "New Account": "Nouveau compte",
    "Account holder": "Titulaire du compte",
    "Account number": "Numéro de compte",
    "Institution": "Établissement",
    "Currency": "Devise",
    "Balance": "Solde",
    "Created at": "Créé le",
    "Loading accounts...": "Chargement des comptes...",
    "No accounts registered yet.": "Aucun compte enregistré.",
    "Transaction History": "Historique des transactions",
    "Refresh": "Actualiser",
    "Previous": "Précédent",
    "Next": "Suivant",
    "Cancel": "Annuler",
    "Name": "Nom",
    "Investor": "Investisseur",
    "Base currency": "Devise de base",
    "Country / calendar": "Pays / calendrier",
    "Status": "Statut",
    "Create portfolio": "Créer un portefeuille",
    "Create investor": "Créer un investisseur",
    "Individual": "Particulier",
    "Institutional": "Institutionnel",
    "Search instruments": "Rechercher des instruments",
    "Instrument": "Instrument",
    "Asset class": "Classe d’actifs",
    "Fixed income": "Revenu fixe",
    "Equity": "Actions",
    "Bond identification": "Identification de l’obligation",
    "Code": "Code",
    "ISIN": "ISIN",
    "Issuer": "Émetteur",
    "Exchange": "Marché",
    "Maturity date": "Date d’échéance",
    "Issue date": "Date d’émission",
    "Accrual start date": "Début de la période de rendement",
    "Coupon payments per year": "Paiements de coupon par an",
    "Generate / regenerate schedule": "Générer / régénérer l’échéancier",
    "Payment date": "Date de paiement",
    "Market reference data": "Données de référence du marché",
    "Reference indices": "Indices de référence",
    "Register an index": "Enregistrer un indice",
    "Periodicity": "Périodicité",
    "Daily": "Quotidienne",
    "Monthly": "Mensuelle",
    "Save observation": "Enregistrer l’observation",
    "From account": "Compte source",
    "To account": "Compte destinataire",
    "Transfer amount": "Montant du virement",
    "New Transfer": "Nouveau virement",
    "Select source account": "Sélectionner le compte source",
    "Select destination account": "Sélectionner le compte destinataire"
  }
}

function detectLocale(): Locale {
  if (typeof window === 'undefined') return 'en'
  const saved = window.localStorage.getItem(STORAGE_KEY)
  if (saved === 'en' || saved === 'pt-BR' || saved === 'fr-FR') return saved
  const browser = window.navigator.language.toLowerCase()
  if (browser.startsWith('pt')) return 'pt-BR'
  if (browser.startsWith('fr')) return 'fr-FR'
  return 'en'
}
let currentLocale: Locale = detectLocale()
const subscribe = (listener: () => void) => { listeners.add(listener); return () => listeners.delete(listener) }
const getSnapshot = () => currentLocale

export function setLocale(locale: Locale) {
  currentLocale = locale
  if (typeof window !== 'undefined') {
    window.localStorage.setItem(STORAGE_KEY, locale)
    document.documentElement.lang = locale
  }
  listeners.forEach(listener => listener())
}
export function getLocale() { return currentLocale }
export function getIntlLocale() { return currentLocale === 'en' ? 'en-US' : currentLocale }
export function translate(key: string) {
  return currentLocale === 'en' ? key : messages[currentLocale][key] ?? key
}
export function useI18n() {
  const locale = useSyncExternalStore(subscribe, getSnapshot, () => 'en' as Locale)
  return { locale, setLocale, t: translate }
}
