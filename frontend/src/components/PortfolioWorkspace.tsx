import { useCallback, useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react'
import { limitDecimalPlaces } from '../numberInput'
import {
  ArrowLeftRight,
  CalendarDays,
  BriefcaseBusiness,
  Building2,
  ChartNoAxesCombined,
  CircleDollarSign,
  Coins,
  RefreshCw,
  TrendingDown,
  TrendingUp,
  Users,
  Wallet,
} from 'lucide-react'
import { apiFetch } from '../api'
import { portfolioRoute } from '../portfolioRoutes'
import ReferenceIndices from './ReferenceIndices'
import BondCatalogForm from './BondCatalogForm'
import FundAdministration from './FundAdministration'
import FundIncomeEvents from './FundIncomeEvents'
import BondPaymentEvents from './BondPaymentEvents'
import ListedAssetCorporateActions from './ListedAssetCorporateActions'
import CapitalFlows from './CapitalFlows'
import CvmFundOnboarding from './CvmFundOnboarding'
import { getIntlLocale, useI18n } from '../i18n'

type AssetClass =
  | 'FIXED_INCOME'
  | 'EQUITY'
  | 'FUTURES'
  | 'OPTIONS'
  | 'INVESTMENT_FUND'
  | 'ETF'
  | 'REAL_ESTATE_FUND'
  | 'CASH'
  | 'COMMODITY'
  | 'OTHER'

type Issuer = { id: string; code: string; name: string; federal: boolean; countryCode: string | null }
type FundDomicile = 'ONSHORE' | 'OFFSHORE'
type FundType = 'EQUITY' | 'FIXED_INCOME' | 'MULTIMARKET' | 'FOREIGN_EXCHANGE' | 'INDEX' | 'REAL_ESTATE' | 'COMMODITIES' | 'OTHER'
type SettlementAccount = { id: string; accountNumber: string; accountHolder: string; institutionName: string; currency: string; accountType: string }
type PortfolioStatus = 'ACTIVE' | 'ARCHIVED'
type InstrumentStatus = 'ACTIVE' | 'INACTIVE'
type TransactionSide = 'BUY' | 'SELL'
type ShortSaleConfirmation = { message: string; availableQuantity: string; requestedQuantity: string; shortQuantity: string }
type TransactionAuditEntry = { id: string; investmentTransactionId: string; revision: number; action: string; actor: string; reason: string; occurredAt: string; beforeValues: string | null; afterValues: string }
type TransactionTaxAssessment = { version: number; calculatedIncomeTaxAmount: number | null; calculatedIofAmount: number | null; manualIncomeTaxAmount: number | null; manualIofAmount: number | null; incomeTaxRegime: string | null; calculationDetails: string | null; reason: string | null; evidenceReference: string | null; createdAt: string }
type TransactionAssetGroup = 'FIXED_INCOME' | 'FUTURES' | 'EQUITY' | 'OPTIONS' | 'FUNDS' | 'OTHER'
type InvestorType = 'INDIVIDUAL' | 'INSTITUTIONAL'

type InvestorTaxSetting = {
  id: string
  incomeTaxEnabled: boolean
  iofEnabled: boolean
  effectiveFrom: string
  effectiveTo: string | null
  reason: string | null
  evidenceReference: string | null
  createdAt: string
}

type Investor = {
  id: string
  type: InvestorType
  name: string
  documentNumber: string | null
  email: string | null
  phone: string | null
  nationalityCountryCode: string
  taxResidenceCountryCode: string
  taxResidencyStatus: string
  foreignTaxId: string | null
  foreignTaxIdCountryCode: string | null
  taxJurisdictionStatus: string
  nonResidentRegime: string
  brazilianRepresentativeName: string | null
  brazilianCustodianName: string | null
  brazilianSettlementBankName: string | null
  brazilianRegistrationReference: string | null
  taxDocumentationReference: string | null
  legalEntityType: string | null
  brazilianTaxRegime: string
  taxTreatyBenefitClaimed: boolean
  taxProfileEffectiveFrom: string
  status: 'ACTIVE' | 'ARCHIVED'
  createdAt: string
  updatedAt: string
}

type Portfolio = {
  id: string
  name: string
  description: string | null
  baseCurrency: string
  countryCode: string | null
  status: PortfolioStatus
  investorId: string | null
  investorName: string | null
  investorType: InvestorType | null
  createdAt: string
  updatedAt: string
}

type Instrument = {
  id: string
  code: string
  name: string
  personalName: string | null
  assetClass: AssetClass
  currency: string
  isin: string | null
  cvmCnpj?: string | null
  issuer: string | null
  exchange: string | null
  maturityDate: string | null
  futuresPointValue: number | null
  fundType: FundType | null
  fundDomicile: FundDomicile | null
  status: InstrumentStatus
  editableByCurrentUser: boolean
}

type InvestmentTransaction = {
  id: string
  portfolioId: string
  instrumentId: string
  instrumentCode: string
  instrumentName: string
  accountId: string | null
  accountNumber: string | null
  accountHolder: string | null
  institutionName: string | null
  side: TransactionSide
  quantity: number
  unitPrice: number
  fees: number
  grossAmount: number
  netAmount: number
  currency: string
  tradeDate: string
  settlementDate: string
  status: string
  revision: number
  allocationMethod: 'FIFO' | 'LIFO' | 'LOWEST_TAX' | 'MANUAL' | null
  createdAt: string
  calculatedIncomeTaxAmount: number | null
  calculatedIofAmount: number | null
  manualIncomeTaxAmount: number | null
  manualIofAmount: number | null
}

type PortfolioPosition = {
  id: string
  portfolioId: string
  instrumentId: string
  instrumentCode: string
  instrumentName: string
  instrumentAlias: string | null
  priceSource: 'OFFICIAL' | 'PERSONAL' | null
  priceReferenceDate: string | null
  assetClass: AssetClass
  quantity: number
  averageCost: number
  costBasis: number
  realizedPnl: number
  marketPrice: number | null
  marketValue: number | null
  unrealizedPnl: number | null
  currency: string
  priceAt: string | null
  updatedAt: string
}


type InvestmentLot = {
  id: string
  portfolioId: string
  instrumentId: string
  instrumentCode: string
  instrumentName: string
  currency: string
  origin: 'PURCHASE' | 'LEGACY_OPENING' | 'SHORT_OPENING' | 'CORPORATE_ACTION'
  acquisitionDate: string
  quantityOriginal: number
  quantityRemaining: number
  originalCostBasis: number
  remainingCostBasis: number
  acquisitionUnitPrice: number | null
  indexer: string | null
  contractedRate: number | null
  contractedRateUnit: 'PERCENTAGE_POINTS_PER_YEAR' | 'PERCENTAGE_OF_INDEX' | null
  issueDate: string | null
  accrualStartDate: string | null
  maturityDate: string | null
  couponPaymentsPerYear: number | null
  preFixedRatePercent: number | null
  yieldDayBasis: 'BUSINESS_DAYS' | 'CALENDAR_DAYS' | null
  yieldRateConvention: 'EXPONENTIAL' | 'LINEAR' | null
  dayCountConvention: string | null
  amortizationType: string | null
  purchaseTransactionId: string | null
}

type PriceAuditEntry = { id: string; instrumentPriceId: string; action: string; actor: string; reason: string; occurredAt: string; previousPrice: number | null; newPrice: number | null; previousEffectiveAt: string | null; newEffectiveAt: string | null; relatedPriceId: string | null }
type PricePolicy = 'PREFER_PERSONAL' | 'OFFICIAL_ONLY' | 'PERSONAL_ONLY'
type PersonalPrice = { id: string; instrumentId: string; price: number; currency: string; priceType: string; referenceDate: string; recordedAt: string; origin: string; reason: string; supersededAt: string | null }
type CashEntryType = 'CONTRIBUTION' | 'WITHDRAWAL' | 'DIVIDEND' | 'INTEREST' | 'AMORTIZATION' | 'FEE' | 'TAX' | 'ADJUSTMENT'
type CashLedgerEntry = { id: string; entryType: CashEntryType | 'INVESTMENT_BUY' | 'INVESTMENT_SELL' | 'REVERSAL'; effectiveDate: string; currency: string; signedAmount: number; description: string | null; instrumentId: string | null; sourceAccountId: string | null; destinationAccountId: string | null; sourceTransactionId: string | null; reversesEntryId: string | null; correctionGroupId: string | null; actor: string; reason: string; createdAt: string }
type SecuritiesLendingContract = { id: string; portfolioId: string; instrumentId: string; instrumentCode: string; instrumentName: string; accountId: string; accountNumber: string; institutionName: string; direction: 'LEND' | 'BORROW'; quantity: number; annualFeeRate: number; collateralPercent: number | null; startDate: string; endDate: string | null; counterparty: string | null; contractReference: string | null; notes: string | null; status: 'OPEN' | 'CLOSED' | 'CANCELLED'; closeReason: string | null; createdAt: string; closedAt: string | null }
type CashSnapshot = { referenceDate: string; currency: string; openingBalance: number; inflows: number; outflows: number; closingBalance: number; calculationVersion: number; calculatedAt: string }

type InstrumentPrice = {
  id: string
  instrumentId: string
  instrumentCode: string
  instrumentName: string
  price: number
  currency: string
  source: string
  effectiveAt: string
  recordedAt: string
  status: 'ACTIVE' | 'SUPERSEDED' | 'VOIDED'
  supersededByPriceId: string | null
}

type Page<T> = {
  content: T[]
  totalElements: number
  totalPages: number
  number: number
  size: number
}

type Tab = 'overview' | 'portfolios' | 'investors' | 'instruments' | 'funds' | 'corporateActions' | 'transactions' | 'positions' | 'prices' | 'indices' | 'cash' | 'lending'

const instrumentExamples: Record<AssetClass, { code: string; name: string; issuer: string; exchange: string }> = {
  FIXED_INCOME: { code: 'TD-SELIC-20290101', name: 'Tesouro Selic 2029', issuer: 'Tesouro Nacional', exchange: 'Tesouro Direto' },
  EQUITY: { code: 'PETR4', name: 'Petrobras PN', issuer: 'Petróleo Brasileiro S.A. (Petrobras)', exchange: 'B3' },
  FUTURES: { code: 'WING27', name: 'Mini-índice Ibovespa — Fev/2027', issuer: 'B3', exchange: 'B3' },
  OPTIONS: { code: 'PETRA447', name: 'Opção de compra de PETR4 — strike R$ 40,69', issuer: 'Petróleo Brasileiro S.A. (Petrobras)', exchange: 'B3' },
  INVESTMENT_FUND: { code: 'ASTRA-MM', name: 'Astra Investimentos Multimercado', issuer: 'Astra Investimentos', exchange: 'CVM' },
  ETF: { code: 'BOVA11', name: 'iShares Ibovespa Fundo de Índice', issuer: 'BlackRock', exchange: 'B3' },
  REAL_ESTATE_FUND: { code: 'MXRF11', name: 'Maxi Renda Fundo de Investimento Imobiliário', issuer: 'XP Vista Asset Management', exchange: 'B3' },
  CASH: { code: 'BRL', name: 'Saldo em reais', issuer: '—', exchange: '—' },
  COMMODITY: { code: 'XAU', name: 'Ouro', issuer: '—', exchange: 'Mercado à vista' },
  OTHER: { code: 'BTC', name: 'Bitcoin', issuer: '—', exchange: 'Mercado de criptoativos' },
}

const assetClasses: { value: AssetClass; label: string }[] = [
  { value: 'FIXED_INCOME', label: 'Fixed income' },
  { value: 'EQUITY', label: 'Stocks / equity' },
  { value: 'FUTURES', label: 'Futures' },
  { value: 'OPTIONS', label: 'Options' },
  { value: 'INVESTMENT_FUND', label: 'Investment fund' },
  { value: 'ETF', label: 'ETF' },
  { value: 'REAL_ESTATE_FUND', label: 'Real estate fund (FII)' },
  { value: 'CASH', label: 'Cash' },
  { value: 'COMMODITY', label: 'Commodity' },
  { value: 'OTHER', label: 'Other' },
]

async function readError(response: Response, fallback: string) {
  try {
    const body = await response.json() as { message?: string }
    return body.message || fallback
  } catch {
    return fallback
  }
}

function money(value: number | null | undefined, currency = 'BRL') {
  if (value === null || value === undefined) return '—'
  return new Intl.NumberFormat(getIntlLocale(), {
    style: 'currency',
    currency,
    maximumFractionDigits: 2,
  }).format(value)
}

function quantity(value: number) {
  return new Intl.NumberFormat(getIntlLocale(), {
    maximumFractionDigits: 8,
  }).format(value)
}

function dateTime(value: string | null) {
  return value ? new Date(value).toLocaleString(getIntlLocale()) : '—'
}

function dateOnly(value: string) {
  return new Date(`${value}T12:00:00`).toLocaleDateString(getIntlLocale())
}

function Field({
  label,
  children,
}: {
  label: string
  children: ReactNode
}) {
  const { t } = useI18n()
  return (
    <label className="block min-w-0">
      <span className="mb-1.5 block text-xs font-semibold text-slate-600">{t(label)}</span>
      {children}
    </label>
  )
}

const inputClass = 'min-h-10 w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm outline-none transition focus:border-blue-500 focus:ring-2 focus:ring-blue-100'
const buttonClass = 'inline-flex min-h-10 items-center justify-center gap-2 rounded-lg bg-blue-600 px-4 py-2 text-sm font-semibold text-white transition hover:bg-blue-700 disabled:cursor-not-allowed disabled:opacity-50'
const secondaryButtonClass = 'inline-flex min-h-10 items-center justify-center gap-2 rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm font-semibold text-slate-600 transition hover:bg-slate-50 disabled:opacity-50'

export default function PortfolioWorkspace({
  apiBaseUrl,
  onSuccess,
}: {
  apiBaseUrl: string
  onSuccess: (message: string) => void
}) {
  const { t } = useI18n()
  const [tab, setTab] = useState<Tab>('overview')
  const [portfolios, setPortfolios] = useState<Portfolio[]>([])
  const [investors, setInvestors] = useState<Investor[]>([])
  const [instruments, setInstruments] = useState<Instrument[]>([])
  const [issuerCatalog, setIssuerCatalog] = useState<Issuer[]>([])
  const [issuerSelectedId, setIssuerSelectedId] = useState('')
  const [issuerCatalogSearch, setIssuerCatalogSearch] = useState('')
  const [creatingIssuer, setCreatingIssuer] = useState(false)
  const [newIssuerCode, setNewIssuerCode] = useState('')
  const [newIssuerName, setNewIssuerName] = useState('')
  const [newIssuerFederal, setNewIssuerFederal] = useState(false)
  const [settlementAccounts, setSettlementAccounts] = useState<SettlementAccount[]>([])
  const [catalogSearchInput, setCatalogSearchInput] = useState('')
  const [catalogSearch, setCatalogSearch] = useState('')
  const [selectedAssetClass, setSelectedAssetClass] = useState<AssetClass | 'ALL'>('ALL')
  const [transactions, setTransactions] = useState<InvestmentTransaction[]>([])
  const [positions, setPositions] = useState<PortfolioPosition[]>([])
  const [pricePolicy, setPricePolicy] = useState<PricePolicy>('PREFER_PERSONAL')
  const [editingAlias, setEditingAlias] = useState<{ instrumentId: string; alias: string } | null>(null)
  const [lots, setLots] = useState<InvestmentLot[]>([])
  const [prices, setPrices] = useState<InstrumentPrice[]>([])
  const [cashEntries, setCashEntries] = useState<CashLedgerEntry[]>([])
  const [cashSnapshots, setCashSnapshots] = useState<CashSnapshot[]>([])
  const [lendingContracts, setLendingContracts] = useState<SecuritiesLendingContract[]>([])
  const [lendingDirection, setLendingDirection] = useState<'LEND' | 'BORROW'>('LEND')
  const [lendingInstrumentId, setLendingInstrumentId] = useState('')
  const [lendingAccountId, setLendingAccountId] = useState('')
  const [lendingQuantity, setLendingQuantity] = useState('')
  const [lendingAnnualFeeRate, setLendingAnnualFeeRate] = useState('')
  const [lendingCollateralPercent, setLendingCollateralPercent] = useState('')
  const [lendingStartDate, setLendingStartDate] = useState(() => new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date()))
  const [lendingEndDate, setLendingEndDate] = useState('')
  const [lendingCounterparty, setLendingCounterparty] = useState('')
  const [lendingContractReference, setLendingContractReference] = useState('')
  const [lendingNotes, setLendingNotes] = useState('')
  const [closingLendingContractId, setClosingLendingContractId] = useState<string | null>(null)
  const [lendingCloseReason, setLendingCloseReason] = useState('')
  const [cashEntryType, setCashEntryType] = useState<CashEntryType>('CONTRIBUTION')
  const [cashEffectiveDate, setCashEffectiveDate] = useState(() => new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date()))
  const [cashCurrency, setCashCurrency] = useState('BRL')
  const [cashHistoryFromDate, setCashHistoryFromDate] = useState('')
  const [cashHistoryToDate, setCashHistoryToDate] = useState('')
  const [cashHistoryExpanded, setCashHistoryExpanded] = useState(false)
  const [cashAmount, setCashAmount] = useState('')
  const [cashDescription, setCashDescription] = useState('')
  const [cashReason, setCashReason] = useState('')
  const [cashSourceAccountId, setCashSourceAccountId] = useState('')
  const [cashDestinationAccountId, setCashDestinationAccountId] = useState('')
  const [cashInstrumentId, setCashInstrumentId] = useState('')
  const [editingCashEntry, setEditingCashEntry] = useState<CashLedgerEntry | null>(null)
  const [reversingCashEntry, setReversingCashEntry] = useState<CashLedgerEntry | null>(null)
  const [cashReversalDate, setCashReversalDate] = useState(() => new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date()))
  const [cashReversalReason, setCashReversalReason] = useState('')
  const [selectedPortfolioId, setSelectedPortfolioId] = useState('')
  const [selectedInvestorId, setSelectedInvestorId] = useState('')
  const [selectedIncomeEventCategory, setSelectedIncomeEventCategory] = useState<'funds' | 'fixedIncome' | 'listedAssets' | null>(null)
  const [selectedInstrumentId, setSelectedInstrumentId] = useState('')
  const [loading, setLoading] = useState(true)
  const [loadingTransactions, setLoadingTransactions] = useState(false)
  const [loadingPositions, setLoadingPositions] = useState(false)
  const [loadingLots, setLoadingLots] = useState(false)
  const [loadingPrices, setLoadingPrices] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [shortSaleConfirmation, setShortSaleConfirmation] = useState<ShortSaleConfirmation | null>(null)
  const [editingTransaction, setEditingTransaction] = useState<InvestmentTransaction | null>(null)
  const [cancellingTransaction, setCancellingTransaction] = useState<InvestmentTransaction | null>(null)
  const [cancellationReason, setCancellationReason] = useState('')
  const [cascadeAuthorization, setCascadeAuthorization] = useState<{ action: 'CREATE' | 'CORRECT' | 'CANCEL'; reason: string } | null>(null)
  const [dependencyPrompt, setDependencyPrompt] = useState<{
    action: 'CREATE' | 'CORRECT' | 'CANCEL'
    items: Array<{ id: string; instrumentCode: string; tradeDate: string; side: TransactionSide; quantity: number; revision: number }>
    reason: string
  } | null>(null)
  const [correctionSide, setCorrectionSide] = useState<TransactionSide>('BUY')
  const [correctionAllocationMethod, setCorrectionAllocationMethod] = useState<'FIFO' | 'LIFO' | 'LOWEST_TAX' | 'MANUAL' | null>(null)
  const [correctionQuantity, setCorrectionQuantity] = useState('')
  const [correctionUnitPrice, setCorrectionUnitPrice] = useState('')
  const [correctionFees, setCorrectionFees] = useState('0')
  const [correctionTradeDate, setCorrectionTradeDate] = useState('')
  const [correctionSettlementDate, setCorrectionSettlementDate] = useState('')
  const [correctionReason, setCorrectionReason] = useState('')
  const [correctionManualIncomeTaxAmount, setCorrectionManualIncomeTaxAmount] = useState('')
  const [correctionManualIofAmount, setCorrectionManualIofAmount] = useState('')
  const [correctionTaxEvidenceReference, setCorrectionTaxEvidenceReference] = useState('')
  const [clearCorrectionManualTaxOverride, setClearCorrectionManualTaxOverride] = useState(false)
  const [correctionShortConfirmation, setCorrectionShortConfirmation] = useState<ShortSaleConfirmation | null>(null)
  const [auditTransactionId, setAuditTransactionId] = useState<string | null>(null)
  const [transactionAuditEntries, setTransactionAuditEntries] = useState<TransactionAuditEntry[]>([])
  const [transactionTaxAssessments, setTransactionTaxAssessments] = useState<TransactionTaxAssessment[]>([])
  const [auditCurrency, setAuditCurrency] = useState('BRL')
  const [error, setError] = useState<string | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [localSuccess, setLocalSuccess] = useState<string | null>(null)

  const [portfolioName, setPortfolioName] = useState('')
  const [portfolioDescription, setPortfolioDescription] = useState('')
  const [portfolioCurrency, setPortfolioCurrency] = useState('BRL')
  const [portfolioCountry, setPortfolioCountry] = useState('BR')
  const [investorType, setInvestorType] = useState<InvestorType>('INDIVIDUAL')
  const [investorName, setInvestorName] = useState('')
  const [investorDocumentNumber, setInvestorDocumentNumber] = useState('')
  const [investorEmail, setInvestorEmail] = useState('')
  const [investorPhone, setInvestorPhone] = useState('')
  const [investorNationalityCountryCode, setInvestorNationalityCountryCode] = useState('BR')
  const [investorTaxResidenceCountryCode, setInvestorTaxResidenceCountryCode] = useState('BR')
  const [investorTaxResidencyStatus, setInvestorTaxResidencyStatus] = useState('BRAZIL_RESIDENT')
  const [investorForeignTaxId, setInvestorForeignTaxId] = useState('')
  const [investorForeignTaxIdCountryCode, setInvestorForeignTaxIdCountryCode] = useState('BR')
  const [investorTaxJurisdictionStatus, setInvestorTaxJurisdictionStatus] = useState('NON_FAVORED')
  const [investorNonResidentRegime, setInvestorNonResidentRegime] = useState('NOT_APPLICABLE')
  const [investorBrazilianRepresentativeName, setInvestorBrazilianRepresentativeName] = useState('')
  const [investorBrazilianCustodianName, setInvestorBrazilianCustodianName] = useState('')
  const [investorBrazilianSettlementBankName, setInvestorBrazilianSettlementBankName] = useState('')
  const [investorBrazilianRegistrationReference, setInvestorBrazilianRegistrationReference] = useState('')
  const [investorTaxDocumentationReference, setInvestorTaxDocumentationReference] = useState('')
  const [investorLegalEntityType, setInvestorLegalEntityType] = useState('COMPANY')
  const [investorBrazilianTaxRegime, setInvestorBrazilianTaxRegime] = useState('NOT_APPLICABLE')
  const [investorTaxTreatyBenefitClaimed, setInvestorTaxTreatyBenefitClaimed] = useState(false)
  const [investorTaxProfileEffectiveFrom, setInvestorTaxProfileEffectiveFrom] = useState(() => new Date().toISOString().slice(0, 10))
  const [editingInvestorId, setEditingInvestorId] = useState<string | null>(null)
  const [investorIncomeTaxEnabled, setInvestorIncomeTaxEnabled] = useState(true)
  const [investorIofEnabled, setInvestorIofEnabled] = useState(true)
  const [investorTaxSettingsReason, setInvestorTaxSettingsReason] = useState('')
  const [investorTaxSettingsEvidence, setInvestorTaxSettingsEvidence] = useState('')
  const [investorTaxSettingsEffectiveFrom, setInvestorTaxSettingsEffectiveFrom] = useState(() => new Date().toISOString().slice(0, 10))
  const [initialInvestorTaxSettingsEffectiveFrom, setInitialInvestorTaxSettingsEffectiveFrom] = useState(() => new Date().toISOString().slice(0, 10))
  const [investorTaxSettingsEffectiveTo, setInvestorTaxSettingsEffectiveTo] = useState('')
  const [investorTaxSettingsHistory, setInvestorTaxSettingsHistory] = useState<InvestorTaxSetting[]>([])
  const [initialInvestorTaxSettings, setInitialInvestorTaxSettings] = useState<InvestorTaxSetting | null>(null)

  const [editingInstrumentId, setEditingInstrumentId] = useState<string | null>(null)
  const [editingPersonalNameOnly, setEditingPersonalNameOnly] = useState(false)
  const [bondFormVersion, setBondFormVersion] = useState(0)
  const [personalNameDraft, setPersonalNameDraft] = useState('')
  const [instrumentCode, setInstrumentCode] = useState('')
  const [instrumentName, setInstrumentName] = useState('')
  const [instrumentClass, setInstrumentClass] = useState<AssetClass>('EQUITY')
  const [instrumentCurrency, setInstrumentCurrency] = useState('BRL')
  const [instrumentIsin, setInstrumentIsin] = useState('')
  const [instrumentIssuer, setInstrumentIssuer] = useState('')
  const [instrumentExchange, setInstrumentExchange] = useState('')
  const [instrumentMaturity, setInstrumentMaturity] = useState('')
  const [instrumentFuturesPointValue, setInstrumentFuturesPointValue] = useState('')
  const [instrumentFundType, setInstrumentFundType] = useState<FundType | ''>('')
  const [instrumentFundDomicile, setInstrumentFundDomicile] = useState<FundDomicile>('ONSHORE')
  const [instrumentCnpj, setInstrumentCnpj] = useState('')

  const [transactionAssetGroup, setTransactionAssetGroup] = useState<TransactionAssetGroup>('OTHER')
  const [transactionSide, setTransactionSide] = useState<TransactionSide>('BUY')
  const [transactionInstrumentId, setTransactionInstrumentId] = useState('')
  const [transactionInstrumentSearch, setTransactionInstrumentSearch] = useState('')
  const [priceInstrumentSearch, setPriceInstrumentSearch] = useState('')
  const [transactionAccountId, setTransactionAccountId] = useState('')
  const [transactionQuantity, setTransactionQuantity] = useState('')
  const [transactionPrice, setTransactionPrice] = useState('')
  const [transactionFees, setTransactionFees] = useState('0')
  const [taxRegime, setTaxRegime] = useState('STANDARD_REGRESSIVE')
  const [manualIncomeTaxAmount, setManualIncomeTaxAmount] = useState('')
  const [manualIofAmount, setManualIofAmount] = useState('')
  const [manualTaxReason, setManualTaxReason] = useState('')
  const [taxEvidenceReference, setTaxEvidenceReference] = useState('')
  const [tradeDate, setTradeDate] = useState(new Date().toISOString().slice(0, 10))
  const [settlementDate, setSettlementDate] = useState(new Date().toISOString().slice(0, 10))


  const [priceValue, setPriceValue] = useState('')
  const [manualPriceReason, setManualPriceReason] = useState('')
  const [priceEffectiveAt, setPriceEffectiveAt] = useState(() => new Intl.DateTimeFormat('en-CA', { timeZone: 'America/Sao_Paulo' }).format(new Date()))
  const [personalPrices, setPersonalPrices] = useState<PersonalPrice[]>([])
  const [auditPriceId, setAuditPriceId] = useState<string | null>(null)
  const [priceAuditEntries, setPriceAuditEntries] = useState<PriceAuditEntry[]>([])

  const request = useCallback(async <T,>(path: string, options?: RequestInit): Promise<T> => {
    const response = await apiFetch(`${apiBaseUrl}${path}`, options)
    if (!response.ok) {
      throw new Error(await readError(response, `Request failed: HTTP ${response.status}`))
    }
    if (response.status === 204) return undefined as T
    return response.json() as Promise<T>
  }, [apiBaseUrl])

  useEffect(() => {
    let active = true
    request<Issuer[]>('/api/issuers')
      .then(data => { if (active) setIssuerCatalog(data) })
      .catch(loadError => { if (active) setFormError(loadError instanceof Error ? loadError.message : 'Unable to load issuers.') })
    return () => { active = false }
  }, [request])

  const loadPortfolios = useCallback(async () => {
    const data = await request<Portfolio[]>('/api/portfolios')
    setPortfolios(data)
    setSelectedPortfolioId(current => data.some(item => item.id === current && item.status === 'ACTIVE') ? current : '')
  }, [request])

  const loadAccounts = useCallback(async () => {
    setSettlementAccounts(await request<SettlementAccount[]>('/api/accounts'))
  }, [request])

  const loadInvestors = useCallback(async () => {
    const data = await request<Investor[]>('/api/investors?status=ACTIVE')
    setInvestors(data)
  }, [request])

  const loadInstruments = useCallback(async () => {
    const data = await request<Instrument[]>('/api/instruments?status=ACTIVE')
    setInstruments(data)
    setSelectedInstrumentId(current => current || data[0]?.id || '')
    setTransactionInstrumentId(current => current || data[0]?.id || '')
  }, [request])



  const loadTransactions = useCallback(async () => {
    if (!selectedPortfolioId) {
      setTransactions([])
      return
    }
    setLoadingTransactions(true)
    try {
      const params = new URLSearchParams({
        portfolioId: selectedPortfolioId,
        page: '0',
        size: '50',
        sort: 'tradeDate,desc',
      })
      const page = await request<Page<InvestmentTransaction>>(
        `/api/investment-transactions?${params.toString()}`,
      )
      setTransactions(page.content ?? [])
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load investment transactions.')
    } finally {
      setLoadingTransactions(false)
    }
  }, [request, selectedPortfolioId])

  const loadPositions = useCallback(async () => {
    if (!selectedPortfolioId) {
      setPositions([])
      return
    }
    setLoadingPositions(true)
    try {
      const data = await request<PortfolioPosition[]>(
        `${portfolioRoute('positions', { portfolioId: selectedPortfolioId })}?pricePolicy=${pricePolicy}`,
      )
      setPositions(data)
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load portfolio positions.')
    } finally {
      setLoadingPositions(false)
    }
  }, [request, selectedPortfolioId, pricePolicy])

  const loadLots = useCallback(async () => {
    if (!selectedPortfolioId) {
      setLots([])
      return
    }
    setLoadingLots(true)
    try {
      const data = await request<InvestmentLot[]>(
        `/api/portfolios/${selectedPortfolioId}/lots`,
      )
      setLots(data)
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load investment lots.')
    } finally {
      setLoadingLots(false)
    }
  }, [request, selectedPortfolioId])

  const loadPrices = useCallback(async () => {
    if (!selectedInstrumentId) {
      setPrices([])
      return
    }
    setLoadingPrices(true)
    try {
      const params = new URLSearchParams({
        page: '0',
        size: '20',
        sort: 'effectiveAt,desc',
      })
      const page = await request<Page<InstrumentPrice>>(
        `/api/instruments/${selectedInstrumentId}/prices?${params.toString()}`,
      )
      setPrices(page.content ?? [])
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load instrument prices.')
    } finally {
      setLoadingPrices(false)
    }
  }, [request, selectedInstrumentId])

  const loadPersonalPrices = useCallback(async () => {
    if (!selectedInstrumentId) {
      setPersonalPrices([])
      return
    }
    try {
      setPersonalPrices(await request<PersonalPrice[]>(portfolioRoute('personalPrices', { instrumentId: selectedInstrumentId })))
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load personal prices.')
    }
  }, [request, selectedInstrumentId])

  const loadCashData = useCallback(async () => {
    if (!selectedPortfolioId) {
      setCashEntries([])
      setCashSnapshots([])
      return
    }
    try {
      const [entries, snapshots] = await Promise.all([
        request<CashLedgerEntry[]>(portfolioRoute('cashEntries', { portfolioId: selectedPortfolioId })),
        request<CashSnapshot[]>(`${portfolioRoute('cashHistory', { portfolioId: selectedPortfolioId })}?currency=${encodeURIComponent(cashCurrency)}`),
      ])
      setCashEntries(entries)
      setCashSnapshots(snapshots)
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load cash history.')
    }
  }, [request, selectedPortfolioId, cashCurrency])

  const loadLendingContracts = useCallback(async () => {
    if (!selectedPortfolioId) {
      setLendingContracts([])
      return
    }
    try {
      const contracts = await request<SecuritiesLendingContract[]>(
        '/api/securities-lending?portfolioId=' + encodeURIComponent(selectedPortfolioId),
      )
      setLendingContracts(contracts)
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load securities lending contracts.')
    }
  }, [request, selectedPortfolioId])

  const refreshMasterData = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      await Promise.all([loadPortfolios(), loadInvestors(), loadInstruments(), loadAccounts()])
    } catch (loadError) {
      setError(loadError instanceof Error ? t(loadError.message) : 'Unable to load portfolio workspace.')
    } finally {
      setLoading(false)
    }
  }, [loadPortfolios, loadInvestors, loadInstruments, loadAccounts])

  useEffect(() => {
    void refreshMasterData()
  }, [refreshMasterData])

  useEffect(() => {
    void loadTransactions()
    void loadPositions()
    void loadLots()
  }, [loadTransactions, loadPositions, loadLots])

  useEffect(() => {
    void loadPrices()
    void loadPersonalPrices()
  }, [loadPrices, loadPersonalPrices])

  useEffect(() => {
    if (tab === 'cash' && selectedPortfolioId) void loadCashData()
  }, [tab, selectedPortfolioId, loadCashData])

  useEffect(() => {
    if (tab === 'lending') void loadLendingContracts()
  }, [tab, selectedPortfolioId, loadLendingContracts])

  useEffect(() => { setEditingAlias(null) }, [selectedPortfolioId])

  const selectedPortfolio = portfolios.find(item => item.id === selectedPortfolioId)
  useEffect(() => { if (selectedPortfolio?.baseCurrency) setCashCurrency(selectedPortfolio.baseCurrency) }, [selectedPortfolio?.baseCurrency])
  useEffect(() => {
    if (cashSourceAccountId && !settlementAccounts.some(account => account.id === cashSourceAccountId && account.currency === cashCurrency)) {
      setCashSourceAccountId('')
    }
    if (cashDestinationAccountId && !settlementAccounts.some(account => account.id === cashDestinationAccountId && account.currency === cashCurrency)) {
      setCashDestinationAccountId('')
    }
  }, [cashCurrency, settlementAccounts, cashSourceAccountId, cashDestinationAccountId])
  const selectedInstrument = instruments.find(item => item.id === selectedInstrumentId)
  const searchablePriceInstruments = instruments.filter(item => {
    const query = priceInstrumentSearch.trim().toLocaleLowerCase()
    if (!query) return true
    return [item.code, item.name, item.personalName, item.isin, item.issuer]
      .some(value => value?.toLocaleLowerCase().includes(query))
  })
  const priceInstrumentOptions = selectedInstrument
    && !searchablePriceInstruments.some(item => item.id === selectedInstrument.id)
    ? [selectedInstrument, ...searchablePriceInstruments]
    : searchablePriceInstruments
  function instrumentDisplayName(instrumentId: string, officialName: string) {
    return instruments.find(item => item.id === instrumentId)?.personalName || officialName
  }
  const catalogInstruments = instruments.filter(item => {
    const query = catalogSearch.trim().toLocaleLowerCase()
    const classMatches = selectedAssetClass === 'ALL'
      || (selectedAssetClass === 'INVESTMENT_FUND'
        ? ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass)
        : selectedAssetClass === 'OTHER'
          ? ['OTHER', 'CASH', 'COMMODITY'].includes(item.assetClass)
          : item.assetClass === selectedAssetClass)
    const queryMatches = !query || [item.code, item.name, item.personalName, item.isin, item.issuer, item.exchange]
      .some(value => value?.toLocaleLowerCase().includes(query))
    return classMatches && queryMatches
  })
  const transactionInstruments = instruments.filter(item => {
    if (transactionAssetGroup === 'FUNDS') {
      return ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass)
    }
    if (transactionAssetGroup === 'OTHER') return ['OTHER', 'CASH', 'COMMODITY'].includes(item.assetClass)
    return item.assetClass === transactionAssetGroup
  })
  const searchableTransactionInstruments = transactionInstruments.filter(item => {
    const query = transactionInstrumentSearch.trim().toLocaleLowerCase()
    if (!query) return true
    return [item.code, item.name, item.personalName, item.isin, item.issuer]
      .some(value => value?.toLocaleLowerCase().includes(query))
  })
  const filteredCashEntries = useMemo(() => cashEntries.filter(entry => {
    const effectiveDate = entry.effectiveDate.slice(0, 10)
    return (!cashHistoryFromDate || effectiveDate >= cashHistoryFromDate)
      && (!cashHistoryToDate || effectiveDate <= cashHistoryToDate)
  }), [cashEntries, cashHistoryFromDate, cashHistoryToDate])
  const hasCashHistoryPeriod = Boolean(cashHistoryFromDate || cashHistoryToDate)
  const visibleCashEntries = useMemo(
    () => hasCashHistoryPeriod || cashHistoryExpanded
      ? filteredCashEntries
      : filteredCashEntries.slice(0, 10),
    [filteredCashEntries, hasCashHistoryPeriod, cashHistoryExpanded],
  )
  const filteredCashSnapshots = useMemo(() => cashSnapshots.filter(day => {
    const referenceDate = day.referenceDate.slice(0, 10)
    return (!cashHistoryFromDate || referenceDate >= cashHistoryFromDate)
      && (!cashHistoryToDate || referenceDate <= cashHistoryToDate)
  }), [cashSnapshots, cashHistoryFromDate, cashHistoryToDate])
  useEffect(() => {
    setCashHistoryFromDate('')
    setCashHistoryToDate('')
    setCashHistoryExpanded(false)
  }, [selectedPortfolioId])
  useEffect(() => {
    if (!transactionInstruments.some(item => item.id === transactionInstrumentId)) {
      setTransactionInstrumentId(transactionInstruments[0]?.id ?? '')
      setTransactionAccountId('')
    }
  }, [transactionInstruments, transactionInstrumentId])

  useEffect(() => {
    const selectedInstrument = instruments.find(item => item.id === transactionInstrumentId)
    if (!selectedInstrument || !settlementAccounts.some(account => account.id === transactionAccountId && account.currency === selectedInstrument.currency)) {
      setTransactionAccountId('')
    }
  }, [instruments, settlementAccounts, transactionInstrumentId, transactionAccountId])

  const baseCurrencyPositions = useMemo(
    () => positions.filter(position => position.currency === selectedPortfolio?.baseCurrency),
    [positions, selectedPortfolio?.baseCurrency],
  )
  const totalMarketValue = useMemo(
    () => baseCurrencyPositions.reduce((sum, position) => sum + (position.marketValue ?? 0), 0),
    [baseCurrencyPositions],
  )
  const totalCostBasis = useMemo(
    () => baseCurrencyPositions.reduce((sum, position) => sum + position.costBasis, 0),
    [baseCurrencyPositions],
  )
  const totalUnrealizedPnl = useMemo(
    () => baseCurrencyPositions.reduce((sum, position) => sum + (position.unrealizedPnl ?? 0), 0),
    [baseCurrencyPositions],
  )
  const totalRealizedPnl = useMemo(
    () => baseCurrencyPositions.reduce((sum, position) => sum + position.realizedPnl, 0),
    [baseCurrencyPositions],
  )

  async function submitPortfolio(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSubmitting(true)
    setFormError(null)
    try {
      const created = await request<Portfolio>('/api/portfolios', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          name: portfolioName,
          description: portfolioDescription || null,
          baseCurrency: portfolioCurrency,
          countryCode: portfolioCountry,
          investorId: selectedInvestorId || null,
        }),
      })
      setPortfolioName('')
      setPortfolioDescription('')
      await loadPortfolios()
      setSelectedPortfolioId(created.id)
      setLocalSuccess(t("Portfolio created."))
      onSuccess(t("Portfolio created successfully."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to create portfolio.')
    } finally {
      setSubmitting(false)
    }
  }

  async function beginEditInvestor(investor: Investor) {
    setFormError(null)
    setEditingInvestorId(investor.id)
    setSelectedInvestorId(investor.id)
    setInvestorType(investor.type)
    setInvestorName(investor.name)
    // The API deliberately masks personal/company identifiers. Blank means keep the current identifier.
    setInvestorDocumentNumber('')
    setInvestorEmail(investor.email || '')
    setInvestorPhone(investor.phone || '')
    setInvestorNationalityCountryCode(investor.nationalityCountryCode || 'BR')
    setInvestorTaxResidenceCountryCode(investor.taxResidenceCountryCode)
    setInvestorTaxResidencyStatus(investor.taxResidencyStatus)
    setInvestorForeignTaxId('')
    setInvestorForeignTaxIdCountryCode(investor.foreignTaxIdCountryCode || investor.taxResidenceCountryCode)
    setInvestorTaxJurisdictionStatus(investor.taxJurisdictionStatus)
    setInvestorNonResidentRegime(investor.nonResidentRegime)
    setInvestorBrazilianRepresentativeName(investor.brazilianRepresentativeName || '')
    setInvestorBrazilianCustodianName(investor.brazilianCustodianName || '')
    setInvestorBrazilianSettlementBankName(investor.brazilianSettlementBankName || '')
    setInvestorBrazilianRegistrationReference(investor.brazilianRegistrationReference || '')
    setInvestorTaxDocumentationReference(investor.taxDocumentationReference || '')
    setInvestorLegalEntityType(investor.legalEntityType || 'COMPANY')
    setInvestorBrazilianTaxRegime(investor.brazilianTaxRegime)
    setInvestorTaxTreatyBenefitClaimed(investor.taxTreatyBenefitClaimed)
    setInvestorTaxProfileEffectiveFrom(investor.taxProfileEffectiveFrom)
    setInvestorTaxSettingsReason('')
    setInvestorTaxSettingsEvidence('')
    setInvestorTaxSettingsEffectiveTo('')
    const history = await request<InvestorTaxSetting[]>(`/api/investors/${investor.id}/tax-settings`)
    setInvestorTaxSettingsHistory(history)
    const today = new Date().toISOString().slice(0, 10)
    const active = history.find(item => item.effectiveFrom <= today
      && (!item.effectiveTo || item.effectiveTo >= today)) || history[0] || null
    setInitialInvestorTaxSettings(active)
    setInvestorIncomeTaxEnabled(active?.incomeTaxEnabled ?? true)
    setInvestorIofEnabled(active?.iofEnabled ?? true)
    setInvestorTaxSettingsEffectiveTo(active?.effectiveTo || '')
    // Keep the form's comparison baseline at today: unchanged edits must not
    // create a new tax version, while an actual change starts a new version today.
    setInitialInvestorTaxSettingsEffectiveFrom(today)
    setInvestorTaxSettingsEffectiveFrom(today)
  }

  function resetInvestorForm() {
    setEditingInvestorId(null)
    setInvestorType('INDIVIDUAL')
    setInvestorName('')
    setInvestorDocumentNumber('')
    setInvestorEmail('')
    setInvestorPhone('')
    setInvestorNationalityCountryCode('BR')
    setInvestorTaxResidenceCountryCode('BR')
    setInvestorTaxResidencyStatus('BRAZIL_RESIDENT')
    setInvestorForeignTaxId('')
    setInvestorForeignTaxIdCountryCode('BR')
    setInvestorTaxJurisdictionStatus('NON_FAVORED')
    setInvestorNonResidentRegime('NOT_APPLICABLE')
    setInvestorBrazilianRepresentativeName('')
    setInvestorBrazilianCustodianName('')
    setInvestorBrazilianSettlementBankName('')
    setInvestorBrazilianRegistrationReference('')
    setInvestorTaxDocumentationReference('')
    setInvestorLegalEntityType('COMPANY')
    setInvestorBrazilianTaxRegime('NOT_APPLICABLE')
    setInvestorTaxTreatyBenefitClaimed(false)
    setInvestorTaxProfileEffectiveFrom(new Date().toISOString().slice(0, 10))
    setInvestorTaxSettingsEffectiveFrom(new Date().toISOString().slice(0, 10))
    setInitialInvestorTaxSettingsEffectiveFrom(new Date().toISOString().slice(0, 10))
    setInvestorIncomeTaxEnabled(true)
    setInvestorIofEnabled(true)
    setInvestorTaxSettingsReason('')
    setInvestorTaxSettingsEvidence('')
    setInvestorTaxSettingsEffectiveTo('')
    setInvestorTaxSettingsHistory([])
    setInitialInvestorTaxSettings(null)
  }

  async function submitInvestor(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSubmitting(true)
    setFormError(null)
    try {
      const saved = await request<Investor>(editingInvestorId ? `/api/investors/${editingInvestorId}` : '/api/investors', {
        method: editingInvestorId ? 'PUT' : 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          type: investorType,
          name: investorName,
          documentNumber: investorDocumentNumber || null,
          email: investorEmail || null,
          phone: investorPhone || null,
          nationalityCountryCode: investorNationalityCountryCode,
          taxResidenceCountryCode: investorTaxResidenceCountryCode,
          taxResidencyStatus: investorTaxResidencyStatus,
          foreignTaxId: investorForeignTaxId || null,
          foreignTaxIdCountryCode: investorForeignTaxIdCountryCode || investorTaxResidenceCountryCode,
          taxJurisdictionStatus: investorTaxJurisdictionStatus,
          nonResidentRegime: investorNonResidentRegime,
          brazilianRepresentativeName: investorBrazilianRepresentativeName || null,
          brazilianCustodianName: investorBrazilianCustodianName || null,
          brazilianSettlementBankName: investorBrazilianSettlementBankName || null,
          brazilianRegistrationReference: investorBrazilianRegistrationReference || null,
          taxDocumentationReference: investorTaxDocumentationReference || null,
          legalEntityType: investorType === 'INSTITUTIONAL' ? investorLegalEntityType : null,
          brazilianTaxRegime: investorType === 'INSTITUTIONAL' ? investorBrazilianTaxRegime : 'NOT_APPLICABLE',
          taxTreatyBenefitClaimed: investorTaxTreatyBenefitClaimed,
          taxProfileEffectiveFrom: investorTaxProfileEffectiveFrom,
        }),
      })
      const taxSettingsChanged = !editingInvestorId
        || !initialInvestorTaxSettings
        || initialInvestorTaxSettings.incomeTaxEnabled !== investorIncomeTaxEnabled
        || initialInvestorTaxSettings.iofEnabled !== investorIofEnabled
        || initialInvestorTaxSettingsEffectiveFrom !== investorTaxSettingsEffectiveFrom
        || (initialInvestorTaxSettings.effectiveTo || '') !== investorTaxSettingsEffectiveTo
      if (taxSettingsChanged) {
        await request<InvestorTaxSetting>(`/api/investors/${saved.id}/tax-settings`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            incomeTaxEnabled: investorIncomeTaxEnabled,
            iofEnabled: investorIofEnabled,
            effectiveFrom: investorTaxSettingsEffectiveFrom,
            effectiveTo: investorTaxSettingsEffectiveTo || null,
            reason: investorTaxSettingsReason || (editingInvestorId ? null : 'Initial investor tax settings'),
            evidenceReference: investorTaxSettingsEvidence || null,
          }),
        })
      }
      setInvestorName('')
      setInvestorDocumentNumber('')
      setInvestorEmail('')
      setInvestorPhone('')
      setInvestorTaxResidenceCountryCode('BR')
      setInvestorTaxResidencyStatus('BRAZIL_RESIDENT')
      setInvestorForeignTaxId('')
      setInvestorForeignTaxIdCountryCode('BR')
      setInvestorTaxJurisdictionStatus('NON_FAVORED')
      setInvestorNonResidentRegime('NOT_APPLICABLE')
      setInvestorBrazilianRepresentativeName('')
      setInvestorBrazilianCustodianName('')
      setInvestorBrazilianSettlementBankName('')
      setInvestorBrazilianRegistrationReference('')
      setInvestorTaxDocumentationReference('')
      setInvestorLegalEntityType('COMPANY')
      setInvestorBrazilianTaxRegime('NOT_APPLICABLE')
      setInvestorTaxTreatyBenefitClaimed(false)
      setInvestorTaxProfileEffectiveFrom(new Date().toISOString().slice(0, 10))
      await loadInvestors()
      setSelectedInvestorId(saved.id)
      setLocalSuccess(editingInvestorId ? t("Investor updated.") : t("Investor created. The document number is masked in API responses."))
      onSuccess(editingInvestorId ? t("Investor updated successfully.") : t("Investor created successfully."))
      resetInvestorForm()
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to create investor.')
    } finally {
      setSubmitting(false)
    }
  }

  async function createCatalogIssuer() {
    setSubmitting(true)
    setFormError(null)
    try {
      const created = await request<Issuer>('/api/issuers', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ code: newIssuerCode, name: newIssuerName, federal: newIssuerFederal, countryCode: 'BR' }),
      })
      setIssuerCatalog(current => [...current.filter(item => item.id !== created.id), created].sort((a, b) => a.name.localeCompare(b.name)))
      setIssuerSelectedId(created.id)
      setInstrumentIssuer(created.name)
      setCreatingIssuer(false)
      setNewIssuerCode('')
      setNewIssuerName('')
      setNewIssuerFederal(false)
    } catch (createError) {
      setFormError(createError instanceof Error ? createError.message : 'Unable to create issuer.')
    } finally { setSubmitting(false) }
  }

  useEffect(() => {
    if (!editingInstrumentId || !instrumentIssuer || issuerSelectedId || issuerCatalog.length === 0) return
    const selected = issuerCatalog.find(item => item.name.toLowerCase() === instrumentIssuer.toLowerCase())
      ?? ((instrumentIssuer.toLowerCase().includes('tesouro nacional') || instrumentIssuer.toLowerCase().includes('tesouro direto'))
        ? issuerCatalog.find(item => item.code === 'TESOURO_DIRETO') : undefined)
    if (selected) setIssuerSelectedId(selected.id)
  }, [issuerCatalog, editingInstrumentId, instrumentIssuer, issuerSelectedId])

  function startEditingInstrument(instrument: Instrument, personalNameOnly = false) {
    setEditingInstrumentId(instrument.id)
    setEditingPersonalNameOnly(personalNameOnly)
    setInstrumentClass(personalNameOnly ? 'EQUITY' : instrument.assetClass)
    setPersonalNameDraft(instrument.personalName ?? '')
    if (!personalNameOnly) {
      setInstrumentCode(instrument.code)
      setInstrumentName(instrument.name)
      setInstrumentClass(instrument.assetClass)
      setInstrumentCurrency(instrument.currency)
      setInstrumentIsin(instrument.isin ?? '')
      setInstrumentIssuer(instrument.issuer ?? '')
    setIssuerSelectedId((issuerCatalog.find(item => item.name.toLowerCase() === (instrument.issuer ?? '').toLowerCase())
      ?? ((instrument.issuer ?? '').toLowerCase().includes('tesouro nacional') || (instrument.issuer ?? '').toLowerCase().includes('tesouro direto')
        ? issuerCatalog.find(item => item.code === 'TESOURO_DIRETO') : undefined))?.id ?? '')
      setInstrumentExchange(instrument.exchange ?? '')
      setInstrumentMaturity(instrument.maturityDate ?? '')
      setInstrumentFuturesPointValue(instrument.futuresPointValue == null ? '' : String(instrument.futuresPointValue))
      setInstrumentFundType(instrument.fundType ?? '')
      setInstrumentFundDomicile(instrument.fundDomicile ?? 'ONSHORE')
      setInstrumentCnpj(instrument.cvmCnpj ?? '')
    }
    setFormError(null)
    setLocalSuccess(null)
  }

  function resetInstrumentForm() {
    setEditingInstrumentId(null)
    setEditingPersonalNameOnly(false)
    setPersonalNameDraft('')
    setInstrumentCode('')
    setInstrumentName('')
    setInstrumentClass('EQUITY')
    setInstrumentCurrency('BRL')
    setInstrumentIsin('')
    setInstrumentIssuer('')
    setIssuerSelectedId('')
    setIssuerCatalogSearch('')
    setCreatingIssuer(false)
    setNewIssuerCode('')
    setNewIssuerName('')
    setNewIssuerFederal(false)
    setInstrumentExchange('')
    setInstrumentMaturity('')
    setInstrumentFuturesPointValue('')
    setInstrumentFundType('')
    setInstrumentFundDomicile('ONSHORE')
    setInstrumentCnpj('')
    setFormError(null)
  }

  async function submitInstrument(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSubmitting(true)
    setFormError(null)
    try {
      const saved = await request<Instrument>(
        editingInstrumentId ? `/api/instruments/${editingInstrumentId}` : '/api/instruments',
        {
        method: editingInstrumentId ? 'PUT' : 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          code: instrumentCode,
          name: instrumentName,
          assetClass: instrumentClass,
          currency: instrumentCurrency,
          isin: instrumentIsin || null,
          issuer: instrumentIssuer || null,
          issuerId: issuerSelectedId || null,
          exchange: instrumentExchange || null,
          maturityDate: instrumentMaturity || null,
          futuresPointValue: instrumentClass === 'FUTURES' ? instrumentFuturesPointValue : null,
          fundType: ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass) ? instrumentFundType || null : null,
          fundDomicile: ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass) ? instrumentFundDomicile : null,
          cvmCnpj: ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass) ? instrumentCnpj || null : null,
        }),
      })
      if (personalNameDraft.trim()) {
        await request<void>(portfolioRoute('personalName', { instrumentId: saved.id }), {
          method: 'PUT', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ personalName: personalNameDraft }),
        })
      } else if (editingInstrumentId) {
        await request<void>(portfolioRoute('personalName', { instrumentId: saved.id }), { method: 'DELETE' })
      }
      const isFund = ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass)
      let fundRulesMessage = ''
      if (!editingInstrumentId && isFund && instrumentCnpj.replace(/\D/g, '').length === 14) {
        try {
          const rulesResponse = await apiFetch(`${apiBaseUrl}/api/market-data/cvm/funds/${saved.id}/import-rules`, { method: 'POST' })
          if (rulesResponse.ok) {
            const importedRules = await rulesResponse.json() as { imported: number; alreadyPresent: number; totalAvailable: number }
            fundRulesMessage = importedRules.totalAvailable === 0
              ? ' No CVM rules have been extracted for this CNPJ yet; run the Lâmina extraction in Market Data Import Center.'
              : ` CVM rules synchronized: ${importedRules.imported} new, ${importedRules.alreadyPresent} already present.`
          } else {
            fundRulesMessage = ' The fund was saved, but CVM rules could not be synchronized automatically; use Funds - CVM to retry.'
          }
        } catch {
          fundRulesMessage = ' The fund was saved, but CVM rules could not be synchronized automatically; use Funds - CVM to retry.'
        }
      }
      resetInstrumentForm()
      await loadInstruments()
      setSelectedInstrumentId(saved.id)
      if (isFund) setTab('funds')
      const message = (editingInstrumentId ? 'Instrument details updated.' : 'Instrument added to the catalog.') + fundRulesMessage
      setLocalSuccess(message)
      onSuccess(message)
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to save instrument.')
    } finally {
      setSubmitting(false)
    }
  }

  async function savePersonalName(remove = false) {
    if (!editingInstrumentId) return
    setSubmitting(true)
    setFormError(null)
    try {
      await request<void>(portfolioRoute('personalName', { instrumentId: editingInstrumentId }), {
        method: remove ? 'DELETE' : 'PUT',
        ...(remove ? {} : {
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ personalName: personalNameDraft }),
        }),
      })
      resetInstrumentForm()
      await Promise.all([loadInstruments(), loadPositions()])
      onSuccess(remove ? 'Personal name removed.' : 'Personal name saved.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to save personal name.')
    } finally {
      setSubmitting(false)
    }
  }

  async function removeInstrument(instrument: Instrument) {
    if (!window.confirm(`Remove ${instrument.code} from the active catalog? Existing history will be preserved.`)) return
    setSubmitting(true)
    setFormError(null)
    try {
      await request<void>(`/api/instruments/${instrument.id}`, { method: 'DELETE' })
      if (editingInstrumentId === instrument.id) resetInstrumentForm()
      setSelectedInstrumentId('')
      await loadInstruments()
      onSuccess(t("Instrument removed from the active catalog."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to remove instrument.')
    } finally {
      setSubmitting(false)
    }
  }

  async function saveInvestmentTransaction(confirmedShortQuantity: string | null, cancelLaterTransactions = false, cascadeCancellationReason?: string) {
    setSubmitting(true)
    setFormError(null)
    try {
      const createParams = new URLSearchParams()
      if (cancelLaterTransactions) {
        createParams.set('cancelLaterTransactions', 'true')
        createParams.set('cascadeCancellationReason', cascadeCancellationReason ?? '')
      }
      const response = await apiFetch(apiBaseUrl + '/api/investment-transactions' + (createParams.size ? '?' + createParams.toString() : ''), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() },
        body: JSON.stringify({
          portfolioId: selectedPortfolioId, instrumentId: transactionInstrumentId, accountId: transactionAccountId, side: transactionSide,
          quantity: transactionQuantity, unitPrice: transactionPrice, fees: transactionFees || '0',
          tradeDate, settlementDate, confirmedShortQuantity,
          manualIncomeTaxAmount: transactionSide === 'SELL' && manualIncomeTaxAmount !== '' ? Number(manualIncomeTaxAmount) : null,
          manualIofAmount: transactionSide === 'SELL' && manualIofAmount !== '' ? Number(manualIofAmount) : null,
          manualTaxReason: transactionSide === 'SELL' && (manualIncomeTaxAmount !== '' || manualIofAmount !== '') ? manualTaxReason : null,
          taxEvidenceReference: transactionSide === 'SELL' && (manualIncomeTaxAmount !== '' || manualIofAmount !== '') ? taxEvidenceReference : null,
          taxRegime: transactionSide === 'SELL' ? taxRegime : null,
        }),
      })
      const payload = await response.json() as (InvestmentTransaction | ShortSaleConfirmation) & {
        message?: string; dependentTransactions?: Array<{ id: string; instrumentCode: string; tradeDate: string; side: TransactionSide; quantity: number; revision: number }>
      }
      if (response.status === 409 && 'shortQuantity' in payload) {
        setShortSaleConfirmation(payload as ShortSaleConfirmation)
        return
      }
      if (response.status === 409 && payload.dependentTransactions?.length) {
        setDependencyPrompt({ action: 'CREATE', items: payload.dependentTransactions, reason: '' })
        return
      }
      if (!response.ok) throw new Error(payload.message || ('Request failed: HTTP ' + response.status))
      setShortSaleConfirmation(null)
      setCascadeAuthorization(null)
      setTransactionQuantity(''); setTransactionPrice(''); setTransactionFees('0')
      setManualIncomeTaxAmount(''); setManualIofAmount(''); setManualTaxReason(''); setTaxEvidenceReference(''); setTaxRegime('STANDARD_REGRESSIVE')
      await Promise.all([loadTransactions(), loadPositions(), loadLots()])
      setLocalSuccess(t("Investment transaction recorded successfully."))
      onSuccess(t("Investment transaction recorded successfully."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to record investment transaction.')
    } finally { setSubmitting(false) }
  }

  async function submitInvestmentTransaction(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedPortfolioId || !transactionInstrumentId || !transactionAccountId) { setFormError(t("Select a portfolio, an instrument and a settlement account.")); return }
    setShortSaleConfirmation(null)
    await saveInvestmentTransaction(null)
  }

  async function confirmShortSale() {
    if (shortSaleConfirmation) await saveInvestmentTransaction(
      shortSaleConfirmation.shortQuantity,
      cascadeAuthorization?.action === 'CREATE',
      cascadeAuthorization?.reason,
    )
  }

  function beginTransactionCorrection(item: InvestmentTransaction) {
    setCancellingTransaction(null)
    setCancellationReason('')
    setEditingTransaction(item)
    setCorrectionSide(item.side)
    setCorrectionAllocationMethod(item.allocationMethod ?? null)
    setCorrectionQuantity(String(item.quantity))
    setCorrectionUnitPrice(String(item.unitPrice))
    setCorrectionFees(String(item.fees))
    setCorrectionTradeDate(item.tradeDate)
    setCorrectionSettlementDate(item.settlementDate)
    setCorrectionReason('')
    setCorrectionManualIncomeTaxAmount('')
    setCorrectionManualIofAmount('')
    setCorrectionTaxEvidenceReference('')
    setClearCorrectionManualTaxOverride(false)
    setCorrectionShortConfirmation(null)
    setFormError(null)
  }

  async function saveTransactionCorrection(confirmedShortQuantity: string | null, cancelLaterTransactions = false, cascadeCancellationReason?: string) {
    if (!editingTransaction) return
    setSubmitting(true)
    setFormError(null)
    try {
      const correctionParams = new URLSearchParams()
      if (cancelLaterTransactions) {
        correctionParams.set('cancelLaterTransactions', 'true')
        correctionParams.set('cascadeCancellationReason', cascadeCancellationReason ?? '')
      }
      const response = await apiFetch(`${apiBaseUrl}/api/investment-transactions/${editingTransaction.id}/corrections${correctionParams.size ? '?' + correctionParams.toString() : ''}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          expectedRevision: editingTransaction.revision,
          side: correctionSide,
          quantity: correctionQuantity,
          unitPrice: correctionUnitPrice,
          fees: correctionFees,
          tradeDate: correctionTradeDate,
          settlementDate: correctionSettlementDate,
          allocationMethod: correctionSide === 'SELL' ? correctionAllocationMethod : null,
          reason: correctionReason,
          confirmedShortQuantity,
          manualIncomeTaxAmount: correctionSide === 'SELL' && correctionManualIncomeTaxAmount !== '' ? Number(correctionManualIncomeTaxAmount) : null,
          manualIofAmount: correctionSide === 'SELL' && correctionManualIofAmount !== '' ? Number(correctionManualIofAmount) : null,
          taxEvidenceReference: correctionTaxEvidenceReference || null,
          clearManualTaxOverride: clearCorrectionManualTaxOverride,
        }),
      })
      if (!response.ok) {
        const body = await response.json().catch(() => ({})) as ShortSaleConfirmation & {
          message?: string; detail?: string; title?: string
          dependentTransactions?: Array<{ id: string; instrumentCode: string; tradeDate: string; side: TransactionSide; quantity: number; revision: number }>
        }
        if (response.status === 409 && body.shortQuantity !== undefined) {
          setCorrectionShortConfirmation(body)
          return
        }
        if (response.status === 409 && body.dependentTransactions?.length) {
          setDependencyPrompt({ action: 'CORRECT', items: body.dependentTransactions, reason: '' })
          return
        }
        throw new Error(body.message || body.detail || body.title || 'Unable to correct investment transaction.')
      }
      const correctionResult = await response.json() as { reprocessingStatus: string; calculationRevision: number; report: string[] }
      setEditingTransaction(null)
      setCorrectionShortConfirmation(null)
      setCorrectionReason('')
      setCascadeAuthorization(null)
      setAuditTransactionId(null)
      setTransactionAuditEntries([])
      await Promise.all([loadTransactions(), loadPositions(), loadLots()])
      const reportMessage = (correctionResult.report ?? []).join(' ')
      setLocalSuccess(t('Investment transaction corrected. Calculation revision {{revision}}: {{report}}', { revision: correctionResult.calculationRevision, report: reportMessage }))
      onSuccess(t("Investment transaction corrected and portfolio projections rebuilt."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to correct investment transaction.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitTransactionCorrection(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!correctionReason.trim()) {
      setFormError(t("A correction reason is required."))
      return
    }
    await saveTransactionCorrection(null)
  }

  function beginTransactionCancellation(item: InvestmentTransaction) {
    setCancellingTransaction(item)
    setCancellationReason('')
    setEditingTransaction(null)
    setFormError(null)
  }

  async function saveTransactionCancellation(cancelLaterTransactions = false, cascadeCancellationReason?: string) {
    if (!cancellingTransaction || !cancellationReason.trim()) {
      setFormError(t("A cancellation reason is required."))
      return
    }
    setSubmitting(true)
    setFormError(null)
    try {
      const cancellationParams = new URLSearchParams()
      if (cancelLaterTransactions) {
        cancellationParams.set('cancelLaterTransactions', 'true')
        cancellationParams.set('cascadeCancellationReason', cascadeCancellationReason ?? '')
      }
      const response = await apiFetch(`${apiBaseUrl}/api/investment-transactions/${cancellingTransaction.id}/cancellations${cancellationParams.size ? '?' + cancellationParams.toString() : ''}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          expectedRevision: cancellingTransaction.revision,
          reason: cancellationReason,
        }),
      })
      if (!response.ok) {
        const body = await response.json().catch(() => ({})) as {
          message?: string; detail?: string; title?: string
          dependentTransactions?: Array<{ id: string; instrumentCode: string; tradeDate: string; side: TransactionSide; quantity: number; revision: number }>
        }
        if (response.status === 409 && body.dependentTransactions?.length) {
          setDependencyPrompt({ action: 'CANCEL', items: body.dependentTransactions, reason: '' })
          return
        }
        throw new Error(body.message || body.detail || body.title || 'Unable to cancel investment transaction.')
      }
      const result = await response.json() as { calculationRevision: number; report: string[] }
      setCancellingTransaction(null)
      setCancellationReason('')
      setCascadeAuthorization(null)
      await Promise.all([loadTransactions(), loadPositions(), loadLots(), loadCashData()])
      const reportMessage = (result.report ?? []).join(' ')
      setLocalSuccess(t('Investment transaction cancelled. Calculation revision {{revision}}: {{report}}', {
        revision: result.calculationRevision,
        report: reportMessage,
      }))
      onSuccess(t("Investment transaction cancelled and portfolio projections rebuilt."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to cancel investment transaction.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitTransactionCancellation(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    await saveTransactionCancellation()
  }

  async function showTransactionAudit(item: InvestmentTransaction) {
    setAuditTransactionId(item.id)
    setAuditCurrency(item.currency)
    setTransactionAuditEntries([])
    setTransactionTaxAssessments([])
    try {
      const [entries, taxAssessments] = await Promise.all([
        request<TransactionAuditEntry[]>(`/api/investment-transactions/${item.id}/audit`),
        request<TransactionTaxAssessment[]>(`/api/investment-transactions/${item.id}/tax-assessments`),
      ])
      setTransactionAuditEntries(entries)
      setTransactionTaxAssessments(taxAssessments)
    } catch (auditError) {
      setFormError(auditError instanceof Error ? t(auditError.message) : 'Unable to load transaction audit history.')
    }
  }

  async function submitPrice(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedInstrument) {
      setFormError(t("Select an instrument."))
      return
    }
    setSubmitting(true)
    setFormError(null)
    try {
      await request<PersonalPrice>(portfolioRoute('personalPrices', { instrumentId: selectedInstrument.id }), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          price: priceValue, currency: selectedInstrument.currency,
          referenceDate: priceEffectiveAt, reason: manualPriceReason,
        }),
      })
      setPriceValue('')
      setManualPriceReason('')
      await Promise.all([loadPersonalPrices(), loadPositions()])
      setLocalSuccess(t("Personal price recorded. Shared prices remain unchanged."))
      onSuccess(t("Personal price recorded successfully."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to record personal price.')
    } finally {
      setSubmitting(false)
    }
  }

  async function saveAlias(remove = false) {
    if (!selectedPortfolioId || !editingAlias) return
    setSubmitting(true)
    setFormError(null)
    try {
      await request<void>(portfolioRoute('alias', { portfolioId: selectedPortfolioId, instrumentId: editingAlias.instrumentId }), {
        method: remove ? 'DELETE' : 'PUT',
        ...(remove ? {} : {
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ alias: editingAlias.alias }),
        }),
      })
      setEditingAlias(null)
      await Promise.all([loadPositions(), loadInstruments()])
      onSuccess(remove ? t("Portfolio alias removed.") : t("Portfolio alias saved."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : t("Unable to save portfolio alias."))
    } finally {
      setSubmitting(false)
    }
  }

  async function submitCashEntry(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedPortfolioId) {
      setFormError(t("Select a portfolio first."))
      return
    }
    if (cashSourceAccountId && cashSourceAccountId === cashDestinationAccountId) {
      setFormError(t("Source and destination accounts must be different."))
      return
    }
    setSubmitting(true)
    setFormError(null)
    try {
      const payload = {
        entryType: cashEntryType,
        effectiveDate: cashEffectiveDate,
        currency: cashCurrency,
        amount: cashAmount,
        description: cashDescription,
        reason: cashReason,
        instrumentId: cashInstrumentId || null,
        sourceAccountId: cashSourceAccountId || null,
        destinationAccountId: cashDestinationAccountId || null,
      }
      await request<CashLedgerEntry>(
        editingCashEntry
          ? portfolioRoute('cashCorrections', { portfolioId: selectedPortfolioId, entryId: editingCashEntry.id })
          : portfolioRoute('cashEntries', { portfolioId: selectedPortfolioId }),
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(payload),
        },
      )
      setCashAmount('')
      setCashDescription('')
      setCashReason('')
      setCashSourceAccountId('')
      setCashDestinationAccountId('')
      setCashInstrumentId('')
      setEditingCashEntry(null)
      await loadCashData()
      setLocalSuccess(t("Cash movement recorded. Daily cash balances were recalculated."))
      onSuccess(t("Cash ledger movement recorded successfully."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to record cash movement.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitCashReversal(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedPortfolioId || !reversingCashEntry) return
    setSubmitting(true)
    setFormError(null)
    try {
      await request<CashLedgerEntry>(portfolioRoute('cashReversals', { portfolioId: selectedPortfolioId, entryId: reversingCashEntry.id }), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ effectiveDate: cashReversalDate, reason: cashReversalReason }),
      })
      setReversingCashEntry(null)
      setCashReversalReason('')
      await loadCashData()
      setLocalSuccess(t("Cash entry reversed with a new compensating ledger record. Original history was preserved."))
      onSuccess(t("Cash ledger entry reversed successfully."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to reverse cash entry.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitLendingContract(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedPortfolioId || !lendingInstrumentId || !lendingAccountId) {
      setFormError(t("Select a portfolio, stock/ETF and settlement account."))
      return
    }
    setSubmitting(true)
    setFormError(null)
    try {
      await request<SecuritiesLendingContract>('/api/securities-lending', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          portfolioId: selectedPortfolioId,
          instrumentId: lendingInstrumentId,
          accountId: lendingAccountId,
          direction: lendingDirection,
          quantity: lendingQuantity,
          annualFeeRate: lendingAnnualFeeRate,
          collateralPercent: lendingCollateralPercent || null,
          startDate: lendingStartDate,
          endDate: lendingEndDate || null,
          counterparty: lendingCounterparty || null,
          contractReference: lendingContractReference || null,
          notes: lendingNotes || null,
        }),
      })
      setLendingQuantity('')
      setLendingAnnualFeeRate('')
      setLendingCollateralPercent('')
      setLendingCounterparty('')
      setLendingContractReference('')
      setLendingNotes('')
      await loadLendingContracts()
      setLocalSuccess(t("Securities lending contract recorded."))
      onSuccess(t("Securities lending contract recorded."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to record securities lending contract.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitLendingClose(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!closingLendingContractId || !lendingCloseReason.trim()) return
    setSubmitting(true)
    setFormError(null)
    try {
      await request<SecuritiesLendingContract>('/api/securities-lending/' + closingLendingContractId + '/close', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ reason: lendingCloseReason }),
      })
      setClosingLendingContractId(null)
      setLendingCloseReason('')
      await loadLendingContracts()
      setLocalSuccess(t("Securities lending contract closed with an audit reason."))
      onSuccess(t("Securities lending contract closed."))
    } catch (submitError) {
      setFormError(submitError instanceof Error ? t(submitError.message) : 'Unable to close securities lending contract.')
    } finally {
      setSubmitting(false)
    }
  }

  async function showPriceAudit(item: InstrumentPrice) {
    setAuditPriceId(item.id)
    try {
      const entries = await request<PriceAuditEntry[]>('/api/instruments/' + item.instrumentId + '/prices/' + item.id + '/audit')
      setPriceAuditEntries(entries)
    } catch (auditError) {
      setFormError(auditError instanceof Error ? t(auditError.message) : 'Unable to load price audit history.')
    }
  }

  const tabs: { id: Tab; label: string; icon: React.ReactNode }[] = [
    { id: 'overview', label: 'Overview', icon: <ChartNoAxesCombined size={17} /> },
    { id: 'portfolios', label: 'Portfolios', icon: <BriefcaseBusiness size={17} /> },
    { id: 'investors', label: 'Investors', icon: <Users size={17} /> },
    { id: 'instruments', label: 'Instruments', icon: <Building2 size={17} /> },
    { id: 'funds', label: 'Funds - CVM', icon: <BriefcaseBusiness size={17} /> },
    { id: 'corporateActions', label: 'Income / events / proceeds', icon: <CalendarDays size={17} /> },
    { id: 'transactions', label: 'Operations', icon: <Coins size={17} /> },
    { id: 'positions', label: 'Positions', icon: <TrendingUp size={17} /> },
    { id: 'prices', label: 'Market prices', icon: <CircleDollarSign size={17} /> },
    { id: 'indices', label: 'Reference indices', icon: <ChartNoAxesCombined size={17} /> },
    { id: 'cash', label: 'Cash & income', icon: <Wallet size={17} /> },
    { id: 'lending', label: 'Securities lending', icon: <ArrowLeftRight size={17} /> },
  ]

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <p className="text-xs font-bold uppercase tracking-[0.18em] text-blue-600">{t("Investment management")}</p>
          <h2 className="mt-1 text-2xl font-bold text-slate-950">{t("Portfolio workspace")}</h2>
          <p className="mt-1 max-w-2xl text-sm text-slate-500">{t("Manage portfolios, instruments, investment operations and mark-to-market positions.")}</p>
        </div>
        <div className="flex flex-wrap items-end gap-3">
          <div className="w-full min-w-[220px] sm:w-64">
            <Field label={t("Selected portfolio")}>
              <select className={inputClass} value={selectedPortfolioId} onChange={event => { setSelectedPortfolioId(event.target.value); setShortSaleConfirmation(null); setCashInstrumentId(''); setCashSourceAccountId(''); setCashDestinationAccountId(''); setEditingCashEntry(null) }}>
                <option value="">{t("Choose a portfolio")}</option>
                {portfolios.filter(item => item.status === 'ACTIVE').map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
              </select>
            </Field>
          </div>
          <button type="button" onClick={() => { void refreshMasterData(); void loadTransactions(); void loadPositions(); void loadLots(); void loadPrices() }} className={secondaryButtonClass}>
            <RefreshCw size={16} />{t("Refresh workspace")}</button>
        </div>
      </div>

      <div className="flex gap-2 overflow-x-auto rounded-xl border border-slate-200 bg-white p-2">
        {tabs.map(item => (
          <button key={item.id} type="button" onClick={() => setTab(item.id)}
            className={`flex min-h-10 shrink-0 items-center gap-2 rounded-lg px-3 py-2 text-sm font-semibold transition ${tab === item.id ? 'bg-blue-600 text-white' : 'text-slate-500 hover:bg-slate-100 hover:text-slate-800'}`}>
            {item.icon}{t(item.label)}
          </button>
        ))}
      </div>

      {(error || formError) && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
              {t(formError || error || '')}
          <button type="button" onClick={() => { setError(null); setFormError(null) }} className="ml-3 font-bold">{t("Dismiss")}</button>
        </div>
      )}
      {localSuccess && (
        <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">
          {localSuccess}
        </div>
      )}

      {loading ? (
        <div className="rounded-2xl border border-slate-200 bg-white p-12 text-center text-sm text-slate-500">{t("Loading portfolio workspace...")}</div>
      ) : (
        <>
          {tab === 'overview' && (
            <div className="space-y-6">
              <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-5">
                <Metric title={t("Portfolios")} value={String(portfolios.length)} detail={t("Registered portfolios")} icon={<BriefcaseBusiness size={19} />} />
                <Metric title={t("Investors")} value={String(investors.length)} detail={t("Individual and institutional clients")} icon={<Users size={19} />} />
                <Metric title={t("Instruments")} value={String(instruments.length)} detail={t("Active catalog instruments")} icon={<Building2 size={19} />} />
                <Metric title={t("Market value")} value={money(totalMarketValue, selectedPortfolio?.baseCurrency)} detail={t("Base-currency positions only; FX pending")} icon={<CircleDollarSign size={19} />} />
                <Metric title={t("Unrealized P&L")} value={money(totalUnrealizedPnl, selectedPortfolio?.baseCurrency)} detail={t("Market value less cost basis")} icon={totalUnrealizedPnl >= 0 ? <TrendingUp size={19} /> : <TrendingDown size={19} />} />
              </div>
              <div className="grid gap-4 lg:grid-cols-[1fr_1fr]">
                <section className="rounded-2xl border border-slate-200 bg-white p-5">
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <div><h3 className="font-bold text-slate-900">{t("Selected portfolio")}</h3><p className="mt-1 text-xs text-slate-500">{t("Choose the portfolio for operations and positions.")}</p></div>
                    <select className={`${inputClass} max-w-[220px]`} value={selectedPortfolioId} onChange={event => { setSelectedPortfolioId(event.target.value); setShortSaleConfirmation(null) }}>
                      <option value="">{t("Select portfolio")}</option>
                      {portfolios.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
                    </select>
                  </div>
                  {selectedPortfolio ? (
                    <div className="mt-6">
                      <p className="text-2xl font-bold">{selectedPortfolio.name}</p>
                      <p className="mt-1 text-sm text-slate-500">{selectedPortfolio.description || t("No description")}</p>
                      <p className="mt-2 text-xs text-slate-500">{t("Investor:")} {selectedPortfolio.investorName || t("Not linked")}</p>
                      <div className="mt-4 flex flex-wrap gap-2 text-xs">
                        <span className="rounded-full bg-blue-50 px-3 py-1.5 font-semibold text-blue-700">{selectedPortfolio.baseCurrency}</span>
                        <span className="rounded-full bg-green-50 px-3 py-1.5 font-semibold text-green-700">{t(selectedPortfolio.status)}</span>
                      </div>
                    </div>
                  ) : <EmptyState text="Create a portfolio to start managing investments." />}
                </section>
                <section className="rounded-2xl border border-slate-200 bg-white p-5">
                  <h3 className="font-bold text-slate-900">{t("Portfolio summary")}</h3>
                  <div className="mt-4 space-y-3">
                    <SummaryRow label={t("Long cost basis / short proceeds")} value={money(totalCostBasis, selectedPortfolio?.baseCurrency)} />
                    <SummaryRow label={t("Realized P&L")} value={money(totalRealizedPnl, selectedPortfolio?.baseCurrency)} />
                    <SummaryRow label={t("Unrealized P&L")} value={money(totalUnrealizedPnl, selectedPortfolio?.baseCurrency)} />
                    <SummaryRow label={t("Open positions")} value={String(positions.length)} />
                    <SummaryRow label={t("Investment operations")} value={String(transactions.length)} />
                  </div>
                  <p className="mt-4 text-xs leading-5 text-slate-400">{t("Position totals include only positions in the portfolio base currency; FX conversion is not implemented yet.")}</p>
                </section>
              </div>
            </div>
          )}

          {tab === 'portfolios' && (
            <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_360px]">
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title={t("Portfolios")} subtitle={t("Owner-scoped investment portfolios.")} />
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[700px] text-left text-sm">
                    <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Name")}</th><th className="px-5 py-3">{t("Investor")}</th><th className="px-5 py-3">{t("Base currency")}</th><th className="px-5 py-3">{t("Country / calendar")}</th><th className="px-5 py-3">{t("Status")}</th><th className="px-5 py-3">{t("Created")}</th></tr></thead>
                    <tbody className="divide-y divide-slate-100">
                      {portfolios.map(item => (
                        <tr key={item.id} onClick={() => setSelectedPortfolioId(item.id)} className={`cursor-pointer hover:bg-slate-50 ${selectedPortfolioId === item.id ? 'bg-blue-50/60' : ''}`}>
                          <td className="px-5 py-4"><p className="font-semibold text-slate-900">{item.name}</p><p className="mt-1 text-xs text-slate-500">{item.description || '—'}</p></td>
                          <td className="px-5 py-4">{item.investorName || "—"}</td><td className="px-5 py-4">{item.baseCurrency}</td><td className="px-5 py-4"><select defaultValue={item.countryCode ?? ""} className="rounded border border-slate-300 bg-white px-2 py-1 text-xs" onClick={event => event.stopPropagation()} onChange={async event => { try { await request(`/api/portfolios/${item.id}/country`, { method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ countryCode: event.target.value }) }); await loadPortfolios() } catch (e) { setFormError(e instanceof Error ? t(e.message) : "Unable to update portfolio country.") } }}><option value="" disabled>{t("Set country")}</option><option value="BR">{t("BR · Brazil")}</option><option value="US">{t("US · United States")}</option><option value="GB">{t("GB · United Kingdom")}</option><option value="DE">{t("DE · Germany")}</option><option value="FR">{t("FR · France")}</option><option value="CH">{t("CH · Switzerland")}</option><option value="JP">{t("JP · Japan")}</option><option value="CA">{t("CA · Canada")}</option><option value="MX">{t("MX · Mexico")}</option><option value="AU">{t("AU · Australia")}</option><option value="NZ">{t("NZ · New Zealand")}</option></select></td><td className="px-5 py-4">{t(item.status)}</td><td className="px-5 py-4 text-slate-500">{dateTime(item.createdAt)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                  {portfolios.length === 0 && <EmptyState text="No portfolios yet." />}
                </div>
              </section>
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <h3 className="font-bold">{t("Create portfolio")}</h3>
                <form onSubmit={submitPortfolio} className="mt-4 space-y-4">
                  <Field label={t("Portfolio name")}><input required maxLength={120} className={inputClass} value={portfolioName} onChange={event => setPortfolioName(event.target.value)} placeholder={t("Long-term investments")} /></Field>
                  <Field label={t("Description")}><textarea maxLength={500} className={`${inputClass} min-h-20`} value={portfolioDescription} onChange={event => setPortfolioDescription(event.target.value)} placeholder={t("Investment objective")} /></Field>
                  <Field label={t("Base currency")}><select className={inputClass} value={portfolioCurrency} onChange={event => setPortfolioCurrency(event.target.value)}><option>BRL</option><option>USD</option><option>EUR</option></select></Field>
                  <Field label={t("Portfolio country (holiday calendar)")}><select required className={inputClass} value={portfolioCountry} onChange={event => setPortfolioCountry(event.target.value)}><option value="BR">{t("Brazil")}</option><option value="US">{t("United States")}</option><option value="GB">{t("United Kingdom")}</option><option value="DE">{t("Germany")}</option><option value="FR">{t("France")}</option><option value="CH">{t("Switzerland")}</option><option value="JP">{t("Japan")}</option><option value="CA">{t("Canada")}</option><option value="MX">{t("Mexico")}</option><option value="AU">{t("Australia")}</option><option value="NZ">{t("New Zealand")}</option></select></Field>
                  <Field label={t("Investor (optional)")}><select className={inputClass} value={selectedInvestorId} onChange={event => setSelectedInvestorId(event.target.value)}><option value="">{t("No investor linked")}</option>{investors.map(item => <option key={item.id} value={item.id}>{item.name} · {item.type === 'INDIVIDUAL' ? t("Individual") : t("Institutional")}</option>)}</select></Field>
                  <button disabled={submitting} className={buttonClass}>{t("Create portfolio")}</button>
                </form>
              </section>
            </div>
          )}

          {tab === 'investors' && (
            <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_380px]">
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title={t("Investors and clients")} subtitle={t("Individual and institutional investor records. CPF/CNPJ is masked after creation.")} />
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[650px] text-left text-sm">
                    <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Investor")}</th><th className="px-5 py-3">{t("Type")}</th><th className="px-5 py-3">{t("Document")}</th><th className="px-5 py-3">{t("Contact")}</th><th className="px-5 py-3">{t("Nationality")}</th><th className="px-5 py-3">{t("Tax residence")}</th><th className="px-5 py-3">{t("Status")}</th></tr></thead>
                    <tbody className="divide-y divide-slate-100">
                      {investors.map(item => <tr key={item.id} onClick={() => setSelectedInvestorId(item.id)} className={`cursor-pointer hover:bg-slate-50 ${selectedInvestorId === item.id ? 'bg-blue-50/60' : ''}`}>
                        <td className="px-5 py-4"><p className="font-semibold text-slate-900">{item.name}</p><p className="mt-1 text-xs text-slate-500">{item.email || t("No email")}</p><button type="button" className="mt-2 text-xs font-semibold text-blue-700 hover:underline" onClick={event => { event.stopPropagation(); void beginEditInvestor(item).catch(error => setFormError(error instanceof Error ? t(error.message) : 'Unable to load investor details.')) }}>{t("Edit investor")}</button></td>
                        <td className="px-5 py-4">{item.type === 'INDIVIDUAL' ? t("Individual") : t("Institutional")}</td>
                        <td className="px-5 py-4 font-mono text-xs">{item.documentNumber || '—'}</td>
                        <td className="px-5 py-4 text-slate-500">{item.phone || '—'}</td>
                        <td className="px-5 py-4">{item.nationalityCountryCode}</td><td className="px-5 py-4"><p>{item.taxResidenceCountryCode} · {t(item.taxResidencyStatus)}</p><p className="mt-1 text-xs text-slate-500">{t(item.taxJurisdictionStatus)} · {t(item.nonResidentRegime)}</p></td>
                        <td className="px-5 py-4">{t(item.status)}</td>
                      </tr>)}
                    </tbody>
                  </table>
                  {investors.length === 0 && <EmptyState text="No investors registered yet." />}
                </div>
              </section>
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <h3 className="font-bold">{t(editingInvestorId ? "Edit investor" : "Create investor")}</h3>
                <p className="mt-1 text-xs text-slate-500">{t("Individuals use CPF; institutions use CNPJ. Document numbers are validated and masked in responses.")}</p>
                <form onSubmit={submitInvestor} className="mt-4 space-y-4">
                  <Field label={t("Investor type")}><select className={inputClass} value={investorType} onChange={event => setInvestorType(event.target.value as InvestorType)}><option value="INDIVIDUAL">{t("Individual")}</option><option value="INSTITUTIONAL">{t("Institutional")}</option></select></Field>
                  <Field label={t("Name")}><input required maxLength={150} className={inputClass} value={investorName} onChange={event => setInvestorName(event.target.value)} placeholder={t("Investor or institution name")} /></Field>
                  <Field label={t(investorTaxResidencyStatus === 'BRAZIL_NON_RESIDENT' && investorNonResidentRegime === 'CMN_REGISTERED' ? "Brazilian CPF/CNPJ (required for CMN registration)" : "Brazilian CPF/CNPJ (optional)")}>
                    <input required={investorTaxResidencyStatus === 'BRAZIL_NON_RESIDENT' && investorNonResidentRegime === 'CMN_REGISTERED'}
                      maxLength={20} className={inputClass} value={investorDocumentNumber}
                      onChange={event => setInvestorDocumentNumber(event.target.value)}
                      placeholder={investorType === 'INDIVIDUAL' ? '000.000.000-00' : '00.000.000/0000-00'} />
                  </Field>
                  {editingInvestorId && <p className="text-xs text-slate-500">{t("Leave the document blank to keep the existing masked identifier. Enter a new valid CPF/CNPJ when changing from individual to institutional or vice versa.")}</p>}
                  <Field label={t("Email")}><input type="email" maxLength={254} className={inputClass} value={investorEmail} onChange={event => setInvestorEmail(event.target.value)} /></Field>
                  <Field label={t("Phone")}><input maxLength={30} className={inputClass} value={investorPhone} onChange={event => setInvestorPhone(event.target.value)} /></Field>
                  <div className="border-t border-slate-200 pt-4">
                    <h4 className="font-semibold text-slate-800">{t("Tax residency and international investor profile")}</h4>
                    <p className="mt-1 text-xs text-slate-500">{t("Tax rules are selected from the investor residence, jurisdiction and investment instrument. This profile is not a tax filing.")}</p>
                  </div>
                  <div className="grid gap-3 sm:grid-cols-2">
                    <Field label={t("Nationality / country of origin (ISO-2)")}>
                      <input required maxLength={2} pattern="[A-Za-z]{2}" className={inputClass}
                        value={investorNationalityCountryCode}
                        onChange={event => setInvestorNationalityCountryCode(event.target.value.toUpperCase())}
                        placeholder="BR, US, PT..." />
                    </Field>
                    <Field label={t("Tax residence country (ISO-2)")}>
                      <input required maxLength={2} pattern="[A-Za-z]{2}" className={inputClass} value={investorTaxResidenceCountryCode} onChange={event => {
                        const country = event.target.value.toUpperCase()
                        setInvestorTaxResidenceCountryCode(country)
                        setInvestorTaxResidencyStatus(country === 'BR' ? 'BRAZIL_RESIDENT' : 'BRAZIL_NON_RESIDENT')
                        setInvestorTaxJurisdictionStatus(country === 'BR' ? 'NON_FAVORED' : 'UNVERIFIED')
                        setInvestorNonResidentRegime('NOT_APPLICABLE')
                      }} placeholder="BR, US, PT..." />
                    </Field>
                    <Field label={t("Brazilian tax residency status")}>
                      <select className={inputClass} value={investorTaxResidencyStatus} onChange={event => setInvestorTaxResidencyStatus(event.target.value)}>
                        <option value="BRAZIL_RESIDENT">{t("Brazilian tax resident")}</option><option value="BRAZIL_NON_RESIDENT">{t("Non-resident in Brazil")}</option>
                      </select>
                    </Field>
                    <Field label={t("Foreign tax identification number")}>
                      <input maxLength={80} className={inputClass} value={investorForeignTaxId} onChange={event => setInvestorForeignTaxId(event.target.value)} placeholder={t("TIN / NIF / SSN (if applicable)")} />
                    </Field>
                    <Field label={t("Tax ID issuing country (ISO-2)")}>
                      <input maxLength={2} pattern="[A-Za-z]{2}" className={inputClass} value={investorForeignTaxIdCountryCode} onChange={event => setInvestorForeignTaxIdCountryCode(event.target.value.toUpperCase())} placeholder="US, PT..." />
                    </Field>
                    <Field label={t("Tax jurisdiction classification")}>
                      <select className={inputClass} value={investorTaxJurisdictionStatus} onChange={event => setInvestorTaxJurisdictionStatus(event.target.value)}>
                        <option value="NON_FAVORED">{t("Non-favored jurisdiction")}</option><option value="FAVORED">{t("Favored tax jurisdiction")}</option><option value="UNVERIFIED">{t("Unverified jurisdiction")}</option>
                      </select>
                    </Field>
                    <Field label={t("Brazil non-resident investment regime")}>
                      <select className={inputClass} value={investorNonResidentRegime} onChange={event => setInvestorNonResidentRegime(event.target.value)}>
                        <option value="NOT_APPLICABLE">{t("Not applicable / not confirmed")}</option><option value="CMN_REGISTERED">{t("CMN-compliant non-resident")}</option><option value="STANDARD">{t("Standard non-resident")}</option>
                      </select>
                    </Field>
                    {investorType === 'INSTITUTIONAL' && <Field label={t("Legal entity type")}>
                      <select className={inputClass} value={investorLegalEntityType} onChange={event => setInvestorLegalEntityType(event.target.value)}>
                        <option value="COMPANY">{t("Company")}</option><option value="FUND">{t("Investment fund")}</option><option value="TRUST">{t("Trust")}</option><option value="PENSION_FUND">{t("Pension fund")}</option><option value="SOVEREIGN_WEALTH_FUND">{t("Sovereign wealth fund")}</option><option value="OTHER">{t("Other legal entity")}</option>
                      </select>
                    </Field>}
                    {investorType === 'INSTITUTIONAL' && investorTaxResidenceCountryCode === 'BR' && <Field label={t("Brazilian corporate tax regime")}>
                      <select className={inputClass} value={investorBrazilianTaxRegime} onChange={event => setInvestorBrazilianTaxRegime(event.target.value)}>
                        <option value="NOT_APPLICABLE">{t("Not informed / requires tax review")}</option><option value="LUCRO_REAL">{t("Actual profit (Lucro Real)")}</option><option value="LUCRO_PRESUMIDO">{t("Presumed profit (Lucro Presumido)")}</option><option value="SIMPLES_NACIONAL">{t("Simples Nacional")}</option><option value="OTHER">{t("Other corporate tax regime")}</option>
                      </select>
                    </Field>}
                    <Field label={t("Tax profile effective from")}>
                      <input required type="date" className={inputClass} value={investorTaxProfileEffectiveFrom} onChange={event => setInvestorTaxProfileEffectiveFrom(event.target.value)} />
                    </Field>
                    <div className="rounded-lg border border-slate-200 p-3 space-y-3">
                      <h5 className="text-sm font-semibold text-slate-800">{t("Investor tax collection settings")}</h5>
                      <p className="text-xs text-slate-500">{t("IR and IOF can be enabled independently. Changes create a dated history and do not rewrite prior periods. When a temporary period ends, the previous setting resumes.")}</p>
                      <label className="flex items-center gap-2 text-sm text-slate-700">
                        <input type="checkbox" checked={investorIncomeTaxEnabled} onChange={event => setInvestorIncomeTaxEnabled(event.target.checked)} />
                        {t("Collect income tax (IR)")}
                      </label>
                      <label className="flex items-center gap-2 text-sm text-slate-700">
                        <input type="checkbox" checked={investorIofEnabled} onChange={event => setInvestorIofEnabled(event.target.checked)} />
                        {t("Collect IOF")}
                      </label>
                      <Field label={t("Tax settings effective from")}>
                        <input required type="date" className={inputClass} value={investorTaxSettingsEffectiveFrom} onChange={event => setInvestorTaxSettingsEffectiveFrom(event.target.value)} />
                      </Field>
                      <Field label={t("Tax settings effective until (optional)")}>
                        <input type="date" min={investorTaxSettingsEffectiveFrom} className={inputClass} value={investorTaxSettingsEffectiveTo} onChange={event => setInvestorTaxSettingsEffectiveTo(event.target.value)} />
                      </Field>
                      <Field label={t("Reason for tax settings or exemption")}>
                        <input required={!investorIncomeTaxEnabled || !investorIofEnabled} maxLength={500} className={inputClass} value={investorTaxSettingsReason} onChange={event => setInvestorTaxSettingsReason(event.target.value)} placeholder={t("Reason for this IR / IOF configuration or legal basis for non-collection")} />
                      </Field>
                      <Field label={t("Tax exemption evidence reference (optional)")}>
                        <input maxLength={1000} className={inputClass} value={investorTaxSettingsEvidence} onChange={event => setInvestorTaxSettingsEvidence(event.target.value)} placeholder={t("Secure document reference")} />
                      </Field>
                      {investorTaxSettingsHistory.length > 0 && <div className="border-t border-slate-100 pt-2">
                        <p className="text-xs font-semibold text-slate-600">{t("Previous tax settings")}</p>
                        <ul className="mt-1 space-y-1 text-xs text-slate-500">
                          {[...investorTaxSettingsHistory].sort((a, b) => b.effectiveFrom.localeCompare(a.effectiveFrom)).map(item => <li key={item.id} className="rounded-md bg-slate-50 p-2"><p>{item.effectiveFrom} – {item.effectiveTo || t("No end date")}: IR {item.incomeTaxEnabled ? t("enabled") : t("exempt")}, IOF {item.iofEnabled ? t("enabled") : t("exempt")}</p>{item.reason && <p className="mt-1">{t("Reason")}: {item.reason}</p>}{item.evidenceReference && <p className="mt-1">{t("Evidence")}: {item.evidenceReference}</p>}<p className="mt-1 text-[10px] text-slate-400">{t("Recorded")}: {dateTime(item.createdAt)}</p></li>)}
                        </ul>
                      </div>}
                    </div>
                  </div>
                  {investorTaxResidencyStatus === 'BRAZIL_NON_RESIDENT' && investorNonResidentRegime === 'CMN_REGISTERED' && (
                    <div className="grid gap-3 rounded-lg border border-slate-200 p-3 sm:grid-cols-2">
                      <p className="sm:col-span-2 text-xs text-slate-600">{t("CMN-compliant non-resident registration requires Brazilian CPF/CNPJ, local representative, custodian, settlement bank and registration reference.")}</p>
                      <Field label={t("Brazilian representative")}>
                        <input required maxLength={150} className={inputClass} value={investorBrazilianRepresentativeName} onChange={event => setInvestorBrazilianRepresentativeName(event.target.value)} />
                      </Field>
                      <Field label={t("Brazilian custodian")}>
                        <input required maxLength={150} className={inputClass} value={investorBrazilianCustodianName} onChange={event => setInvestorBrazilianCustodianName(event.target.value)} />
                      </Field>
                      <Field label={t("Brazilian settlement bank")}>
                        <input required maxLength={150} className={inputClass} value={investorBrazilianSettlementBankName} onChange={event => setInvestorBrazilianSettlementBankName(event.target.value)} />
                      </Field>
                      <Field label={t("CMN / CVM / BCB registration reference")}>
                        <input required maxLength={100} className={inputClass} value={investorBrazilianRegistrationReference} onChange={event => setInvestorBrazilianRegistrationReference(event.target.value)} />
                      </Field>
                    </div>
                  )}
                  <Field label={t("Tax documentation reference (TIN evidence, tax residence certificate, W-8BEN, treaty documents)")}>
                    <input maxLength={1000} required={investorTaxTreatyBenefitClaimed} className={inputClass}
                      value={investorTaxDocumentationReference} onChange={event => setInvestorTaxDocumentationReference(event.target.value)}
                      placeholder={t("Document ID, secure file reference or evidence location")} />
                  </Field>
                  <label className="flex items-start gap-2 text-sm text-slate-700">
                    <input type="checkbox" className="mt-1" checked={investorTaxTreatyBenefitClaimed} onChange={event => setInvestorTaxTreatyBenefitClaimed(event.target.checked)} />
                    <span>{t("Investor claims tax treaty benefit (requires validation and supporting documents)")}</span>
                  </label>
                  <div className="flex gap-2">
                    <button disabled={submitting} className={buttonClass}>{t(editingInvestorId ? "Save investor changes" : "Create investor")}</button>
                    {editingInvestorId && <button type="button" disabled={submitting} className={secondaryButtonClass} onClick={resetInvestorForm}>{t("Cancel edit")}</button>}
                  </div>
                </form>
              </section>
            </div>
          )}

          {tab === 'funds' && (
            <>
              <CvmFundOnboarding apiBaseUrl={apiBaseUrl} onImported={loadInstruments} />
              <FundAdministration
                apiBaseUrl={apiBaseUrl}
                preferredFundId={selectedInstrumentId}
                instruments={instruments.map(item => ({
                  id: item.id, code: item.code, name: item.name, assetClass: item.assetClass,
                  cvmCnpj: item.cvmCnpj,
                }))}
              />
            </>
          )}

          {tab === 'corporateActions' && (
            <div className="space-y-5">
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <div className="max-w-3xl">
                  <h3 className="text-lg font-bold text-slate-900">{t("Income / events / proceeds")}</h3>
                  <p className="mt-1 text-sm text-slate-500">{t("Choose the investment category to see only its relevant income and event workflows.")}</p>
                </div>
                <div className="mt-4 grid gap-3 lg:grid-cols-3">
                  <button type="button" onClick={() => setSelectedIncomeEventCategory('funds')} aria-pressed={selectedIncomeEventCategory === 'funds'} className={`flex min-h-24 flex-col items-start justify-center rounded-xl border p-4 text-left transition ${selectedIncomeEventCategory === 'funds' ? 'border-blue-600 bg-blue-50 text-blue-900 ring-2 ring-blue-100' : 'border-slate-200 bg-white text-slate-700 hover:border-blue-300 hover:bg-slate-50'}`}>
                    <span className="font-semibold">{t("Fund interest and amortizations")}</span>
                    <span className="mt-1 text-xs opacity-75">{t("Interest, principal amortization and combined fund distributions.")}</span>
                  </button>
                  <button type="button" onClick={() => setSelectedIncomeEventCategory('fixedIncome')} aria-pressed={selectedIncomeEventCategory === 'fixedIncome'} className={`flex min-h-24 flex-col items-start justify-center rounded-xl border p-4 text-left transition ${selectedIncomeEventCategory === 'fixedIncome' ? 'border-blue-600 bg-blue-50 text-blue-900 ring-2 ring-blue-100' : 'border-slate-200 bg-white text-slate-700 hover:border-blue-300 hover:bg-slate-50'}`}>
                    <span className="font-semibold">{t("Fixed income interest, amortizations & maturities")}</span>
                    <span className="mt-1 text-xs opacity-75">{t("Coupons, principal amortizations and bond maturities.")}</span>
                  </button>
                  <button type="button" onClick={() => setSelectedIncomeEventCategory('listedAssets')} aria-pressed={selectedIncomeEventCategory === 'listedAssets'} className={`flex min-h-24 flex-col items-start justify-center rounded-xl border p-4 text-left transition ${selectedIncomeEventCategory === 'listedAssets' ? 'border-blue-600 bg-blue-50 text-blue-900 ring-2 ring-blue-100' : 'border-slate-200 bg-white text-slate-700 hover:border-blue-300 hover:bg-slate-50'}`}>
                    <span className="font-semibold">{t("Listed market proceeds & events")}</span>
                    <span className="mt-1 text-xs opacity-75">{t("Dividends, JCP, bonuses, subscription rights, splits and capital reductions.")}</span>
                  </button>
                </div>
              </section>
              {selectedIncomeEventCategory === null && (
                <section className="rounded-2xl border border-dashed border-slate-300 bg-slate-50 p-8 text-center">
                  <CalendarDays className="mx-auto text-slate-400" size={28} />
                  <p className="mt-3 text-sm font-semibold text-slate-700">{t("Select a category to continue")}</p>
                  <p className="mt-1 text-xs text-slate-500">{t("The matching registration form and event history will appear here.")}</p>
                </section>
              )}
              {selectedIncomeEventCategory === 'funds' && (
                <section className="space-y-3">
                  <h3 className="text-lg font-bold text-slate-900">{t("Fund interest and amortizations")}</h3>
                  <FundIncomeEvents
                    apiBaseUrl={apiBaseUrl}
                    instruments={instruments
                      .filter(item => ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass))
                      .map(item => ({
                        id: item.id,
                        code: item.code,
                        name: item.name,
                        assetClass: item.assetClass as 'INVESTMENT_FUND' | 'ETF' | 'REAL_ESTATE_FUND',
                        currency: item.currency,
                      }))}
                    portfolios={portfolios.map(item => ({
                      id: item.id, name: item.name, baseCurrency: item.baseCurrency,
                    }))}
                    onSuccess={message => {
                      onSuccess(message)
                      void Promise.all([loadPositions(), loadLots(), loadCashData()])
                    }}
                  />
                </section>
              )}
              {selectedIncomeEventCategory === 'fixedIncome' && (
                <section className="space-y-3">
                  <h3 className="text-lg font-bold text-slate-900">{t("Fixed income interest, amortizations & maturities")}</h3>
                  <BondPaymentEvents
                    apiBaseUrl={apiBaseUrl}
                    onSuccess={message => {
                      onSuccess(message)
                      void Promise.all([loadPositions(), loadLots(), loadCashData()])
                    }}
                  />
                </section>
              )}
              {selectedIncomeEventCategory === 'listedAssets' && (
                <section className="space-y-3">
                  <h3 className="text-lg font-bold text-slate-900">{t("Listed market proceeds & events")}</h3>
                  <ListedAssetCorporateActions
                    apiBaseUrl={apiBaseUrl}
                    instruments={instruments
                      .filter(item => ['EQUITY', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass))
                      .map(item => ({
                        id: item.id,
                        code: item.code,
                        name: item.name,
                        assetClass: item.assetClass as 'EQUITY' | 'ETF' | 'REAL_ESTATE_FUND',
                        currency: item.currency,
                      }))}
                    portfolios={portfolios.map(item => ({
                      id: item.id, name: item.name, baseCurrency: item.baseCurrency,
                    }))}
                    onSuccess={message => {
                      onSuccess(message)
                      void Promise.all([loadPositions(), loadLots(), loadCashData()])
                    }}
                  />
                </section>
              )}
            </div>
          )}
          {tab === 'instruments' && (
            <>
            <div className="grid min-w-0 gap-5 xl:grid-cols-[minmax(0,1fr)_380px]">
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title={t("Instrument catalog")} subtitle={t("Separate views for each asset category.")} />
                <div className="flex flex-wrap gap-2 border-b border-slate-100 p-4">
                  {([{ value: 'ALL', label: 'All' }, { value: 'FIXED_INCOME', label: 'Fixed income' }, { value: 'FUTURES', label: 'Futures' }, { value: 'EQUITY', label: 'Stocks' }, { value: 'OPTIONS', label: 'Options' }, { value: 'INVESTMENT_FUND', label: 'Funds / ETFs / FII' }, { value: 'OTHER', label: 'Others' }] as const).map(item => (
                    <button key={item.value} type="button" onClick={() => {
                        setSelectedAssetClass(item.value)
                      }}
                      className={`rounded-lg px-3 py-2 text-xs font-semibold ${selectedAssetClass === item.value ? 'bg-blue-600 text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'}`}>
                      {t(item.label)}
                    </button>
                  ))}
                </div>
                <form className="flex flex-wrap gap-2 border-b border-slate-100 p-4"
                  onSubmit={event => { event.preventDefault(); setCatalogSearch(catalogSearchInput) }}>
                  <label className="sr-only" htmlFor="catalog-search">{t("Search instruments")}</label>
                  <input id="catalog-search" className={`${inputClass} min-w-0 flex-1`}
                    value={catalogSearchInput} onChange={event => setCatalogSearchInput(event.target.value)}
                    placeholder={t("Code, name, ISIN, issuer or exchange")} />
                  <button type="submit" className={buttonClass}>{t("Search")}</button>
                  <button type="button" className={secondaryButtonClass}
                    onClick={() => { setCatalogSearchInput(''); setCatalogSearch('') }}>{t("Clear")}</button>
                </form>
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[650px] text-left text-sm">
                    <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Instrument")}</th><th className="px-5 py-3">{t("Asset class")}</th><th className="px-5 py-3">{t("Currency")}</th><th className="px-5 py-3">{t("Issuer / exchange")}</th><th className="px-5 py-3">{t("Actions")}</th></tr></thead>
                    <tbody className="divide-y divide-slate-100">
                      {catalogInstruments.map(item => (
                        <tr key={item.id} onClick={() => setSelectedInstrumentId(item.id)} className={`cursor-pointer hover:bg-slate-50 ${selectedInstrumentId === item.id ? 'bg-blue-50/60' : ''}`}>
                          <td className="px-5 py-4"><button type="button" onClick={event => { event.stopPropagation(); startEditingInstrument(item, !item.editableByCurrentUser && item.assetClass !== 'FIXED_INCOME') }} className="text-left font-semibold text-slate-900 hover:underline">{item.personalName || item.name}</button><p className="mt-1 text-xs text-slate-500">{item.code}{item.personalName ? ` · ${item.name}` : ""}</p>{item.assetClass === 'FIXED_INCOME' && item.maturityDate && <p className="mt-1 text-xs font-medium text-blue-700">{t("Maturity:")} {dateOnly(item.maturityDate)}</p>}</td>
                          <td className="px-5 py-4">{assetClasses.find(asset => asset.value === item.assetClass)?.label ?? item.assetClass}</td>
                          <td className="px-5 py-4">{item.currency}</td><td className="px-5 py-4 text-slate-500">{[item.issuer, item.exchange].filter(Boolean).join(' · ') || '—'}</td>
                          <td className="px-5 py-4"><div className="flex flex-wrap gap-2"><button type="button" onClick={event => { event.stopPropagation(); startEditingInstrument(item, !item.editableByCurrentUser && item.assetClass !== 'FIXED_INCOME') }} className={secondaryButtonClass}>{item.editableByCurrentUser ? t("Edit") : item.assetClass === "FIXED_INCOME" ? t("Consultar Cadastro") : t("Personal name")}</button><button type="button" disabled={submitting} onClick={event => { event.stopPropagation(); void removeInstrument(item) }} className={secondaryButtonClass}>{t("Remove")}</button></div></td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                  {instruments.length === 0 && <EmptyState text="No active instruments in the catalog." />}
                </div>
              </section>
              <section className="min-w-0 rounded-2xl border border-slate-200 bg-white p-5">
                <div>
                  <h3 className="font-bold">{t("Instrument registration")}</h3>
                  <p className="mt-1 text-xs text-slate-500">{t("Register an instrument independently of browsing the catalog. Choose the asset type below to display the appropriate registration fields.")}</p>
                </div>
                {!editingPersonalNameOnly && <div className="mt-4">
                  <Field label="Asset type">
                    <select className={inputClass} value={instrumentClass} onChange={event => {
                      const next = event.target.value as AssetClass
                      setInstrumentClass(next)
                      if (next !== 'FUTURES') setInstrumentFuturesPointValue('')
                      if (!['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(next)) setInstrumentFundType('')
                    }}>
                      {assetClasses.map(item => <option key={item.value} value={item.value}>{t(item.label)}</option>)}
                    </select>
                  </Field>
                </div>}
                {instrumentClass === 'FIXED_INCOME' && !editingPersonalNameOnly && (
                  <BondCatalogForm
                    key={`${editingInstrumentId ?? 'new'}-${bondFormVersion}`}
                    apiBaseUrl={apiBaseUrl}
                    initialInstrument={editingInstrumentId
                      ? instruments.find(item => item.id === editingInstrumentId && item.assetClass === 'FIXED_INCOME')
                      : undefined}
                    initialValues={{
                      code: instrumentCode, name: instrumentName, currency: instrumentCurrency,
                      isin: instrumentIsin, issuer: instrumentIssuer, exchange: instrumentExchange,
                    }}
                    onSaved={async saved => {
                      await loadInstruments()
                      setSelectedInstrumentId(saved.id)
                      if (editingInstrumentId) {
                        setEditingInstrumentId(saved.id)
                      } else {
                        resetInstrumentForm()
                        setInstrumentClass('FIXED_INCOME')
                        setBondFormVersion(current => current + 1)
                      }
                      setLocalSuccess(t("Bond master data and payment schedule saved."))
                      onSuccess(t("Bond master data saved successfully."))
                    }}
                    onCancel={() => { resetInstrumentForm(); setInstrumentClass('EQUITY') }}
                  />
                )}
                              {instrumentClass !== 'FIXED_INCOME' && (
                                <section className="rounded-2xl border border-slate-200 bg-white p-5">
                                  <div className="flex items-center justify-between gap-3"><h3 className="font-bold">{editingInstrumentId ? (editingPersonalNameOnly ? t("Personal name") : t("Edit instrument")) : t("Add instrument")}</h3>{editingInstrumentId && <button type="button" onClick={resetInstrumentForm} className={secondaryButtonClass}>{t("Cancel")}</button>}</div>
                                  {editingInstrumentId && editingPersonalNameOnly ? (
                                    <form onSubmit={event => { event.preventDefault(); void savePersonalName() }} className="mt-4 space-y-3">
                                      <Field label={t("Code")}><input readOnly className={`${inputClass} bg-slate-50`} value={instruments.find(item => item.id === editingInstrumentId)?.code ?? ''} /></Field>
                                      <Field label={t("Personal name")}><input required maxLength={150} className={inputClass} value={personalNameDraft} onChange={event => setPersonalNameDraft(event.target.value)} /></Field>
                                      <p className="text-xs text-slate-500">{t("This name applies to your views of the instrument. The official name and code remain unchanged.")}</p>
                                      <div className="flex flex-wrap gap-2"><button disabled={submitting || !personalNameDraft.trim()} className={buttonClass}>{t("Save personal name")}</button><button type="button" disabled={submitting} onClick={() => void savePersonalName(true)} className={secondaryButtonClass}>{t("Clear personal name")}</button></div>
                                    </form>
                                  ) : <form onSubmit={submitInstrument} className="mt-4 space-y-3">
                                    <div className="grid grid-cols-2 gap-3">
                                      <Field label={t("Code")}><input required={!instrumentIsin.trim()} maxLength={40} readOnly={!!editingInstrumentId && !instruments.find(item => item.id === editingInstrumentId)?.editableByCurrentUser} className={`${inputClass} ${editingInstrumentId && !instruments.find(item => item.id === editingInstrumentId)?.editableByCurrentUser ? "bg-slate-50" : ""}`} value={instrumentCode} onChange={event => setInstrumentCode(event.target.value)} placeholder={instrumentExamples[instrumentClass].code} /></Field>
                                      <Field label={t("Currency")}><select className={inputClass} value={instrumentCurrency} onChange={event => setInstrumentCurrency(event.target.value)}><option>BRL</option><option>USD</option><option>EUR</option></select></Field>
                                    </div>
                                    <Field label={t("Official name")}><input required maxLength={150} className={inputClass} value={instrumentName} onChange={event => setInstrumentName(event.target.value)} placeholder={instrumentExamples[instrumentClass].name} /></Field>
                                    <Field label={t("Personal name (optional)")}><input maxLength={150} className={inputClass} value={personalNameDraft} onChange={event => setPersonalNameDraft(event.target.value)} /></Field>
                                    <Field label={t("ISIN")}><input required={!instrumentCode.trim()} maxLength={12} className={inputClass} value={instrumentIsin} onChange={event => setInstrumentIsin(event.target.value)} /></Field>
                                    <div className="grid grid-cols-2 gap-3">
                                      <Field label={t("Issuer")}>
                                        <input className={inputClass} value={issuerCatalogSearch} onChange={event => setIssuerCatalogSearch(event.target.value)} placeholder={t("Search issuer by name or code")} />
                                        <select className={inputClass} value={issuerSelectedId} onChange={event => {
                                          const selected = issuerCatalog.find(item => item.id === event.target.value)
                                          setIssuerSelectedId(event.target.value)
                                          setInstrumentIssuer(selected?.name ?? '')
                                        }}>
                                          <option value="">{t("Select an issuer")}</option>
                                          {issuerCatalog.filter(item => !issuerCatalogSearch || (item.name + ' ' + item.code).toLowerCase().includes(issuerCatalogSearch.toLowerCase())).map(item => <option key={item.id} value={item.id}>{item.name}{item.federal ? ' · Federal' : ''}</option>)}
                                        </select>
                                        <button type="button" className="mt-2 text-xs font-semibold text-blue-700 underline" onClick={() => setCreatingIssuer(value => !value)}>{creatingIssuer ? t("Cancel new issuer") : t("Create new issuer")}</button>
                                        {issuerCatalog.find(item => item.id === issuerSelectedId)?.federal && <div className="mt-2 rounded-lg border border-blue-200 bg-blue-50 p-3 text-xs text-slate-700">
                                          <p className="font-semibold">{t("Federal Treasury issuer — suggested asset codes")}</p>
                                          <p className="mt-1">{t("Use the family code and keep maturity date separate. Do not use the SELIC identifier as the asset code.")}</p>
                                          <div className="mt-2 grid grid-cols-2 gap-x-4 gap-y-1">
                                            <span><b>LFT</b> · {t("Tesouro Selic")}</span><span><b>NTN-B-PRINCIPAL</b> · {t("IPCA+ principal")}</span>
                                            <span><b>NTN-B</b> · {t("IPCA+ semiannual")}</span><span><b>LTN</b> · {t("Prefixado")}</span>
                                            <span><b>NTN-F</b> · {t("Prefixado semiannual")}</span><span><b>NTN-C</b> · {t("IGP-M+")}</span>
                                            <span><b>RendA+</b></span><span><b>Educa+</b></span>
                                          </div>
                                        </div>}
                                        {creatingIssuer && <div className="mt-2 space-y-2 rounded-lg border border-slate-200 p-3">
                                          <input required maxLength={40} className={inputClass} value={newIssuerCode} onChange={event => setNewIssuerCode(event.target.value.toUpperCase())} placeholder={t("Issuer code")} />
                                          <input required maxLength={150} className={inputClass} value={newIssuerName} onChange={event => setNewIssuerName(event.target.value)} placeholder={t("Issuer name")} />
                                          <label className="flex items-center gap-2 text-xs"><input type="checkbox" checked={newIssuerFederal} onChange={event => setNewIssuerFederal(event.target.checked)} />{t("Federal issuer")}</label>
                                          <button type="button" disabled={submitting || !newIssuerCode.trim() || !newIssuerName.trim()} onClick={() => void createCatalogIssuer()} className={secondaryButtonClass}>{t("Save issuer")}</button>
                                        </div>}
                                      </Field>
                                      <Field label={t("Exchange")}><input maxLength={30} className={inputClass} value={instrumentExchange} onChange={event => setInstrumentExchange(event.target.value)} placeholder={instrumentExamples[instrumentClass].exchange} /></Field>
                                    </div>
                                    {instrumentClass === 'FUTURES' && <Field label={t("Point value / contract multiplier")}><input required type="number" min="0.01" step="0.01" className={inputClass} value={instrumentFuturesPointValue} onChange={event => setInstrumentFuturesPointValue(limitDecimalPlaces(event.target.value))} placeholder="0.20" /></Field>}
                                    {['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass) && <Field label={t("CNPJ")}><input inputMode="numeric" autoComplete="off" maxLength={14} pattern="[0-9]{14}" className={inputClass} value={instrumentCnpj} onChange={event => setInstrumentCnpj(event.target.value.replace(/\D/g, '').slice(0, 14))} placeholder="14 digits, numbers only" /><span className="mt-1 block text-xs text-slate-500">{t("Enter the fund's 14-digit CNPJ without punctuation.")}</span></Field>}
                                    {['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass) && <Field label={t("Fund domicile")}><select required className={inputClass} value={instrumentFundDomicile} onChange={event => setInstrumentFundDomicile(event.target.value as FundDomicile)}><option value="ONSHORE">{t("Onshore — Brazilian fund")}</option><option value="OFFSHORE">{t("Offshore — foreign fund")}</option></select><span className="mt-1 block text-xs text-slate-500">{t("Legal domicile of the fund. This is separate from currency, fund type and investor tax residence.")}</span></Field>}
                                    {['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass) && <Field label={t("Fund classification")}><select required className={inputClass} value={instrumentFundType} onChange={event => setInstrumentFundType(event.target.value as FundType | '')}><option value="">{t("Select classification")}</option><option value="EQUITY">{t("Equity")}</option><option value="FIXED_INCOME">{t("Fixed income")}</option><option value="MULTIMARKET">{t("Multimarket")}</option><option value="FOREIGN_EXCHANGE">{t("Foreign exchange")}</option><option value="INDEX">{t("Index")}</option><option value="REAL_ESTATE">{t("Real estate")}</option><option value="COMMODITIES">{t("Commodities")}</option><option value="OTHER">{t("Other")}</option></select><span className="mt-1 block text-xs text-slate-500">{t("Economic classification for future tax rules; not a tax treatment calculation.")}</span></Field>}
                                    {editingInstrumentId && <p className="text-xs text-slate-500">{t("Currency cannot be changed after the instrument has price or transaction history.")}</p>}
                                    <button disabled={submitting} className={buttonClass}>{submitting ? t("Saving...") : editingInstrumentId ? t("Save changes") : t("Add instrument")}</button>
                                  </form>}
                                </section>
                
                              )}
                
              </section>
            </div>
            <FundAdministration
              apiBaseUrl={apiBaseUrl}
              preferredFundId={selectedInstrumentId}
              instruments={instruments.map(item => ({
                id: item.id, code: item.code, name: item.name, assetClass: item.assetClass,
                cvmCnpj: item.cvmCnpj,
              }))}
            />
            </>
          )}

          {tab === 'transactions' && (
            <div className="space-y-5">
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <div className="flex flex-wrap items-center justify-between gap-3"><div><h3 className="font-bold">{t("Record investment operation")}</h3><p className="mt-1 text-xs text-slate-500">{t("Every BUY and SELL requires an explicitly selected portfolio. Operations are idempotent and validated against available quantity.")}</p></div><span className="rounded-full bg-blue-50 px-3 py-1.5 text-xs font-semibold text-blue-700">{selectedPortfolio?.name ?? t("No portfolio selected")}</span></div>
                <div className="mt-5 flex flex-wrap gap-2 rounded-xl bg-slate-100 p-2">
                  {([{ value: 'FIXED_INCOME', label: 'Fixed income' }, { value: 'FUTURES', label: 'Futures' }, { value: 'EQUITY', label: 'Stocks' }, { value: 'OPTIONS', label: 'Options' }, { value: 'FUNDS', label: 'Funds / ETFs / FII' }, { value: 'OTHER', label: 'Others' }] as const).map(item => (
                    <button key={item.value} type="button" onClick={() => setTransactionAssetGroup(item.value)}
                      className={`rounded-lg px-3 py-2 text-xs font-semibold transition ${transactionAssetGroup === item.value ? 'bg-white text-blue-700 shadow-sm' : 'text-slate-500 hover:text-slate-800'}`}>
                      {t(item.label)}
                    </button>
                  ))}
                </div>
                <p className="mt-2 text-xs text-slate-500">
                  {transactionAssetGroup === 'FIXED_INCOME'
                    ? t("Choose a bond from the catalog. Its contractual terms and future payment schedule are maintained on the bond master record.")
                    : transactionAssetGroup === 'FUTURES' ? t("Dedicated futures operations; each contract uses its registered point value.") : transactionAssetGroup === 'OPTIONS' ? t("Dedicated options operations; futures point value is not applicable.") : transactionAssetGroup === 'EQUITY' ? t("Dedicated stock operations.") : transactionAssetGroup === 'FUNDS' ? t("Dedicated funds, ETFs and real-estate funds operations.") : t("Operations for other asset categories.")}
                </p>
                <form onSubmit={submitInvestmentTransaction} className="mt-5 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
                  <Field label={t("Portfolio")}><select required className={inputClass} value={selectedPortfolioId} onChange={event => { setSelectedPortfolioId(event.target.value); setShortSaleConfirmation(null) }}><option value="">{t("Select portfolio")}</option>{portfolios.filter(item => item.status === 'ACTIVE').map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select></Field>
                  <div className="space-y-2">
                    <Field label={t("Search instrument")}><input type="search" className={inputClass} value={transactionInstrumentSearch} onChange={event => setTransactionInstrumentSearch(event.target.value)} placeholder={t("Search by code, name, ISIN or issuer")} /></Field>
                    <Field label={t("Instrument")}><select required className={inputClass} value={transactionInstrumentId} onChange={event => { setTransactionInstrumentId(event.target.value); setTransactionAccountId(''); setShortSaleConfirmation(null) }}><option value="">{t("Select instrument")}</option>{searchableTransactionInstruments.map(item => <option key={item.id} value={item.id}>{item.code} — {item.personalName || item.name}{item.assetClass === 'FIXED_INCOME' && item.maturityDate ? ` · maturity ${dateOnly(item.maturityDate)}` : ''}</option>)}</select></Field>
                    <p className="text-xs text-slate-500">{searchableTransactionInstruments.length} {t("instruments found")}</p>
                  </div>
                  <Field label={t("Settlement account (required)")}><select required className={inputClass} value={transactionAccountId} onChange={event => setTransactionAccountId(event.target.value)}><option value="">{t("Select account for settlement")}</option>{settlementAccounts.filter(account => account.currency === instruments.find(item => item.id === transactionInstrumentId)?.currency).map(account => <option key={account.id} value={account.id}>{account.institutionName} · {account.accountHolder} · {account.accountNumber} ({account.currency})</option>)}</select></Field>
                  <p className="text-xs text-slate-500 sm:col-span-2 xl:col-span-4">{t("Every BUY/SELL operation is linked to this owner account. Only accounts matching the selected instrument currency are available.")}</p>
                  <Field label={t("Side")}><select className={inputClass} value={transactionSide} onChange={event => { setTransactionSide(event.target.value as TransactionSide); setShortSaleConfirmation(null) }}><option value="BUY">{t("BUY")}</option><option value="SELL">{t("SELL")}</option></select></Field>
                  <Field label={t("Quantity")}><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={transactionQuantity} onChange={event => { setTransactionQuantity(event.target.value); setShortSaleConfirmation(null) }} /></Field>
                  <Field label={t("Unit price")}><input required type="number" min="0.01" step="0.01" className={inputClass} value={transactionPrice} onChange={event => { setTransactionPrice(limitDecimalPlaces(event.target.value)); setShortSaleConfirmation(null) }} /></Field>
                  <Field label={t("Fees")}><input required type="number" min="0" step="0.01" className={inputClass} value={transactionFees} onChange={event => { setTransactionFees(limitDecimalPlaces(event.target.value)); setShortSaleConfirmation(null) }} /></Field>
                  {transactionSide === 'SELL' && transactionAssetGroup === 'FIXED_INCOME' && <>
                    <Field label="Regime tributário"><select className={inputClass} value={taxRegime} onChange={event => setTaxRegime(event.target.value)}><option value="STANDARD_REGRESSIVE">IR regressivo + IOF (padrão)</option><option value="INCOME_TAX_EXEMPT">Isento de IR; IOF conforme prazo</option><option value="EXEMPT">Isento de IR e IOF</option></select></Field>
                    <p className="text-xs text-slate-500 sm:col-span-2">O cálculo automático usa os lotes de aquisição, o prazo de cada lote e considera o IOF antes do IR. Selecione isenção apenas quando confirmada para o título.</p>
                  </>}
                  {transactionSide === 'SELL' && <>
                    <Field label="IR efetivo informado pela instituição (opcional)"><input type="number" min="0" step="0.01" className={inputClass} value={manualIncomeTaxAmount} onChange={event => setManualIncomeTaxAmount(limitDecimalPlaces(event.target.value))} placeholder="Em branco = manter cálculo automático" /></Field>
                    <Field label="IOF efetivo informado pela instituição (opcional)"><input type="number" min="0" step="0.01" className={inputClass} value={manualIofAmount} onChange={event => setManualIofAmount(limitDecimalPlaces(event.target.value))} placeholder="Em branco = manter cálculo automático" /></Field>
                    {(manualIncomeTaxAmount !== '' || manualIofAmount !== '') && <>
                      <Field label="Motivo do ajuste manual"><input required className={inputClass} value={manualTaxReason} onChange={event => setManualTaxReason(event.target.value)} placeholder="Ex.: informe de rendimentos / nota da corretora" /></Field>
                      <Field label="Referência ou evidência (opcional)"><input className={inputClass} value={taxEvidenceReference} onChange={event => setTaxEvidenceReference(event.target.value)} placeholder="Documento, protocolo ou observação" /></Field>
                    </>}
                  </>}
                  <Field label={t("Trade date")}><input required type="date" className={inputClass} value={tradeDate} onChange={event => { setTradeDate(event.target.value); setShortSaleConfirmation(null) }} /></Field>
                  <Field label={t("Settlement date")}><input required type="date" min={tradeDate} className={inputClass} value={settlementDate} onChange={event => { setSettlementDate(event.target.value); setShortSaleConfirmation(null) }} /></Field>

                  <div className="sm:col-span-2 xl:col-span-4"><button disabled={submitting || !selectedPortfolioId || !transactionInstrumentId || !transactionAccountId} className={buttonClass}>{t("Record")} {transactionSide.toLowerCase()}</button></div>
                </form>
                {shortSaleConfirmation && (
                  <div role="alert" className="mt-4 rounded-xl border border-amber-300 bg-amber-50 p-4">
                    <h4 className="font-bold text-amber-950">{t("Attention: sale exceeds the current position")}</h4>
                    <p className="mt-1 text-sm text-amber-900">{t("Confirming this operation will open or increase a short position. The platform records the position; it does not verify borrow availability or execute a broker order.")}</p>
                    <dl className="mt-3 grid grid-cols-3 gap-3 text-sm">
                      <div><dt className="text-xs text-amber-800">{t("Available")}</dt><dd className="font-semibold text-amber-950">{quantity(Number(shortSaleConfirmation.availableQuantity))}</dd></div>
                      <div><dt className="text-xs text-amber-800">{t("Requested")}</dt><dd className="font-semibold text-amber-950">{quantity(Number(shortSaleConfirmation.requestedQuantity))}</dd></div>
                      <div><dt className="text-xs text-amber-800">{t("Short quantity")}</dt><dd className="font-semibold text-amber-950">{quantity(Number(shortSaleConfirmation.shortQuantity))}</dd></div>
                    </dl>
                    <div className="mt-4 flex flex-wrap gap-2">
                      <button type="button" disabled={submitting} onClick={() => setShortSaleConfirmation(null)} className={secondaryButtonClass}>{t("Cancel")}</button>
                      <button type="button" disabled={submitting} onClick={() => void confirmShortSale()} className={buttonClass}>{t("Confirm short sale")}</button>
                    </div>
                  </div>
                )}
              </section>
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title={t("Investment operations")} subtitle={t("Most recent operations for the selected portfolio.")} action={<button type="button" onClick={() => void loadTransactions()} className={secondaryButtonClass}><RefreshCw size={15} />{t("Refresh")}</button>} />
                {loadingTransactions ? <EmptyState text="Loading investment operations..." /> : (
                  <div className="overflow-x-auto">
                    <table className="w-full min-w-[1050px] text-left text-sm">
                      <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Date")}</th><th className="px-5 py-3">{t("Instrument")}</th><th className="px-5 py-3">{t("Settlement account")}</th><th className="px-5 py-3">{t("Side")}</th><th className="px-5 py-3">{t("Quantity")}</th><th className="px-5 py-3">{t("Unit price")}</th><th className="px-5 py-3">{t("Net amount")}</th><th className="px-5 py-3">IR / IOF</th><th className="px-5 py-3">{t("Status")}</th><th className="px-5 py-3">{t("Actions")}</th></tr></thead>
                      <tbody className="divide-y divide-slate-100">
                        {transactions.map(item => <tr key={item.id} className={item.status === 'CANCELLED' ? 'bg-slate-50/70 text-slate-500' : ''}><td className="px-5 py-4 text-slate-500">{dateOnly(item.tradeDate)}</td><td className="px-5 py-4"><p className="font-semibold">{item.instrumentCode}</p><p className="text-xs text-slate-500">{instrumentDisplayName(item.instrumentId, item.instrumentName)}</p></td><td className="px-5 py-4"><p className="font-semibold">{item.institutionName ?? t("Legacy / not informed")}</p><p className="text-xs text-slate-500">{item.accountHolder ?? "—"} · {item.accountNumber ?? "—"}</p></td><td className="px-5 py-4"><span className={`rounded-full px-2.5 py-1 text-xs font-bold ${item.side === 'BUY' ? 'bg-blue-50 text-blue-700' : 'bg-amber-50 text-amber-700'}`}>{t(item.side)}</span></td><td className="px-5 py-4">{quantity(item.quantity)}</td><td className="px-5 py-4">{money(item.unitPrice, item.currency)}</td><td className="px-5 py-4 font-semibold">{money(item.netAmount, item.currency)}</td><td className="px-5 py-4 text-xs"><p>IR: {(item.manualIncomeTaxAmount ?? item.calculatedIncomeTaxAmount) == null ? "—" : money((item.manualIncomeTaxAmount ?? item.calculatedIncomeTaxAmount)!, item.currency)}</p><p>IOF: {(item.manualIofAmount ?? item.calculatedIofAmount) == null ? "—" : money((item.manualIofAmount ?? item.calculatedIofAmount)!, item.currency)}</p></td><td className="px-5 py-4">{item.status === 'CANCELLED' ? <span className="inline-flex items-center gap-1 font-semibold text-rose-700"><span aria-hidden="true">✕</span>{t("Cancelled")}</span> : <span>{t(item.status)} · v{item.revision}</span>}</td><td className="px-5 py-4"><div className="flex gap-1">{item.status === 'CONFIRMED' && <><button type="button" className={secondaryButtonClass} onClick={() => beginTransactionCorrection(item)}>{t("Correct")}</button><button type="button" className={secondaryButtonClass} onClick={() => beginTransactionCancellation(item)}>{t("Cancel operation")}</button></>}<button type="button" className={secondaryButtonClass} onClick={() => void showTransactionAudit(item)}>{t("Audit")}</button></div></td></tr>)}
                      </tbody>
                    </table>
                    {transactions.length === 0 && <EmptyState text="No investment operations for this portfolio yet." />}
                  </div>
                )}
                {editingTransaction && (
                  <form onSubmit={submitTransactionCorrection} className="space-y-4 border-t border-slate-100 bg-amber-50/40 p-5">
                    <div className="flex flex-wrap items-start justify-between gap-3">
                      <div><h3 className="font-bold text-slate-900">{t("Correct investment operation")}</h3><p className="text-xs text-slate-500">{editingTransaction.instrumentCode} · {dateOnly(editingTransaction.tradeDate)} {t("· Revision")} {editingTransaction.revision}</p></div>
                      <button type="button" className={secondaryButtonClass} onClick={() => { setEditingTransaction(null); setCorrectionShortConfirmation(null) }}>{t("Cancel")}</button>
                    </div>
                    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                      <Field label={t("Side")}><select className={inputClass} value={correctionSide} onChange={event => setCorrectionSide(event.target.value as TransactionSide)}><option value="BUY">{t("BUY")}</option><option value="SELL">{t("SELL")}</option></select></Field>
                      <Field label={t("Quantity")}><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={correctionQuantity} onChange={event => setCorrectionQuantity(event.target.value)} /></Field>
                      <Field label={t("Unit price")}><input required type="number" min="0.01" step="0.01" className={inputClass} value={correctionUnitPrice} onChange={event => setCorrectionUnitPrice(limitDecimalPlaces(event.target.value))} /></Field>
                      <Field label={t("Fees")}><input required type="number" min="0" step="0.01" className={inputClass} value={correctionFees} onChange={event => setCorrectionFees(limitDecimalPlaces(event.target.value))} /></Field>
                      <Field label={t("Trade date")}><input required type="date" className={inputClass} value={correctionTradeDate} onChange={event => setCorrectionTradeDate(event.target.value)} /></Field>
                      <Field label={t("Settlement date")}><input required type="date" min={correctionTradeDate} className={inputClass} value={correctionSettlementDate} onChange={event => setCorrectionSettlementDate(event.target.value)} /></Field>
                    </div>
                    <Field label={t("Reason for correction")}><textarea required maxLength={500} rows={3} className={inputClass} value={correctionReason} onChange={event => setCorrectionReason(event.target.value)} placeholder={t("Explain what was recorded incorrectly and the source of the correction.")} /></Field>
                    {correctionSide === 'SELL' && <>
                      <div className="rounded-xl border border-slate-200 bg-white p-4">
                        <h4 className="text-sm font-semibold text-slate-800">Corrigir impostos do lançamento (opcional)</h4>
                        <p className="mt-1 text-xs text-slate-500">Informe o IR e/ou IOF efetivamente cobrados. O cálculo anterior permanece no histórico; a correção cria uma nova versão. Se alterar quantidade ou data, o sistema também verifica operações posteriores e solicitará autorização para cancelá-las quando necessário.</p>
                        <div className="mt-3 grid gap-3 sm:grid-cols-2">
                          <Field label="IR efetivo corrigido (R$)"><input type="number" min="0" step="0.01" className={inputClass} value={correctionManualIncomeTaxAmount} onChange={event => setCorrectionManualIncomeTaxAmount(limitDecimalPlaces(event.target.value))} placeholder="Opcional" /></Field>
                          <Field label="IOF efetivo corrigido (R$)"><input type="number" min="0" step="0.01" className={inputClass} value={correctionManualIofAmount} onChange={event => setCorrectionManualIofAmount(limitDecimalPlaces(event.target.value))} placeholder="Opcional" /></Field>
                          <Field label="Referência/evidência (opcional)"><input className={inputClass} value={correctionTaxEvidenceReference} onChange={event => setCorrectionTaxEvidenceReference(event.target.value)} placeholder="Extrato, informe ou protocolo" /></Field>
                          <label className="flex items-center gap-2 text-sm text-slate-700 sm:col-span-2"><input type="checkbox" checked={clearCorrectionManualTaxOverride} onChange={event => { setClearCorrectionManualTaxOverride(event.target.checked); if (event.target.checked) { setCorrectionManualIncomeTaxAmount(""); setCorrectionManualIofAmount(""); setCorrectionTaxEvidenceReference(""); } }} /> Remover valores manuais e voltar à estimativa automática</label>
                        </div>
                      </div>
                    </>}
                    {correctionShortConfirmation && (
                      <div role="alert" className="rounded-xl border border-amber-300 bg-amber-50 p-4">
                        <p className="font-semibold text-amber-950">{t("This correction opens or increases a short position.")}</p>
                        <p className="mt-1 text-sm text-amber-900">{correctionShortConfirmation.message}</p>
                        <dl className="mt-3 grid grid-cols-3 gap-3">
                          <div><dt className="text-xs text-amber-800">{t("Available")}</dt><dd className="font-semibold">{quantity(Number(correctionShortConfirmation.availableQuantity))}</dd></div>
                          <div><dt className="text-xs text-amber-800">{t("Requested")}</dt><dd className="font-semibold">{quantity(Number(correctionShortConfirmation.requestedQuantity))}</dd></div>
                          <div><dt className="text-xs text-amber-800">{t("Short quantity")}</dt><dd className="font-semibold">{quantity(Number(correctionShortConfirmation.shortQuantity))}</dd></div>
                        </dl>
                        <div className="mt-4 flex flex-wrap gap-2">
                          <button type="button" disabled={submitting} className={secondaryButtonClass} onClick={() => setCorrectionShortConfirmation(null)}>{t("Cancel")}</button>
                          <button type="button" disabled={submitting} className={buttonClass} onClick={() => void saveTransactionCorrection(
                            correctionShortConfirmation.shortQuantity,
                            cascadeAuthorization?.action === 'CORRECT',
                            cascadeAuthorization?.reason,
                          )}>{t("Confirm correction and short position")}</button>
                        </div>
                      </div>
                    )}
                    <button disabled={submitting || !correctionReason.trim()} className={buttonClass}>{t("Save correction")}</button>
                    <p className="text-xs text-slate-500">{t("The original values, actor, reason and new revision are preserved. FIFO allocations and later positions are rebuilt; the cash ledger receives compensating entries rather than edits.")}</p>
                  </form>
                )}
                {cancellingTransaction && (
                  <form onSubmit={submitTransactionCancellation} className="space-y-4 border-t border-slate-100 bg-rose-50/50 p-5">
                    <div className="flex flex-wrap items-start justify-between gap-3">
                      <div>
                        <h3 className="font-bold text-slate-900">{t("Cancel investment operation")}</h3>
                        <p className="text-xs text-slate-500">{cancellingTransaction.instrumentCode} · {dateOnly(cancellingTransaction.tradeDate)} · {quantity(cancellingTransaction.quantity)}</p>
                      </div>
                      <button type="button" className={secondaryButtonClass} onClick={() => { setCancellingTransaction(null); setCancellationReason('') }}>{t("Close")}</button>
                    </div>
                    <p className="text-sm text-slate-600">{t("The operation will remain in the history marked as cancelled, but will no longer affect portfolio positions, totals or cash balance.")}</p>
                    <Field label={t("Reason for cancellation")}><textarea required maxLength={500} rows={3} className={inputClass} value={cancellationReason} onChange={event => setCancellationReason(event.target.value)} /></Field>
                    <button disabled={submitting || !cancellationReason.trim()} className={buttonClass}>{t("Confirm cancellation")}</button>
                  </form>
                )}
                {auditTransactionId && (
                  <div className="border-t border-slate-100 bg-slate-50 p-5">
                    <div className="flex items-center justify-between gap-3"><h3 className="font-bold">{t("Immutable transaction audit history")}</h3><button type="button" className={secondaryButtonClass} onClick={() => { setAuditTransactionId(null); setTransactionAuditEntries([]); setTransactionTaxAssessments([]) }}>{t("Close")}</button></div>
                    <div className="mt-3 space-y-3">
                      {transactionAuditEntries.map(entry => (
                        <article key={entry.id} className="rounded-lg border border-slate-200 bg-white p-3">
                          <div className="flex flex-wrap justify-between gap-2"><strong>{t("Revision")} {entry.revision} · {entry.action}</strong><span className="text-xs text-slate-500">{new Intl.DateTimeFormat(getIntlLocale(), { dateStyle: 'short', timeStyle: 'short' }).format(new Date(entry.occurredAt))}</span></div>
                          <p className="mt-1 text-sm text-slate-700">{entry.reason}</p>
                          <p className="mt-1 text-xs text-slate-500">{t("Actor:")} {entry.actor}</p>
                          <details className="mt-2 text-xs"><summary className="cursor-pointer font-semibold text-slate-600">{t("View before and after values")}</summary><div className="mt-2 grid gap-2 md:grid-cols-2"><pre className="overflow-x-auto rounded bg-slate-50 p-2">{entry.beforeValues ? JSON.stringify(JSON.parse(entry.beforeValues), null, 2) : t("No previous version")}</pre><pre className="overflow-x-auto rounded bg-slate-50 p-2">{JSON.stringify(JSON.parse(entry.afterValues), null, 2)}</pre></div></details>
                        </article>
                      ))}
                      {transactionAuditEntries.length === 0 && <p className="text-sm text-slate-500">{t("No audit entries found.")}</p>}
                    </div>
                    <div className="mt-5 border-t border-slate-200 pt-4">
                      <h4 className="font-semibold text-slate-800">Histórico de IR e IOF</h4>
                      <p className="mt-1 text-xs text-slate-500">Cada ajuste é uma versão imutável. Valores manuais não apagam as estimativas originais.</p>
                      <div className="mt-3 space-y-2">
                        {transactionTaxAssessments.map(entry => (
                          <article key={entry.version} className="rounded-lg border border-slate-200 bg-white p-3">
                            <div className="flex flex-wrap justify-between gap-2"><strong className="text-sm">Versão {entry.version} · {entry.incomeTaxRegime ?? 'Regime não informado'}</strong><span className="text-xs text-slate-500">{new Intl.DateTimeFormat(getIntlLocale(), { dateStyle: 'short', timeStyle: 'short' }).format(new Date(entry.createdAt))}</span></div>
                            <div className="mt-2 grid gap-2 text-xs sm:grid-cols-2">
                              <p>IR calculado: {entry.calculatedIncomeTaxAmount == null ? '—' : money(entry.calculatedIncomeTaxAmount, auditCurrency)}</p>
                              <p>IOF calculado: {entry.calculatedIofAmount == null ? '—' : money(entry.calculatedIofAmount, auditCurrency)}</p>
                              <p>IR informado: {entry.manualIncomeTaxAmount == null ? '—' : money(entry.manualIncomeTaxAmount, auditCurrency)}</p>
                              <p>IOF informado: {entry.manualIofAmount == null ? '—' : money(entry.manualIofAmount, auditCurrency)}</p>
                            </div>
                            {entry.reason && <p className="mt-2 text-xs text-slate-600">Motivo: {entry.reason}</p>}
                            {entry.evidenceReference && <p className="mt-1 text-xs text-slate-500">Evidência: {entry.evidenceReference}</p>}
                            {entry.calculationDetails && <details className="mt-2 text-xs"><summary className="cursor-pointer font-semibold text-slate-600">Detalhamento do cálculo por lote</summary><pre className="mt-2 overflow-x-auto rounded bg-slate-50 p-2">{JSON.stringify(JSON.parse(entry.calculationDetails), null, 2)}</pre></details>}
                          </article>
                        ))}
                        {transactionTaxAssessments.length === 0 && <p className="text-sm text-slate-500">Nenhum lançamento tributário registrado.</p>}
                      </div>
                    </div>
                  </div>
                )}
              </section>
            </div>
          )}

          {tab === 'positions' && (
            <>
            <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
              <SectionHeading title={t("Portfolio positions")} subtitle={t("Event-driven positions, cost basis and market valuation.")} action={<button type="button" onClick={() => void loadPositions()} className={secondaryButtonClass}><RefreshCw size={15} />{t("Refresh positions")}</button>} />
              <div className="flex flex-wrap items-center gap-3 border-b border-slate-100 px-5 py-4">
                <label className="text-xs font-semibold text-slate-500">{t("Portfolio")}</label>
                <select className={`${inputClass} max-w-sm`} value={selectedPortfolioId} onChange={event => { setSelectedPortfolioId(event.target.value); setShortSaleConfirmation(null) }}><option value="">{t("Select portfolio")}</option>{portfolios.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select>
                <label className="text-xs font-semibold text-slate-500">{t("Price policy")}</label>
                <select className={`${inputClass} max-w-xs`} value={pricePolicy} onChange={event => setPricePolicy(event.target.value as PricePolicy)}>
                  <option value="PREFER_PERSONAL">{t("Personal, then official")}</option>
                  <option value="OFFICIAL_ONLY">{t("Official only")}</option>
                  <option value="PERSONAL_ONLY">{t("Personal only")}</option>
                </select>
                {loadingPositions && <span className="text-xs text-slate-400">{t("Refreshing...")}</span>}
              </div>
              {editingAlias && (
                <form className="flex flex-wrap items-end gap-3 border-b border-blue-100 bg-blue-50/50 px-5 py-4" onSubmit={event => { event.preventDefault(); void saveAlias() }}>
                  <Field label={t("Portfolio alias")}><input required maxLength={150} className={inputClass} value={editingAlias.alias} onChange={event => setEditingAlias({ ...editingAlias, alias: event.target.value })} /></Field>
                  <button disabled={submitting || !editingAlias.alias.trim()} className={buttonClass}>{t("Save portfolio alias")}</button>
                  <button type="button" disabled={submitting} className={secondaryButtonClass} onClick={() => void saveAlias(true)}>{t("Clear portfolio alias")}</button>
                  <button type="button" className={secondaryButtonClass} onClick={() => setEditingAlias(null)}>{t("Cancel")}</button>
                </form>
              )}
              <div className="overflow-x-auto">
                <table className="w-full min-w-[1050px] text-left text-sm">
                  <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Instrument")}</th><th className="px-5 py-3">{t("Quantity")}</th><th className="px-5 py-3">{t("Average cost / short entry")}</th><th className="px-5 py-3">{t("Cost basis / short proceeds")}</th><th className="px-5 py-3">{t("Market price")}</th><th className="px-5 py-3">{t("Market value")}</th><th className="px-5 py-3">{t("Unrealized P&L")}</th><th className="px-5 py-3">{t("Realized P&L")}</th></tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {positions.map(item => <tr key={item.id}><td className="px-5 py-4"><p className="font-semibold">{item.instrumentAlias || item.instrumentName}</p><p className="text-xs text-slate-500">{item.instrumentCode}</p><button type="button" className="mt-1 text-xs font-semibold text-blue-600" onClick={() => setEditingAlias({ instrumentId: item.instrumentId, alias: item.instrumentAlias ?? '' })}>{t("Edit portfolio alias")}</button></td><td className="px-5 py-4">{quantity(item.quantity)}</td><td className="px-5 py-4">{money(item.averageCost, item.currency)}</td><td className="px-5 py-4">{money(item.costBasis, item.currency)}</td><td className="px-5 py-4">{money(item.marketPrice, item.currency)}{item.priceSource && <p className="text-xs text-slate-500">{t(item.priceSource)} · {item.priceReferenceDate && dateOnly(item.priceReferenceDate)}</p>}</td><td className="px-5 py-4 font-semibold">{money(item.marketValue, item.currency)}</td><td className={`px-5 py-4 font-semibold ${(item.unrealizedPnl ?? 0) >= 0 ? 'text-green-700' : 'text-red-600'}`}>{money(item.unrealizedPnl, item.currency)}</td><td className="px-5 py-4">{money(item.realizedPnl, item.currency)}</td></tr>)}
                  </tbody>
                </table>
                {positions.length === 0 && <EmptyState text="No positions yet. Record an investment operation to build the portfolio position." />}
              </div>
              <p className="border-t border-slate-100 px-5 py-3 text-xs text-slate-400">{t("Market value and unrealized P&L use the selected price policy. Positions and cost basis remain unchanged.")}</p>
            </section>
            <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
              <SectionHeading
                title={t("Investment lots / cautelas")}
                subtitle={t("Each purchase remains an independent lot. Legacy opening lots preserve only the known balance and cost basis.")}
                action={<button type="button" onClick={() => void loadLots()} className={secondaryButtonClass}><RefreshCw size={15} />{t("Refresh lots")}</button>}
              />
              <div className="border-b border-slate-100 px-5 py-3 text-xs text-slate-500">
                {loadingLots ? t("Loading lots...") : `${lots.length} lot(s) for the selected portfolio`}
              </div>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[1150px] text-left text-sm">
                  <thead className="bg-slate-50 text-xs uppercase text-slate-500">
                    <tr>
                      <th className="px-5 py-3">{t("Instrument / origin")}</th>
                      <th className="px-5 py-3">{t("Acquisition")}</th>
                      <th className="px-5 py-3">{t("Original quantity")}</th>
                      <th className="px-5 py-3">{t("Remaining quantity")}</th>
                      <th className="px-5 py-3">{t("Original cost / proceeds")}</th>
                      <th className="px-5 py-3">{t("Remaining cost / proceeds")}</th>
                      <th className="px-5 py-3">{t("Unit price")}</th>
                      <th className="px-5 py-3">{t("Indexer / rate")}</th>
                      <th className="px-5 py-3">{t("Issue / accrual / maturity")}</th>
                      <th className="px-5 py-3">{t("Coupons / year")}</th>
                      <th className="px-5 py-3">{t("Status")}</th>
                      <th className="px-5 py-3">{t("Bond master")}</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-100">
                    {lots.map(lot => {
                      const closed = lot.quantityRemaining <= 0
                      return (
                        <tr key={lot.id}>
                          <td className="px-5 py-4">
                            <p className="font-semibold">{lot.instrumentCode}</p>
                            <p className="text-xs text-slate-500">{instrumentDisplayName(lot.instrumentId, lot.instrumentName)}</p>
                            <span className="mt-1 inline-flex rounded-full bg-slate-100 px-2 py-0.5 text-[10px] font-bold text-slate-600">
                              {lot.origin === 'SHORT_OPENING' ? t("SHORT OPENING") : lot.origin === 'LEGACY_OPENING' ? t("LEGACY OPENING") : t("PURCHASE")}
                            </span>
                          </td>
                          <td className="px-5 py-4 text-slate-500">{dateOnly(lot.acquisitionDate)}</td>
                          <td className="px-5 py-4">{quantity(lot.quantityOriginal)}</td>
                          <td className="px-5 py-4 font-semibold">{quantity(lot.quantityRemaining)}</td>
                          <td className="px-5 py-4">{money(lot.originalCostBasis, lot.currency)}</td>
                          <td className="px-5 py-4">{money(lot.remainingCostBasis, lot.currency)}</td>
                          <td className="px-5 py-4">{money(lot.acquisitionUnitPrice, lot.currency)}</td>
                          <td className="px-5 py-4">
                            {lot.indexer ?? '—'}
                            {lot.contractedRate !== null ? <p className="text-xs text-slate-500">{t("Rate:")} {lot.contractedRate} {lot.contractedRateUnit === 'PERCENTAGE_POINTS_PER_YEAR' ? t("% p.a.") : lot.contractedRateUnit === 'PERCENTAGE_OF_INDEX' ? t("% of index") : t("(unit missing)")}</p> : null}
                            {lot.preFixedRatePercent !== null ? <p className="text-xs text-slate-500">{t("Pre-fixed:")} {lot.preFixedRatePercent}%</p> : null}
                            {(lot.yieldDayBasis || lot.yieldRateConvention) ? <p className="text-xs text-slate-500">{lot.yieldDayBasis ?? t("Day basis n/a")} · {lot.yieldRateConvention ?? t("Rate convention n/a")}</p> : null}
                          </td>
                          <td className="px-5 py-4"><p>{t("Issue:")} {lot.issueDate ? dateOnly(lot.issueDate) : '—'}</p><p className="text-xs text-slate-500">{t("Accrual:")} {lot.accrualStartDate ? dateOnly(lot.accrualStartDate) : '—'}</p><p className="text-xs text-slate-500">{t("Maturity:")} {lot.maturityDate ? dateOnly(lot.maturityDate) : '—'}</p></td>
                          <td className="px-5 py-4">{lot.couponPaymentsPerYear == null ? '—' : lot.couponPaymentsPerYear === 0 ? t("None") : lot.couponPaymentsPerYear}</td>
                          <td className="px-5 py-4">
                            <span className={closed ? 'rounded-full bg-slate-100 px-2.5 py-1 text-xs font-bold text-slate-500' : 'rounded-full bg-green-50 px-2.5 py-1 text-xs font-bold text-green-700'}>
                              {closed ? t("CLOSED") : t("OPEN")}
                            </span>
                          </td>
                          <td className="px-5 py-4">
                            {instruments.some(instrument => instrument.id === lot.instrumentId && instrument.assetClass === 'FIXED_INCOME') && <span className="text-xs text-slate-400">{t("Bond terms managed in catalog")}</span>}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
                {!loadingLots && lots.length === 0 && <EmptyState text="No investment lots found for this portfolio." />}
              </div>
              <p className="border-t border-slate-100 px-5 py-3 text-xs text-slate-400">{t("Legacy lot-level terms are displayed only when present from historical records. New contractual terms and payment schedules are maintained on the bond master record.")}</p>
            </section>
            </>
          )}

          {tab === 'indices' && <ReferenceIndices apiBaseUrl={apiBaseUrl} onIndicesChanged={() => undefined} />}

          {tab === 'prices' && (
            <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_360px]">
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title={t("Market price history")} subtitle={t("One active price per instrument and market date. Corrections preserve the previous value in audit history.")} />
                <div className="border-b border-slate-100 px-5 py-4">
                  <div className="max-w-xl space-y-2">
                    <Field label={t("Search instrument")}><input type="search" className={inputClass} value={priceInstrumentSearch} onChange={event => setPriceInstrumentSearch(event.target.value)} placeholder={t("Search by code, name, ISIN or issuer")} /></Field>
                    <Field label={t("Instrument")}><select className={inputClass} value={selectedInstrumentId} onChange={event => { setSelectedInstrumentId(event.target.value); setAuditPriceId(null); setPriceAuditEntries([]) }}><option value="">{t("Select instrument")}</option>{priceInstrumentOptions.map(item => <option key={item.id} value={item.id}>{item.code} — {item.personalName || item.name}{item.assetClass === 'FIXED_INCOME' && item.maturityDate ? ` · maturity ${dateOnly(item.maturityDate)}` : ''}</option>)}</select></Field>
                    <p className="text-xs text-slate-500">{searchablePriceInstruments.length} {t("instruments found")}</p>
                  </div>
                </div>
                {loadingPrices ? <EmptyState text="Loading price history..." /> : (
                  <>
                  <div className="overflow-x-auto">
                    <table className="w-full min-w-[900px] text-left text-sm">
                      <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Date")}</th><th className="px-5 py-3">{t("Price")}</th><th className="px-5 py-3">{t("Currency")}</th><th className="px-5 py-3">{t("Source")}</th><th className="px-5 py-3">{t("Status")}</th><th className="px-5 py-3">{t("Actions")}</th></tr></thead>
                      <tbody className="divide-y divide-slate-100">
                        {prices.map(item => <tr key={item.id}>
                          <td className="px-5 py-4 text-slate-500">{new Intl.DateTimeFormat(getIntlLocale(), { timeZone: 'America/Sao_Paulo' }).format(new Date(item.effectiveAt))}</td>
                          <td className="px-5 py-4 font-semibold">{money(item.price, item.currency)}</td>
                          <td className="px-5 py-4">{item.currency}</td>
                          <td className="px-5 py-4">{item.source}</td>
                          <td className="px-5 py-4"><span className={item.status === 'ACTIVE' ? 'rounded-full bg-green-50 px-2 py-1 text-xs font-semibold text-green-700' : 'rounded-full bg-slate-100 px-2 py-1 text-xs font-semibold text-slate-600'}>{t(item.status)}</span></td>
                          <td className="px-5 py-4"><div className="flex flex-wrap gap-1"><button type="button" className={secondaryButtonClass} onClick={() => void showPriceAudit(item)}>{t("Audit")}</button></div>{item.supersededByPriceId && <p className="mt-1 text-[10px] text-slate-400">{t("Replaced by")} {item.supersededByPriceId.slice(0, 8)}</p>}</td>
                        </tr>)}
                      </tbody>
                    </table>
                    {prices.length === 0 && <EmptyState text="No market price snapshots for this instrument." />}
                  </div>
                  {auditPriceId && (
                    <div className="mt-4 rounded-xl border border-slate-200 bg-slate-50 p-4">
                      <div className="flex items-center justify-between gap-3">
                        <h4 className="font-semibold text-slate-900">{t("Immutable price audit history")}</h4>
                        <button type="button" className={secondaryButtonClass} onClick={() => { setAuditPriceId(null); setPriceAuditEntries([]) }}>{t("Close")}</button>
                      </div>
                      <div className="mt-3 space-y-3">
                        {priceAuditEntries.map(entry => (
                          <div key={entry.id} className="border-l-2 border-slate-300 pl-3 text-sm">
                            <div className="flex flex-wrap justify-between gap-2"><strong>{entry.action}</strong><span className="text-xs text-slate-500">{dateTime(entry.occurredAt)}</span></div>
                            <p className="mt-1 text-slate-700">{entry.reason}</p>
                            <p className="mt-1 text-xs text-slate-500">{t("Actor:")} {entry.actor}</p>
                            {(entry.previousPrice !== null || entry.newPrice !== null) && <p className="mt-1 text-xs text-slate-600">{t("Price:")} {entry.previousPrice === null ? '—' : money(entry.previousPrice, selectedInstrument?.currency)} → {entry.newPrice === null ? '—' : money(entry.newPrice, selectedInstrument?.currency)}</p>}
                            {entry.relatedPriceId && <p className="text-xs text-slate-500">{t("Related price:")} {entry.relatedPriceId}</p>}
                          </div>
                        ))}
                        {priceAuditEntries.length === 0 && <p className="text-sm text-slate-500">{t("No audit entries found.")}</p>}
                      </div>
                    </div>
                  )}
                  </>
                )}
              </section>
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <h3 className="font-bold">{t("Record personal price")}</h3>
                <p className="mt-1 text-xs text-slate-500">{t("Manual prices are saved for your user and can be selected when valuing positions.")}</p>
                <form onSubmit={submitPrice} className="mt-4 space-y-4">
                  <Field label={t("Instrument")}><select required className={inputClass} value={selectedInstrumentId} onChange={event => setSelectedInstrumentId(event.target.value)}><option value="">{t("Select instrument")}</option>{priceInstrumentOptions.map(item => <option key={item.id} value={item.id}>{item.code}</option>)}</select></Field>
                  <Field label={t("Price")}><input required type="number" min="0.01" step="0.01" className={inputClass} value={priceValue} onChange={event => setPriceValue(limitDecimalPlaces(event.target.value))} /></Field>
                  <Field label={t("Currency")}><input readOnly className={`${inputClass} bg-slate-50`} value={selectedInstrument?.currency ?? ''} /></Field>
                  <Field label={t("Reason for personal price")}><textarea required maxLength={500} rows={3} className={inputClass} value={manualPriceReason} onChange={event => setManualPriceReason(event.target.value)} placeholder={t("Explain the origin or rationale for this price")} /></Field>
                  <Field label={t("Reference date")}><input required type="date" className={inputClass} value={priceEffectiveAt} onChange={event => setPriceEffectiveAt(event.target.value)} /></Field>
                  <button disabled={submitting || !selectedInstrumentId} className={buttonClass}>{t("Save personal price")}</button>
                </form>
                <div className="mt-6 space-y-3 border-t border-slate-200 pt-4">
                  <h4 className="font-semibold">{t("Personal price history")}</h4>
                  {personalPrices.map(item => <div key={item.id} className="rounded-lg bg-slate-50 p-3 text-sm">
                    <p className="font-semibold">{money(item.price, item.currency)} ? {dateOnly(item.referenceDate)}</p>
                            <p className="text-xs text-slate-600">{item.reason}{item.supersededAt ? ` · ${t("Superseded")}` : ''}</p>
                  </div>)}
                  {personalPrices.length === 0 && <p className="text-xs text-slate-500">{t("No personal prices recorded.")}</p>}
                </div>
              </section>
            </div>
          )}
          {tab === 'cash' && (
            <div className="space-y-5">
              {!selectedPortfolioId ? (
                <section className="rounded-2xl border border-slate-200 bg-white"><EmptyState text="Select a portfolio to view and record cash movements." /></section>
              ) : (
                <>
                  <div className="grid gap-4 sm:grid-cols-3">
                    <Metric title={t("Closing cash balance")} value={money(cashSnapshots[cashSnapshots.length - 1]?.closingBalance ?? 0, cashCurrency)} detail={t("Last calculated daily balance")} icon={<Wallet size={19} />} />
                    <Metric title={t("Total inflows")} value={money(cashSnapshots.reduce((sum, day) => sum + day.inflows, 0), cashCurrency)} detail={t("Since the first recorded cash movement")} icon={<TrendingUp size={19} />} />
                    <Metric title={t("Total outflows")} value={money(cashSnapshots.reduce((sum, day) => sum + day.outflows, 0), cashCurrency)} detail={t("Since the first recorded cash movement")} icon={<TrendingDown size={19} />} />
                  </div>
                  <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_360px]">
                    <div className="space-y-5">
                      <section className="rounded-2xl border border-slate-200 bg-white p-4">
                        <div className="flex flex-wrap items-end gap-3">
                          <div className="min-w-[180px] flex-1"><Field label={t("From date")}><input type="date" max={cashHistoryToDate || undefined} className={inputClass} value={cashHistoryFromDate} onChange={event => setCashHistoryFromDate(event.target.value)} /></Field></div>
                          <div className="min-w-[180px] flex-1"><Field label={t("To date")}><input type="date" min={cashHistoryFromDate || undefined} className={inputClass} value={cashHistoryToDate} onChange={event => setCashHistoryToDate(event.target.value)} /></Field></div>
                          <button type="button" className={secondaryButtonClass} disabled={!cashHistoryFromDate && !cashHistoryToDate} onClick={() => { setCashHistoryFromDate(''); setCashHistoryToDate('') }}>{t("Clear period")}</button>
                          <span className="pb-2 text-xs text-slate-500">{visibleCashEntries.length} / {filteredCashEntries.length} {t("ledger entries shown")}</span>
                        </div>
                      </section>
                      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                        <SectionHeading title={t("Daily cash history")} subtitle={t("Balances are rebuilt from the append-only cash ledger. Each calendar day carries forward the previous closing balance.")} />
                        <div className="overflow-x-auto">
                          <table className="w-full min-w-[760px] text-left text-sm">
                            <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Date")}</th><th className="px-5 py-3">{t("Opening")}</th><th className="px-5 py-3">{t("Inflows")}</th><th className="px-5 py-3">{t("Outflows")}</th><th className="px-5 py-3">{t("Closing")}</th></tr></thead>
                            <tbody className="divide-y divide-slate-100">
                              {filteredCashSnapshots.map(day => <tr key={day.referenceDate}><td className="px-5 py-3 text-slate-500">{dateOnly(day.referenceDate)}</td><td className="px-5 py-3">{money(day.openingBalance, day.currency)}</td><td className="px-5 py-3 text-emerald-700">{money(day.inflows, day.currency)}</td><td className="px-5 py-3 text-rose-700">{money(day.outflows, day.currency)}</td><td className="px-5 py-3 font-semibold">{money(day.closingBalance, day.currency)}</td></tr>)}
                            </tbody>
                          </table>
                          {filteredCashSnapshots.length === 0 && <EmptyState text={cashSnapshots.length === 0 ? "No cash movements recorded for this currency yet." : "No daily cash balances in the selected period."} />}
                        </div>
                      </section>
                      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                        <SectionHeading title={t("Cash ledger")} subtitle={t("Original movements, investment settlements and compensating corrections remain visible.")} />
                        <div className="overflow-x-auto">
                          <table className="w-full min-w-[950px] text-left text-sm">
                            <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Date")}</th><th className="px-5 py-3">{t("Type")}</th><th className="px-5 py-3">{t("Amount")}</th><th className="px-5 py-3">{t("Asset")}</th><th className="px-5 py-3">{t("Source account")}</th><th className="px-5 py-3">{t("Destination account")}</th><th className="px-5 py-3">{t("Description")}</th><th className="px-5 py-3">{t("Reason")}</th><th className="px-5 py-3">{t("Actor")}</th><th className="px-5 py-3">{t("Actions")}</th></tr></thead>
                            <tbody className="divide-y divide-slate-100">
                              {visibleCashEntries.map(entry => <tr key={entry.id}><td className="px-5 py-3 text-slate-500">{dateOnly(entry.effectiveDate)}</td><td className="px-5 py-3 font-semibold">{t(entry.entryType)}</td><td className={`px-5 py-3 font-semibold ${entry.signedAmount >= 0 ? 'text-emerald-700' : 'text-rose-700'}`}>{money(entry.signedAmount, entry.currency)}</td><td className="px-5 py-3">{entry.instrumentId ? (instruments.find(item => item.id === entry.instrumentId)?.code ?? "Asset unavailable") : "—"}</td><td className="px-5 py-3">{entry.sourceAccountId ? (() => { const account = settlementAccounts.find(item => item.id === entry.sourceAccountId); return account ? `${account.institutionName} · ${account.accountNumber}` : 'Account unavailable' })() : '—'}</td><td className="px-5 py-3">{entry.destinationAccountId ? (() => { const account = settlementAccounts.find(item => item.id === entry.destinationAccountId); return account ? `${account.institutionName} · ${account.accountNumber}` : 'Account unavailable' })() : '—'}</td><td className="px-5 py-3">{entry.description ?? '—'}</td><td className="px-5 py-3">{entry.reason}</td><td className="px-5 py-3 text-xs text-slate-500">{entry.actor}</td><td className="px-5 py-3"><div className="flex gap-2">{entry.entryType !== 'REVERSAL' && !entry.sourceTransactionId && <><button type="button" className={secondaryButtonClass} onClick={() => { setEditingCashEntry(entry); setCashEntryType(entry.entryType as CashEntryType); setCashEffectiveDate(entry.effectiveDate); setCashCurrency(entry.currency); setCashAmount(String(entry.entryType === 'ADJUSTMENT' ? entry.signedAmount : Math.abs(entry.signedAmount))); setCashDescription(entry.description ?? ''); setCashReason(''); setCashSourceAccountId(entry.sourceAccountId ?? ''); setCashDestinationAccountId(entry.destinationAccountId ?? ''); setCashInstrumentId(entry.instrumentId ?? ''); setReversingCashEntry(null) }}>{t("Edit")}</button><button type="button" className={secondaryButtonClass} onClick={() => { setReversingCashEntry(entry); setEditingCashEntry(null); setCashReversalReason('') }}>{t("Reverse")}</button></>}</div></td></tr>)}
                            </tbody>
                          </table>
                          {filteredCashEntries.length > 10 && !hasCashHistoryPeriod && (
                            <div className="flex justify-center border-t border-slate-100 p-3">
                              <button type="button" className={secondaryButtonClass} onClick={() => setCashHistoryExpanded(value => !value)}>
                                {cashHistoryExpanded ? t("Show latest 10") : t("Show all entries")}
                              </button>
                            </div>
                          )}
                          {filteredCashEntries.length === 0 && <EmptyState text={cashEntries.length === 0 ? "No cash ledger entries yet." : "No ledger entries in the selected period."} />}
                        </div>
                        {reversingCashEntry && (
                          <form onSubmit={submitCashReversal} className="border-t border-slate-100 bg-amber-50/50 p-4">
                            <div className="flex items-start justify-between gap-3"><div><h4 className="font-semibold text-slate-900">{t("Reverse cash entry")}</h4><p className="text-xs text-slate-500">{t(reversingCashEntry.entryType)} · {money(reversingCashEntry.signedAmount, reversingCashEntry.currency)}</p></div><button type="button" className={secondaryButtonClass} onClick={() => setReversingCashEntry(null)}>{t("Cancel")}</button></div>
                            <div className="mt-3 grid gap-3 sm:grid-cols-2"><Field label={t("Reversal effective date")}><input required type="date" min={reversingCashEntry.effectiveDate} className={inputClass} value={cashReversalDate} onChange={event => setCashReversalDate(event.target.value)} /></Field><Field label={t("Reason")}><textarea required maxLength={500} rows={2} className={inputClass} value={cashReversalReason} onChange={event => setCashReversalReason(event.target.value)} /></Field></div>
                            <button disabled={submitting || !cashReversalReason.trim()} className={buttonClass}>{t("Confirm reversal")}</button>
                          </form>
                        )}
                      </section>
                    </div>
                    <div className="space-y-5">
                    <section className="rounded-2xl border border-slate-200 bg-white p-5">
                      <h3 className="font-bold">{editingCashEntry ? t("Correct cash movement") : t("Record cash movement")}</h3>
                      <p className="mt-1 text-xs text-slate-500">{t("Manual entry: select an asset when relevant and enter the amount yourself. No yield, price, tax or payment is calculated automatically. Bank accounts are optional; leave both blank for an unallocated cash movement. Use Source for cash leaving an account and Destination for cash entering an account. Account currency must match the ledger currency.")}</p>
                      <form onSubmit={submitCashEntry} className="mt-4 space-y-4">
                        <Field label={t("Movement type")}><select className={inputClass} value={cashEntryType} onChange={event => setCashEntryType(event.target.value as CashEntryType)}>
                          <option value="CONTRIBUTION">{t("Portfolio contribution / deposit")}</option><option value="WITHDRAWAL">{t("Portfolio withdrawal")}</option><option value="DIVIDEND">{t("Dividend")}</option><option value="INTEREST">{t("Interest")}</option><option value="AMORTIZATION">{t("Amortization")}</option><option value="FEE">{t("Fee")}</option><option value="TAX">{t("Tax")}</option><option value="ADJUSTMENT">{t("Adjustment (+/-)")}</option>
                        </select></Field>
                        <Field label={t("Effective date")}><input required type="date" className={inputClass} value={cashEffectiveDate} onChange={event => setCashEffectiveDate(event.target.value)} /></Field>
                        <Field label={t("Currency")}><input required maxLength={3} minLength={3} className={inputClass} value={cashCurrency} onChange={event => setCashCurrency(event.target.value.toUpperCase())} /></Field>
                        <Field label={t("Related portfolio asset (optional)")}>
                          <select className={inputClass} value={cashInstrumentId} onChange={event => setCashInstrumentId(event.target.value)}>
                            <option value="">{t("No linked asset")}</option>
                            {cashInstrumentId && !positions.some(item => item.instrumentId === cashInstrumentId) && !lots.some(item => item.instrumentId === cashInstrumentId) && <option value={cashInstrumentId}>{instruments.find(item => item.id === cashInstrumentId)?.code ?? t("Legacy asset")}</option>}
                            {instruments.filter(item => positions.some(position => position.instrumentId === item.id) || lots.some(lot => lot.instrumentId === item.id)).map(item => <option key={item.id} value={item.id}>{item.code} — {item.personalName || item.name}</option>)}
                          </select>
                        </Field>
                        <Field label={t("Source account")}><select className={inputClass} value={cashSourceAccountId} onChange={event => setCashSourceAccountId(event.target.value)}><option value="">{t("No source account")}</option>{settlementAccounts.filter(account => account.currency === cashCurrency).map(account => <option key={account.id} value={account.id}>{account.institutionName} · {account.accountNumber} ({account.currency})</option>)}</select></Field>
                        <Field label={t("Destination account")}><select className={inputClass} value={cashDestinationAccountId} onChange={event => setCashDestinationAccountId(event.target.value)}><option value="">{t("No destination account")}</option>{settlementAccounts.filter(account => account.currency === cashCurrency).map(account => <option key={account.id} value={account.id}>{account.institutionName} · {account.accountNumber} ({account.currency})</option>)}</select></Field>
                        <Field label={cashEntryType === 'ADJUSTMENT' ? t('Signed amount (+/-)') : t('Amount')}><input required type="number" min={cashEntryType === 'ADJUSTMENT' ? undefined : '0.01'} step="0.01" className={inputClass} value={cashAmount} onChange={event => setCashAmount(limitDecimalPlaces(event.target.value))} /></Field>
                        <Field label={t("Description")}><input maxLength={500} className={inputClass} value={cashDescription} onChange={event => setCashDescription(event.target.value)} placeholder={t("e.g. Initial cash balance")} /></Field>
                        <Field label={t("Reason / source")}><textarea required maxLength={500} rows={3} className={inputClass} value={cashReason} onChange={event => setCashReason(event.target.value)} placeholder={t("Document the source of this movement.")} /></Field>
                        <div className="flex flex-wrap gap-2"><button disabled={submitting || !cashAmount || !cashReason.trim()} className={buttonClass}>{editingCashEntry ? t("Save correction") : t("Record movement")}</button>{editingCashEntry && <button type="button" className={secondaryButtonClass} onClick={() => { setEditingCashEntry(null); setCashAmount(""); setCashDescription(""); setCashReason(""); setCashSourceAccountId(""); setCashDestinationAccountId(""); setCashInstrumentId("") }}>{t("Cancel edit")}</button>}</div>
                      </form>
                      <p className="mt-4 rounded-lg bg-slate-50 p-3 text-xs text-slate-500">{t("The cash history starts from the first recorded ledger movement. Use the External capital flows section below for owner-level Dinheiro Novo and Saída Definitiva events that are not assigned to a portfolio. If the portfolio already had cash before this ledger was introduced, record an opening contribution or signed adjustment to establish that balance.")}</p>
                    </section>
                    <CapitalFlows apiBaseUrl={apiBaseUrl} />
                    </div>
                  </div>
                </>
              )}
            </div>
          )}
          {tab === 'lending' && (
            <div className="space-y-5">
              {!selectedPortfolioId ? (
                <section className="rounded-2xl border border-slate-200 bg-white"><EmptyState text="Select a portfolio before recording securities lending." /></section>
              ) : (
                <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_380px]">
                  <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                    <SectionHeading title={t("Stock lending and borrowing")} subtitle={t("Track LEND and BORROW contracts by portfolio. Fee rates are stored as annual percentages; no accrual or tax calculation is implied.")} />
                    <div className="overflow-x-auto">
                      <table className="w-full min-w-[1050px] text-left text-sm">
                        <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">{t("Instrument")}</th><th className="px-5 py-3">{t("Direction")}</th><th className="px-5 py-3">{t("Quantity")}</th><th className="px-5 py-3">{t("Annual fee")}</th><th className="px-5 py-3">{t("Period")}</th><th className="px-5 py-3">{t("Account")}</th><th className="px-5 py-3">{t("Status")}</th><th className="px-5 py-3">{t("Action")}</th></tr></thead>
                        <tbody className="divide-y divide-slate-100">
                          {lendingContracts.map(contract => (
                            <tr key={contract.id}>
                              <td className="px-5 py-3"><p className="font-semibold">{contract.instrumentCode}</p><p className="text-xs text-slate-500">{instrumentDisplayName(contract.instrumentId, contract.instrumentName)}</p></td>
                              <td className="px-5 py-3">{contract.direction === 'LEND' ? t("Lending") : t("Borrowing")}</td>
                              <td className="px-5 py-3">{quantity(contract.quantity)}</td>
                              <td className="px-5 py-3">{contract.annualFeeRate .toLocaleString(getIntlLocale())}{t("% p.a.")}</td>
                              <td className="px-5 py-3">{dateOnly(contract.startDate)} – {contract.endDate ? dateOnly(contract.endDate) : t("Open-ended")}</td>
                              <td className="px-5 py-3"><p>{contract.institutionName}</p><p className="text-xs text-slate-500">{contract.accountNumber}</p></td>
                              <td className="px-5 py-3">{t(contract.status)}</td>
                              <td className="px-5 py-3">{contract.status === 'OPEN' && <button type="button" className={secondaryButtonClass} onClick={() => { setClosingLendingContractId(contract.id); setLendingCloseReason('') }}>{t("Close")}</button>}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                      {lendingContracts.length === 0 && <EmptyState text="No securities lending contracts recorded for this portfolio." />}
                    </div>
                    {closingLendingContractId && (
                      <form onSubmit={submitLendingClose} className="border-t border-slate-100 bg-amber-50/50 p-4">
                        <div className="flex flex-wrap items-center justify-between gap-3"><h4 className="font-semibold">{t("Close lending contract")}</h4><button type="button" className={secondaryButtonClass} onClick={() => setClosingLendingContractId(null)}>{t("Cancel")}</button></div>
                        <div className="mt-3 flex flex-wrap gap-3"><div className="min-w-[240px] flex-1"><Field label={t("Reason for closing")}><textarea required maxLength={500} rows={2} className={inputClass} value={lendingCloseReason} onChange={event => setLendingCloseReason(event.target.value)} /></Field></div><div className="flex items-end"><button disabled={submitting || !lendingCloseReason.trim()} className={buttonClass}>{t("Confirm close")}</button></div></div>
                      </form>
                    )}
                  </section>
                  <section className="rounded-2xl border border-slate-200 bg-white p-5">
                    <h3 className="font-bold">{t("Record lending contract")}</h3>
                    <p className="mt-1 text-xs text-slate-500">{t("For listed stocks and ETFs. Choose the portfolio and settlement account explicitly.")}</p>
                    <form onSubmit={submitLendingContract} className="mt-4 space-y-4">
                      <Field label={t("Direction")}><select className={inputClass} value={lendingDirection} onChange={event => setLendingDirection(event.target.value as 'LEND' | 'BORROW')}><option value="LEND">{t("Lend my securities")}</option><option value="BORROW">{t("Borrow securities")}</option></select></Field>
                      <Field label={t("Stock / ETF")}><select required className={inputClass} value={lendingInstrumentId} onChange={event => { setLendingInstrumentId(event.target.value); setLendingAccountId('') }}><option value="">{t("Select instrument")}</option>{instruments.filter(item => item.assetClass === 'EQUITY' || item.assetClass === 'ETF').map(item => <option key={item.id} value={item.id}>{item.code} — {item.personalName || item.name}</option>)}</select></Field>
                      <Field label={t("Settlement account")}><select required className={inputClass} value={lendingAccountId} onChange={event => setLendingAccountId(event.target.value)}><option value="">{t("Select account")}</option>{settlementAccounts.filter(account => account.currency === instruments.find(item => item.id === lendingInstrumentId)?.currency).map(account => <option key={account.id} value={account.id}>{account.institutionName} · {account.accountNumber} ({account.currency})</option>)}</select></Field>
                      <Field label={t("Quantity")}><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={lendingQuantity} onChange={event => setLendingQuantity(event.target.value)} /></Field>
                      <Field label={t("Annual fee rate (%)")}><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={lendingAnnualFeeRate} onChange={event => setLendingAnnualFeeRate(event.target.value)} placeholder={t("e.g. 2.5")} /></Field>
                      <Field label={t("Collateral (%) (optional)")}><input type="number" min="0" step="0.00000001" className={inputClass} value={lendingCollateralPercent} onChange={event => setLendingCollateralPercent(event.target.value)} /></Field>
                      <div className="grid grid-cols-2 gap-3"><Field label={t("Start date")}><input required type="date" className={inputClass} value={lendingStartDate} onChange={event => setLendingStartDate(event.target.value)} /></Field><Field label={t("End date (optional)")}><input type="date" min={lendingStartDate} className={inputClass} value={lendingEndDate} onChange={event => setLendingEndDate(event.target.value)} /></Field></div>
                      <Field label={t("Counterparty (optional)")}><input maxLength={150} className={inputClass} value={lendingCounterparty} onChange={event => setLendingCounterparty(event.target.value)} /></Field>
                      <Field label={t("Contract reference (optional)")}><input maxLength={100} className={inputClass} value={lendingContractReference} onChange={event => setLendingContractReference(event.target.value)} /></Field>
                      <Field label={t("Notes (optional)")}><textarea maxLength={500} rows={2} className={inputClass} value={lendingNotes} onChange={event => setLendingNotes(event.target.value)} /></Field>
                      <button disabled={submitting || !selectedPortfolioId || !lendingInstrumentId || !lendingAccountId} className={buttonClass}>{t("Record contract")}</button>
                    </form>
                    <p className="mt-4 rounded-lg bg-slate-50 p-3 text-xs text-slate-500">{t("This records the contract only. Record actual rental income, fees and taxes in Cash & income when they occur; projected provisions are not created.")}</p>
                  </section>
                </div>
              )}
            </div>
          )}

        </>
      )}
      {dependencyPrompt && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/50 p-4" role="dialog" aria-modal="true" aria-labelledby="dependent-operations-title">
          <div className="max-h-[85vh] w-full max-w-2xl overflow-y-auto rounded-2xl bg-white p-6 shadow-2xl">
            <h2 id="dependent-operations-title" className="text-lg font-bold text-slate-950">{t("Later operations depend on this date")}</h2>
            <p className="mt-2 text-sm text-slate-600">{t("Changing the investment history may invalidate the following confirmed operations in this portfolio and asset. You can authorize LedgerFlow to cancel them in reverse chronological order, or cancel them manually. They will remain in the audit history.")}</p>
            <div className="mt-4 max-h-56 overflow-y-auto rounded-xl border border-slate-200">
              {dependencyPrompt.items.map(item => (
                <div key={item.id} className="flex items-center justify-between gap-3 border-b border-slate-100 px-3 py-2 text-sm last:border-0">
                  <div><p className="font-semibold text-slate-800">{item.instrumentCode} · {t(item.side)} · {quantity(item.quantity)}</p><p className="text-xs text-slate-500">{dateOnly(item.tradeDate)}</p></div>
                  <span className="text-xs text-slate-500">v{item.revision}</span>
                </div>
              ))}
            </div>
            <Field label={t("Reason for automatic cancellation")}>
              <textarea rows={2} maxLength={400} className={inputClass} value={dependencyPrompt.reason} onChange={event => setDependencyPrompt(current => current ? { ...current, reason: event.target.value } : current)} />
            </Field>
            <div className="mt-4 flex flex-wrap justify-end gap-2">
              <button type="button" className={secondaryButtonClass} onClick={() => { setDependencyPrompt(null); setCascadeAuthorization(null); setFormError(t("Cancel the later operations manually before retrying this operation.")) }}>{t("I'll cancel them manually")}</button>
              <button type="button" disabled={submitting || !dependencyPrompt.reason.trim()} className={buttonClass} onClick={() => {
                const prompt = dependencyPrompt
                if (!prompt || !prompt.reason.trim()) return
                setCascadeAuthorization({ action: prompt.action, reason: prompt.reason })
                setDependencyPrompt(null)
                if (prompt.action === 'CREATE') void saveInvestmentTransaction(null, true, prompt.reason)
                if (prompt.action === 'CORRECT') void saveTransactionCorrection(null, true, prompt.reason)
                if (prompt.action === 'CANCEL') void saveTransactionCancellation(true, prompt.reason)
              }}>{t("Authorize automatic cancellation and continue")}</button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

function Metric({ title, value, detail, icon }: { title: string; value: string; detail: string; icon: React.ReactNode }) {
  const { t } = useI18n()
  return <div className="rounded-2xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><p className="text-sm text-slate-500">{t(title)}</p><span className="rounded-xl bg-blue-50 p-2.5 text-blue-600">{icon}</span></div><p className="mt-4 break-words text-xl font-bold text-slate-950">{value}</p><p className="mt-1 text-xs text-slate-400">{t(detail)}</p></div>
}

function SummaryRow({ label, value }: { label: string; value: string }) {
  const { t } = useI18n()
  return <div className="flex items-center justify-between gap-4 border-b border-slate-100 pb-3 last:border-0 last:pb-0"><span className="text-sm text-slate-500">{t(label)}</span><span className="text-sm font-semibold text-slate-800">{value}</span></div>
}

function SectionHeading({ title, subtitle, action }: { title: string; subtitle: string; action?: React.ReactNode }) {
  const { t } = useI18n()
  return <div className="flex flex-wrap items-center justify-between gap-3 p-5"><div><h3 className="font-bold text-slate-900">{t(title)}</h3><p className="mt-1 text-xs text-slate-500">{t(subtitle)}</p></div>{action}</div>
}

function EmptyState({ text }: { text: string }) {
  const { t } = useI18n()
  return <div className="px-5 py-10 text-center text-sm text-slate-400">{t(text)}</div>
}
