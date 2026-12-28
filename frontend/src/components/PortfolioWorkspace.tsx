import { useCallback, useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react'
import {
  ArrowLeftRight,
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
import FixedIncomeCouponSchedule from './FixedIncomeCouponSchedule'

type AssetClass =
  | 'FIXED_INCOME'
  | 'EQUITY'
  | 'FUTURES'
  | 'OPTIONS'
  | 'INVESTMENT_FUND'
  | 'ETF'
  | 'REAL_ESTATE_FUND'
  | 'CASH'
  | 'OTHER'

type FundType = 'EQUITY' | 'FIXED_INCOME' | 'MULTIMARKET' | 'FOREIGN_EXCHANGE' | 'INDEX' | 'REAL_ESTATE' | 'COMMODITIES' | 'OTHER'
type SettlementAccount = { id: string; accountNumber: string; accountHolder: string; institutionName: string; currency: string; accountType: string }
type PortfolioStatus = 'ACTIVE' | 'ARCHIVED'
type InstrumentStatus = 'ACTIVE' | 'INACTIVE'
type TransactionSide = 'BUY' | 'SELL'
type ShortSaleConfirmation = { message: string; availableQuantity: string; requestedQuantity: string; shortQuantity: string }
type TransactionAuditEntry = { id: string; investmentTransactionId: string; revision: number; action: string; actor: string; reason: string; occurredAt: string; beforeValues: string | null; afterValues: string }
type TransactionAssetGroup = 'FIXED_INCOME' | 'FUTURES' | 'EQUITY' | 'OPTIONS' | 'FUNDS' | 'OTHER'
type InvestorType = 'INDIVIDUAL' | 'INSTITUTIONAL'

type Investor = {
  id: string
  type: InvestorType
  name: string
  documentNumber: string | null
  email: string | null
  phone: string | null
  status: 'ACTIVE' | 'ARCHIVED'
  createdAt: string
  updatedAt: string
}

type Portfolio = {
  id: string
  name: string
  description: string | null
  baseCurrency: string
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
  issuer: string | null
  exchange: string | null
  maturityDate: string | null
  futuresPointValue: number | null
  fundType: FundType | null
  status: InstrumentStatus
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
  createdAt: string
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

type ReferenceIndex = { id: string; code: string; name: string; periodicity: 'DAILY' | 'MONTHLY'; referencePreviousMonth: boolean; active: boolean; source: string; createdAt: string }

type InvestmentLot = {
  id: string
  portfolioId: string
  instrumentId: string
  instrumentCode: string
  instrumentName: string
  currency: string
  origin: 'PURCHASE' | 'LEGACY_OPENING' | 'SHORT_OPENING'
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

type Tab = 'overview' | 'portfolios' | 'investors' | 'instruments' | 'transactions' | 'positions' | 'prices' | 'indices' | 'cash' | 'lending'

const assetClasses: { value: AssetClass; label: string }[] = [
  { value: 'FIXED_INCOME', label: 'Fixed income' },
  { value: 'EQUITY', label: 'Stocks / equity' },
  { value: 'FUTURES', label: 'Futures' },
  { value: 'OPTIONS', label: 'Options' },
  { value: 'INVESTMENT_FUND', label: 'Investment fund' },
  { value: 'ETF', label: 'ETF' },
  { value: 'REAL_ESTATE_FUND', label: 'Real estate fund (FII)' },
  { value: 'CASH', label: 'Cash' },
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
  return new Intl.NumberFormat('pt-BR', {
    style: 'currency',
    currency,
    maximumFractionDigits: 2,
  }).format(value)
}

function quantity(value: number) {
  return new Intl.NumberFormat('pt-BR', {
    maximumFractionDigits: 8,
  }).format(value)
}

function dateTime(value: string | null) {
  return value ? new Date(value).toLocaleString('pt-BR') : '—'
}

function dateOnly(value: string) {
  return new Date(`${value}T12:00:00`).toLocaleDateString('pt-BR')
}

function Field({
  label,
  children,
}: {
  label: string
  children: ReactNode
}) {
  return (
    <label className="block min-w-0">
      <span className="mb-1.5 block text-xs font-semibold text-slate-600">{label}</span>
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
  const [tab, setTab] = useState<Tab>('overview')
  const [portfolios, setPortfolios] = useState<Portfolio[]>([])
  const [investors, setInvestors] = useState<Investor[]>([])
  const [instruments, setInstruments] = useState<Instrument[]>([])
  const [referenceIndices, setReferenceIndices] = useState<ReferenceIndex[]>([])
  const [settlementAccounts, setSettlementAccounts] = useState<SettlementAccount[]>([])
  const [catalogSearchInput, setCatalogSearchInput] = useState('')
  const [catalogSearch, setCatalogSearch] = useState('')
  const [selectedAssetClass, setSelectedAssetClass] = useState<AssetClass | 'ALL'>('ALL')
  const [transactions, setTransactions] = useState<InvestmentTransaction[]>([])
  const [positions, setPositions] = useState<PortfolioPosition[]>([])
  const [pricePolicy, setPricePolicy] = useState<PricePolicy>('PREFER_PERSONAL')
  const [editingAlias, setEditingAlias] = useState<{ instrumentId: string; alias: string } | null>(null)
  const [lots, setLots] = useState<InvestmentLot[]>([])
  const [editingLot, setEditingLot] = useState<InvestmentLot | null>(null)
  const [contractedRateDraft, setContractedRateDraft] = useState('')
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
  const [selectedInstrumentId, setSelectedInstrumentId] = useState('')
  const [loading, setLoading] = useState(true)
  const [loadingTransactions, setLoadingTransactions] = useState(false)
  const [loadingPositions, setLoadingPositions] = useState(false)
  const [loadingLots, setLoadingLots] = useState(false)
  const [loadingPrices, setLoadingPrices] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [shortSaleConfirmation, setShortSaleConfirmation] = useState<ShortSaleConfirmation | null>(null)
  const [editingTransaction, setEditingTransaction] = useState<InvestmentTransaction | null>(null)
  const [correctionSide, setCorrectionSide] = useState<TransactionSide>('BUY')
  const [correctionQuantity, setCorrectionQuantity] = useState('')
  const [correctionUnitPrice, setCorrectionUnitPrice] = useState('')
  const [correctionFees, setCorrectionFees] = useState('0')
  const [correctionTradeDate, setCorrectionTradeDate] = useState('')
  const [correctionSettlementDate, setCorrectionSettlementDate] = useState('')
  const [correctionReason, setCorrectionReason] = useState('')
  const [correctionShortConfirmation, setCorrectionShortConfirmation] = useState<ShortSaleConfirmation | null>(null)
  const [auditTransactionId, setAuditTransactionId] = useState<string | null>(null)
  const [transactionAuditEntries, setTransactionAuditEntries] = useState<TransactionAuditEntry[]>([])
  const [error, setError] = useState<string | null>(null)
  const [formError, setFormError] = useState<string | null>(null)
  const [localSuccess, setLocalSuccess] = useState<string | null>(null)

  const [portfolioName, setPortfolioName] = useState('')
  const [portfolioDescription, setPortfolioDescription] = useState('')
  const [portfolioCurrency, setPortfolioCurrency] = useState('BRL')
  const [investorType, setInvestorType] = useState<InvestorType>('INDIVIDUAL')
  const [investorName, setInvestorName] = useState('')
  const [investorDocumentNumber, setInvestorDocumentNumber] = useState('')
  const [investorEmail, setInvestorEmail] = useState('')
  const [investorPhone, setInvestorPhone] = useState('')

  const [editingInstrumentId, setEditingInstrumentId] = useState<string | null>(null)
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

  const [transactionAssetGroup, setTransactionAssetGroup] = useState<TransactionAssetGroup>('OTHER')
  const [transactionSide, setTransactionSide] = useState<TransactionSide>('BUY')
  const [transactionInstrumentId, setTransactionInstrumentId] = useState('')
  const [transactionAccountId, setTransactionAccountId] = useState('')
  const [transactionQuantity, setTransactionQuantity] = useState('')
  const [transactionPrice, setTransactionPrice] = useState('')
  const [transactionFees, setTransactionFees] = useState('0')
  const [tradeDate, setTradeDate] = useState(new Date().toISOString().slice(0, 10))
  const [settlementDate, setSettlementDate] = useState(new Date().toISOString().slice(0, 10))
  const [fixedIncomeIndexer, setFixedIncomeIndexer] = useState('')
  const [fixedIncomeRate, setFixedIncomeRate] = useState('')
  const [fixedIncomeRateUnit, setFixedIncomeRateUnit] = useState<'PERCENTAGE_POINTS_PER_YEAR' | 'PERCENTAGE_OF_INDEX' | ''>('')
  const [fixedIncomeIssueDate, setFixedIncomeIssueDate] = useState('')
  const [fixedIncomeAccrualStartDate, setFixedIncomeAccrualStartDate] = useState('')
  const [fixedIncomeMaturity, setFixedIncomeMaturity] = useState('')
  const [fixedIncomeCouponFrequency, setFixedIncomeCouponFrequency] = useState('')
  const [fixedIncomePreFixedRatePercent, setFixedIncomePreFixedRatePercent] = useState('')
  const [fixedIncomeYieldDayBasis, setFixedIncomeYieldDayBasis] = useState<'BUSINESS_DAYS' | 'CALENDAR_DAYS' | ''>('')
  const [fixedIncomeYieldRateConvention, setFixedIncomeYieldRateConvention] = useState<'EXPONENTIAL' | 'LINEAR' | ''>('')
  const [fixedIncomeDayCount, setFixedIncomeDayCount] = useState('')
  const [fixedIncomeAmortization, setFixedIncomeAmortization] = useState('')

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

  const loadReferenceIndices = useCallback(async () => {
    setReferenceIndices(await request<ReferenceIndex[]>('/api/reference-indices'))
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
      setError(loadError instanceof Error ? loadError.message : 'Unable to load investment transactions.')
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
      setError(loadError instanceof Error ? loadError.message : 'Unable to load portfolio positions.')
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
      setError(loadError instanceof Error ? loadError.message : 'Unable to load investment lots.')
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
      setError(loadError instanceof Error ? loadError.message : 'Unable to load instrument prices.')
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
      setError(loadError instanceof Error ? loadError.message : 'Unable to load personal prices.')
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
      setError(loadError instanceof Error ? loadError.message : 'Unable to load cash history.')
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
      setError(loadError instanceof Error ? loadError.message : 'Unable to load securities lending contracts.')
    }
  }, [request, selectedPortfolioId])

  const refreshMasterData = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      await Promise.all([loadPortfolios(), loadInvestors(), loadInstruments(), loadAccounts(), loadReferenceIndices()])
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : 'Unable to load portfolio workspace.')
    } finally {
      setLoading(false)
    }
  }, [loadPortfolios, loadInvestors, loadInstruments, loadAccounts, loadReferenceIndices])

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
  function instrumentDisplayName(instrumentId: string, officialName: string) {
    return instruments.find(item => item.id === instrumentId)?.personalName || officialName
  }
  const catalogInstruments = instruments.filter(item => {
    const query = catalogSearch.trim().toLocaleLowerCase()
    const classMatches = selectedAssetClass === 'ALL'
      || (selectedAssetClass === 'INVESTMENT_FUND'
        ? ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass)
        : selectedAssetClass === 'OTHER'
          ? ['OTHER', 'CASH'].includes(item.assetClass)
          : item.assetClass === selectedAssetClass)
    const queryMatches = !query || [item.code, item.name, item.personalName, item.isin, item.issuer, item.exchange]
      .some(value => value?.toLocaleLowerCase().includes(query))
    return classMatches && queryMatches
  })
  const transactionInstruments = instruments.filter(item => {
    if (transactionAssetGroup === 'FUNDS') {
      return ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(item.assetClass)
    }
    if (transactionAssetGroup === 'OTHER') return ['OTHER', 'CASH'].includes(item.assetClass)
    return item.assetClass === transactionAssetGroup
  })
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
          investorId: selectedInvestorId || null,
        }),
      })
      setPortfolioName('')
      setPortfolioDescription('')
      await loadPortfolios()
      setSelectedPortfolioId(created.id)
      setLocalSuccess('Portfolio created.')
      onSuccess('Portfolio created successfully.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to create portfolio.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitInvestor(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSubmitting(true)
    setFormError(null)
    try {
      const created = await request<Investor>('/api/investors', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          type: investorType,
          name: investorName,
          documentNumber: investorDocumentNumber || null,
          email: investorEmail || null,
          phone: investorPhone || null,
        }),
      })
      setInvestorName('')
      setInvestorDocumentNumber('')
      setInvestorEmail('')
      setInvestorPhone('')
      await loadInvestors()
      setSelectedInvestorId(created.id)
      setLocalSuccess('Investor created. The document number is masked in API responses.')
      onSuccess('Investor created successfully.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to create investor.')
    } finally {
      setSubmitting(false)
    }
  }

  function startEditingInstrument(instrument: Instrument) {
    setEditingInstrumentId(instrument.id)
    setPersonalNameDraft(instrument.personalName ?? '')
    setFormError(null)
    setLocalSuccess(null)
  }

  function resetInstrumentForm() {
    setEditingInstrumentId(null)
    setPersonalNameDraft('')
    setInstrumentCode('')
    setInstrumentName('')
    setInstrumentClass('EQUITY')
    setInstrumentCurrency('BRL')
    setInstrumentIsin('')
    setInstrumentIssuer('')
    setInstrumentExchange('')
    setInstrumentMaturity('')
    setInstrumentFuturesPointValue('')
    setInstrumentFundType('')
    setFormError(null)
  }

  async function submitInstrument(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSubmitting(true)
    setFormError(null)
    try {
      const saved = await request<Instrument>(
        '/api/instruments',
        {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          code: instrumentCode,
          name: instrumentName,
          assetClass: instrumentClass,
          currency: instrumentCurrency,
          isin: instrumentIsin || null,
          issuer: instrumentIssuer || null,
          exchange: instrumentExchange || null,
          maturityDate: instrumentMaturity || null,
          futuresPointValue: instrumentClass === 'FUTURES' ? instrumentFuturesPointValue : null,
          fundType: ['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass) ? instrumentFundType || null : null,
        }),
      })
      if (personalNameDraft.trim()) {
        await request<void>(portfolioRoute('personalName', { instrumentId: saved.id }), {
          method: 'PUT', headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ personalName: personalNameDraft }),
        })
      }
      resetInstrumentForm()
      await loadInstruments()
      setSelectedInstrumentId(saved.id)
      const message = 'Instrument added to the catalog.'
      setLocalSuccess(message)
      onSuccess(message)
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to save instrument.')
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
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to save personal name.')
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
      onSuccess('Instrument removed from the active catalog.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to remove instrument.')
    } finally {
      setSubmitting(false)
    }
  }

  async function saveInvestmentTransaction(confirmedShortQuantity: string | null) {
    setSubmitting(true)
    setFormError(null)
    try {
      const response = await apiFetch(apiBaseUrl + '/api/investment-transactions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() },
        body: JSON.stringify({
          portfolioId: selectedPortfolioId, instrumentId: transactionInstrumentId, accountId: transactionAccountId, side: transactionSide,
          quantity: transactionQuantity, unitPrice: transactionPrice, fees: transactionFees || '0',
          tradeDate, settlementDate, confirmedShortQuantity,
          fixedIncomeTerms: transactionAssetGroup === 'FIXED_INCOME' && transactionSide === 'BUY'
            ? { indexer: fixedIncomeIndexer || null, contractedRate: fixedIncomeRate || null,
                contractedRateUnit: fixedIncomeRateUnit || null, issueDate: fixedIncomeIssueDate || null,
                accrualStartDate: fixedIncomeAccrualStartDate || null, maturityDate: fixedIncomeMaturity || null,
                couponPaymentsPerYear: fixedIncomeCouponFrequency === '' ? null : Number(fixedIncomeCouponFrequency),
                preFixedRatePercent: fixedIncomePreFixedRatePercent === '' ? null : fixedIncomePreFixedRatePercent,
                yieldDayBasis: fixedIncomeYieldDayBasis || null,
                yieldRateConvention: fixedIncomeYieldRateConvention || null,
                dayCountConvention: fixedIncomeDayCount || null, amortizationType: fixedIncomeAmortization || null }
            : null,
        }),
      })
      const payload = await response.json() as (InvestmentTransaction | ShortSaleConfirmation) & { message?: string }
      if (response.status === 409 && 'shortQuantity' in payload) {
        setShortSaleConfirmation(payload as ShortSaleConfirmation)
        return
      }
      if (!response.ok) throw new Error(payload.message || ('Request failed: HTTP ' + response.status))
      setShortSaleConfirmation(null)
      setTransactionQuantity(''); setTransactionPrice(''); setTransactionFees('0')
      setFixedIncomeIndexer(''); setFixedIncomeRate(''); setFixedIncomeRateUnit('')
      setFixedIncomeIssueDate(''); setFixedIncomeAccrualStartDate(''); setFixedIncomeMaturity(''); setFixedIncomeCouponFrequency(''); setFixedIncomePreFixedRatePercent(''); setFixedIncomeYieldDayBasis(''); setFixedIncomeYieldRateConvention(''); setFixedIncomeDayCount(''); setFixedIncomeAmortization('')
      await Promise.all([loadTransactions(), loadPositions(), loadLots()])
      setLocalSuccess('Investment transaction recorded successfully.')
      onSuccess('Investment transaction recorded successfully.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to record investment transaction.')
    } finally { setSubmitting(false) }
  }

  async function submitInvestmentTransaction(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedPortfolioId || !transactionInstrumentId || !transactionAccountId) { setFormError('Select a portfolio, an instrument and a settlement account.'); return }
    setShortSaleConfirmation(null)
    await saveInvestmentTransaction(null)
  }

  async function confirmShortSale() {
    if (shortSaleConfirmation) await saveInvestmentTransaction(shortSaleConfirmation.shortQuantity)
  }
  async function submitLotTerms(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!editingLot) return
    setSubmitting(true)
    setFormError(null)
    try {
      await request<InvestmentLot>(
        '/api/portfolios/' + editingLot.portfolioId + '/lots/' + editingLot.id + '/terms',
        {
          method: 'PUT',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            indexer: editingLot.indexer || null,
            contractedRate: contractedRateDraft === '' ? null : contractedRateDraft,
            contractedRateUnit: editingLot.contractedRateUnit,
            issueDate: editingLot.issueDate || null,
            accrualStartDate: editingLot.accrualStartDate || null,
            maturityDate: editingLot.maturityDate || null,
            couponPaymentsPerYear: editingLot.couponPaymentsPerYear,
            preFixedRatePercent: editingLot.preFixedRatePercent,
            yieldDayBasis: editingLot.yieldDayBasis,
            yieldRateConvention: editingLot.yieldRateConvention,
            dayCountConvention: editingLot.dayCountConvention,
            amortizationType: editingLot.amortizationType,
          }),
        },
      )
      setEditingLot(null)
      await loadLots()
      setLocalSuccess('Investment lot contract terms updated. Previous terms were preserved in the audit history.')
      onSuccess('Investment lot contract terms updated.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to update investment lot terms.')
    } finally {
      setSubmitting(false)
    }
  }

  function beginTransactionCorrection(item: InvestmentTransaction) {
    setEditingTransaction(item)
    setCorrectionSide(item.side)
    setCorrectionQuantity(String(item.quantity))
    setCorrectionUnitPrice(String(item.unitPrice))
    setCorrectionFees(String(item.fees))
    setCorrectionTradeDate(item.tradeDate)
    setCorrectionSettlementDate(item.settlementDate)
    setCorrectionReason('')
    setCorrectionShortConfirmation(null)
    setFormError(null)
  }

  async function saveTransactionCorrection(confirmedShortQuantity: string | null) {
    if (!editingTransaction) return
    setSubmitting(true)
    setFormError(null)
    try {
      const response = await apiFetch(`${apiBaseUrl}/api/investment-transactions/${editingTransaction.id}/corrections`, {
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
          allocationMethod: correctionSide === 'SELL' ? 'FIFO' : null,
          reason: correctionReason,
          confirmedShortQuantity,
        }),
      })
      if (!response.ok) {
        const body = await response.json().catch(() => ({})) as ShortSaleConfirmation & { message?: string }
        if (response.status === 409 && body.shortQuantity !== undefined) {
          setCorrectionShortConfirmation(body)
          return
        }
        throw new Error(body.message || 'Unable to correct investment transaction.')
      }
      const correctionResult = await response.json() as { reprocessingStatus: string; calculationRevision: number; report: string[] }
      setEditingTransaction(null)
      setCorrectionShortConfirmation(null)
      setCorrectionReason('')
      setAuditTransactionId(null)
      setTransactionAuditEntries([])
      await Promise.all([loadTransactions(), loadPositions(), loadLots()])
      const reportMessage = (correctionResult.report ?? []).join(' ')
      setLocalSuccess('Investment transaction corrected. Calculation revision ' + correctionResult.calculationRevision + ': ' + reportMessage)
      onSuccess('Investment transaction corrected and portfolio projections rebuilt.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to correct investment transaction.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitTransactionCorrection(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!correctionReason.trim()) {
      setFormError('A correction reason is required.')
      return
    }
    await saveTransactionCorrection(null)
  }

  async function showTransactionAudit(item: InvestmentTransaction) {
    setAuditTransactionId(item.id)
    setTransactionAuditEntries([])
    try {
      const entries = await request<TransactionAuditEntry[]>(`/api/investment-transactions/${item.id}/audit`)
      setTransactionAuditEntries(entries)
    } catch (auditError) {
      setFormError(auditError instanceof Error ? auditError.message : 'Unable to load transaction audit history.')
    }
  }

  async function submitPrice(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedInstrument) {
      setFormError('Select an instrument.')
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
      setLocalSuccess('Personal price recorded. Shared prices remain unchanged.')
      onSuccess('Personal price recorded successfully.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to record personal price.')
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
      onSuccess(remove ? 'Personal name removed.' : 'Personal name saved.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to save personal name.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitCashEntry(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedPortfolioId) {
      setFormError('Select a portfolio first.')
      return
    }
    if (!cashSourceAccountId && !cashDestinationAccountId) {
      setFormError('Select at least one source or destination account for this cash movement.')
      return
    }
    if (cashSourceAccountId && cashSourceAccountId === cashDestinationAccountId) {
      setFormError('Source and destination accounts must be different.')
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
      setLocalSuccess('Cash movement recorded. Daily cash balances were recalculated.')
      onSuccess('Cash ledger movement recorded successfully.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to record cash movement.')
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
      setLocalSuccess('Cash entry reversed with a new compensating ledger record. Original history was preserved.')
      onSuccess('Cash ledger entry reversed successfully.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to reverse cash entry.')
    } finally {
      setSubmitting(false)
    }
  }

  async function submitLendingContract(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!selectedPortfolioId || !lendingInstrumentId || !lendingAccountId) {
      setFormError('Select a portfolio, stock/ETF and settlement account.')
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
      setLocalSuccess('Securities lending contract recorded.')
      onSuccess('Securities lending contract recorded.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to record securities lending contract.')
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
      setLocalSuccess('Securities lending contract closed with an audit reason.')
      onSuccess('Securities lending contract closed.')
    } catch (submitError) {
      setFormError(submitError instanceof Error ? submitError.message : 'Unable to close securities lending contract.')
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
      setFormError(auditError instanceof Error ? auditError.message : 'Unable to load price audit history.')
    }
  }

  const tabs: { id: Tab; label: string; icon: React.ReactNode }[] = [
    { id: 'overview', label: 'Overview', icon: <ChartNoAxesCombined size={17} /> },
    { id: 'portfolios', label: 'Portfolios', icon: <BriefcaseBusiness size={17} /> },
    { id: 'investors', label: 'Investors', icon: <Users size={17} /> },
    { id: 'instruments', label: 'Instruments', icon: <Building2 size={17} /> },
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
          <p className="text-xs font-bold uppercase tracking-[0.18em] text-blue-600">Investment management</p>
          <h2 className="mt-1 text-2xl font-bold text-slate-950">Portfolio workspace</h2>
          <p className="mt-1 max-w-2xl text-sm text-slate-500">
            Manage portfolios, instruments, investment operations and mark-to-market positions.
          </p>
        </div>
        <div className="flex flex-wrap items-end gap-3">
          <div className="w-full min-w-[220px] sm:w-64">
            <Field label="Selected portfolio">
              <select className={inputClass} value={selectedPortfolioId} onChange={event => { setSelectedPortfolioId(event.target.value); setShortSaleConfirmation(null); setCashInstrumentId(''); setCashSourceAccountId(''); setCashDestinationAccountId(''); setEditingCashEntry(null) }}>
                <option value="">Choose a portfolio</option>
                {portfolios.filter(item => item.status === 'ACTIVE').map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
              </select>
            </Field>
          </div>
          <button type="button" onClick={() => { void refreshMasterData(); void loadTransactions(); void loadPositions(); void loadLots(); void loadPrices() }} className={secondaryButtonClass}>
            <RefreshCw size={16} /> Refresh workspace
          </button>
        </div>
      </div>

      <div className="flex gap-2 overflow-x-auto rounded-xl border border-slate-200 bg-white p-2">
        {tabs.map(item => (
          <button key={item.id} type="button" onClick={() => setTab(item.id)}
            className={`flex min-h-10 shrink-0 items-center gap-2 rounded-lg px-3 py-2 text-sm font-semibold transition ${tab === item.id ? 'bg-blue-600 text-white' : 'text-slate-500 hover:bg-slate-100 hover:text-slate-800'}`}>
            {item.icon}{item.label}
          </button>
        ))}
      </div>

      {(error || formError) && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700">
          {formError || error}
          <button type="button" onClick={() => { setError(null); setFormError(null) }} className="ml-3 font-bold">Dismiss</button>
        </div>
      )}
      {localSuccess && (
        <div role="status" className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-800">
          {localSuccess}
        </div>
      )}

      {loading ? (
        <div className="rounded-2xl border border-slate-200 bg-white p-12 text-center text-sm text-slate-500">Loading portfolio workspace...</div>
      ) : (
        <>
          {tab === 'overview' && (
            <div className="space-y-6">
              <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-5">
                <Metric title="Portfolios" value={String(portfolios.length)} detail="Registered portfolios" icon={<BriefcaseBusiness size={19} />} />
                <Metric title="Investors" value={String(investors.length)} detail="Individual and institutional clients" icon={<Users size={19} />} />
                <Metric title="Instruments" value={String(instruments.length)} detail="Active catalog instruments" icon={<Building2 size={19} />} />
                <Metric title="Market value" value={money(totalMarketValue, selectedPortfolio?.baseCurrency)} detail="Base-currency positions only; FX pending" icon={<CircleDollarSign size={19} />} />
                <Metric title="Unrealized P&L" value={money(totalUnrealizedPnl, selectedPortfolio?.baseCurrency)} detail="Market value less cost basis" icon={totalUnrealizedPnl >= 0 ? <TrendingUp size={19} /> : <TrendingDown size={19} />} />
              </div>
              <div className="grid gap-4 lg:grid-cols-[1fr_1fr]">
                <section className="rounded-2xl border border-slate-200 bg-white p-5">
                  <div className="flex flex-wrap items-center justify-between gap-3">
                    <div><h3 className="font-bold text-slate-900">Selected portfolio</h3><p className="mt-1 text-xs text-slate-500">Choose the portfolio for operations and positions.</p></div>
                    <select className={`${inputClass} max-w-[220px]`} value={selectedPortfolioId} onChange={event => { setSelectedPortfolioId(event.target.value); setShortSaleConfirmation(null) }}>
                      <option value="">Select portfolio</option>
                      {portfolios.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}
                    </select>
                  </div>
                  {selectedPortfolio ? (
                    <div className="mt-6">
                      <p className="text-2xl font-bold">{selectedPortfolio.name}</p>
                      <p className="mt-1 text-sm text-slate-500">{selectedPortfolio.description || 'No description'}</p>
                      <p className="mt-2 text-xs text-slate-500">Investor: {selectedPortfolio.investorName || 'Not linked'}</p>
                      <div className="mt-4 flex flex-wrap gap-2 text-xs">
                        <span className="rounded-full bg-blue-50 px-3 py-1.5 font-semibold text-blue-700">{selectedPortfolio.baseCurrency}</span>
                        <span className="rounded-full bg-green-50 px-3 py-1.5 font-semibold text-green-700">{selectedPortfolio.status}</span>
                      </div>
                    </div>
                  ) : <EmptyState text="Create a portfolio to start managing investments." />}
                </section>
                <section className="rounded-2xl border border-slate-200 bg-white p-5">
                  <h3 className="font-bold text-slate-900">Portfolio summary</h3>
                  <div className="mt-4 space-y-3">
                    <SummaryRow label="Long cost basis / short proceeds" value={money(totalCostBasis, selectedPortfolio?.baseCurrency)} />
                    <SummaryRow label="Realized P&L" value={money(totalRealizedPnl, selectedPortfolio?.baseCurrency)} />
                    <SummaryRow label="Unrealized P&L" value={money(totalUnrealizedPnl, selectedPortfolio?.baseCurrency)} />
                    <SummaryRow label="Open positions" value={String(positions.length)} />
                    <SummaryRow label="Investment operations" value={String(transactions.length)} />
                  </div>
                  <p className="mt-4 text-xs leading-5 text-slate-400">
                    Position totals include only positions in the portfolio base currency; FX conversion is not implemented yet.
                  </p>
                </section>
              </div>
            </div>
          )}

          {tab === 'portfolios' && (
            <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_360px]">
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title="Portfolios" subtitle="Owner-scoped investment portfolios." />
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[560px] text-left text-sm">
                    <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Name</th><th className="px-5 py-3">Investor</th><th className="px-5 py-3">Base currency</th><th className="px-5 py-3">Status</th><th className="px-5 py-3">Actions</th><th className="px-5 py-3">Created</th></tr></thead>
                    <tbody className="divide-y divide-slate-100">
                      {portfolios.map(item => (
                        <tr key={item.id} onClick={() => setSelectedPortfolioId(item.id)} className={`cursor-pointer hover:bg-slate-50 ${selectedPortfolioId === item.id ? 'bg-blue-50/60' : ''}`}>
                          <td className="px-5 py-4"><p className="font-semibold text-slate-900">{item.name}</p><p className="mt-1 text-xs text-slate-500">{item.description || '—'}</p></td>
                          <td className="px-5 py-4">{item.investorName || "—"}</td><td className="px-5 py-4">{item.baseCurrency}</td><td className="px-5 py-4">{item.status}</td><td className="px-5 py-4 text-slate-500">{dateTime(item.createdAt)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                  {portfolios.length === 0 && <EmptyState text="No portfolios yet." />}
                </div>
              </section>
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <h3 className="font-bold">Create portfolio</h3>
                <form onSubmit={submitPortfolio} className="mt-4 space-y-4">
                  <Field label="Portfolio name"><input required maxLength={120} className={inputClass} value={portfolioName} onChange={event => setPortfolioName(event.target.value)} placeholder="Long-term investments" /></Field>
                  <Field label="Description"><textarea maxLength={500} className={`${inputClass} min-h-20`} value={portfolioDescription} onChange={event => setPortfolioDescription(event.target.value)} placeholder="Investment objective" /></Field>
                  <Field label="Base currency"><select className={inputClass} value={portfolioCurrency} onChange={event => setPortfolioCurrency(event.target.value)}><option>BRL</option><option>USD</option><option>EUR</option></select></Field>
                  <Field label="Investor (optional)"><select className={inputClass} value={selectedInvestorId} onChange={event => setSelectedInvestorId(event.target.value)}><option value="">No investor linked</option>{investors.map(item => <option key={item.id} value={item.id}>{item.name} · {item.type === 'INDIVIDUAL' ? 'Individual' : 'Institutional'}</option>)}</select></Field>
                  <button disabled={submitting} className={buttonClass}>Create portfolio</button>
                </form>
              </section>
            </div>
          )}

          {tab === 'investors' && (
            <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_380px]">
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title="Investors and clients" subtitle="Individual and institutional investor records. CPF/CNPJ is masked after creation." />
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[650px] text-left text-sm">
                    <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Investor</th><th className="px-5 py-3">Type</th><th className="px-5 py-3">Document</th><th className="px-5 py-3">Contact</th><th className="px-5 py-3">Status</th></tr></thead>
                    <tbody className="divide-y divide-slate-100">
                      {investors.map(item => <tr key={item.id} onClick={() => setSelectedInvestorId(item.id)} className={`cursor-pointer hover:bg-slate-50 ${selectedInvestorId === item.id ? 'bg-blue-50/60' : ''}`}>
                        <td className="px-5 py-4"><p className="font-semibold text-slate-900">{item.name}</p><p className="mt-1 text-xs text-slate-500">{item.email || 'No email'}</p></td>
                        <td className="px-5 py-4">{item.type === 'INDIVIDUAL' ? 'Individual' : 'Institutional'}</td>
                        <td className="px-5 py-4 font-mono text-xs">{item.documentNumber || '—'}</td>
                        <td className="px-5 py-4 text-slate-500">{item.phone || '—'}</td>
                        <td className="px-5 py-4">{item.status}</td>
                      </tr>)}
                    </tbody>
                  </table>
                  {investors.length === 0 && <EmptyState text="No investors registered yet." />}
                </div>
              </section>
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <h3 className="font-bold">Create investor</h3>
                <p className="mt-1 text-xs text-slate-500">Individuals use CPF; institutions use CNPJ. Document numbers are validated and masked in responses.</p>
                <form onSubmit={submitInvestor} className="mt-4 space-y-4">
                  <Field label="Investor type"><select className={inputClass} value={investorType} onChange={event => setInvestorType(event.target.value as InvestorType)}><option value="INDIVIDUAL">Individual</option><option value="INSTITUTIONAL">Institutional</option></select></Field>
                  <Field label="Name"><input required maxLength={150} className={inputClass} value={investorName} onChange={event => setInvestorName(event.target.value)} placeholder="Investor or institution name" /></Field>
                  <Field label={investorType === 'INDIVIDUAL' ? 'CPF (optional)' : 'CNPJ (optional)'}><input maxLength={20} className={inputClass} value={investorDocumentNumber} onChange={event => setInvestorDocumentNumber(event.target.value)} placeholder={investorType === 'INDIVIDUAL' ? '000.000.000-00' : '00.000.000/0000-00'} /></Field>
                  <Field label="Email"><input type="email" maxLength={254} className={inputClass} value={investorEmail} onChange={event => setInvestorEmail(event.target.value)} /></Field>
                  <Field label="Phone"><input maxLength={30} className={inputClass} value={investorPhone} onChange={event => setInvestorPhone(event.target.value)} /></Field>
                  <button disabled={submitting} className={buttonClass}>Create investor</button>
                </form>
              </section>
            </div>
          )}

          {tab === 'instruments' && (
            <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_380px]">
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title="Instrument catalog" subtitle="Separate views for each asset category." />
                <div className="flex flex-wrap gap-2 border-b border-slate-100 p-4">
                  {([{ value: 'ALL', label: 'All' }, { value: 'FIXED_INCOME', label: 'Fixed income' }, { value: 'FUTURES', label: 'Futures' }, { value: 'EQUITY', label: 'Stocks' }, { value: 'OPTIONS', label: 'Options' }, { value: 'INVESTMENT_FUND', label: 'Funds / ETFs / FII' }, { value: 'OTHER', label: 'Others' }] as const).map(item => (
                    <button key={item.value} type="button" onClick={() => setSelectedAssetClass(item.value)}
                      className={`rounded-lg px-3 py-2 text-xs font-semibold ${selectedAssetClass === item.value ? 'bg-blue-600 text-white' : 'bg-slate-100 text-slate-600 hover:bg-slate-200'}`}>
                      {item.label}
                    </button>
                  ))}
                </div>
                <form className="flex flex-wrap gap-2 border-b border-slate-100 p-4"
                  onSubmit={event => { event.preventDefault(); setCatalogSearch(catalogSearchInput) }}>
                  <label className="sr-only" htmlFor="catalog-search">Search instruments</label>
                  <input id="catalog-search" className={`${inputClass} min-w-0 flex-1`}
                    value={catalogSearchInput} onChange={event => setCatalogSearchInput(event.target.value)}
                    placeholder="Code, name, ISIN, issuer or exchange" />
                  <button type="submit" className={buttonClass}>Search</button>
                  <button type="button" className={secondaryButtonClass}
                    onClick={() => { setCatalogSearchInput(''); setCatalogSearch('') }}>Clear</button>
                </form>
                <div className="overflow-x-auto">
                  <table className="w-full min-w-[650px] text-left text-sm">
                    <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Instrument</th><th className="px-5 py-3">Asset class</th><th className="px-5 py-3">Currency</th><th className="px-5 py-3">Issuer / exchange</th><th className="px-5 py-3">Actions</th></tr></thead>
                    <tbody className="divide-y divide-slate-100">
                      {catalogInstruments.map(item => (
                        <tr key={item.id} onClick={() => setSelectedInstrumentId(item.id)} className={`cursor-pointer hover:bg-slate-50 ${selectedInstrumentId === item.id ? 'bg-blue-50/60' : ''}`}>
                          <td className="px-5 py-4"><p className="font-semibold text-slate-900">{item.personalName || item.name}</p><p className="mt-1 text-xs text-slate-500">{item.code}{item.personalName ? ` · ${item.name}` : ''}</p></td>
                          <td className="px-5 py-4">{assetClasses.find(asset => asset.value === item.assetClass)?.label ?? item.assetClass}</td>
                          <td className="px-5 py-4">{item.currency}</td><td className="px-5 py-4 text-slate-500">{[item.issuer, item.exchange].filter(Boolean).join(' · ') || '—'}</td>
                          <td className="px-5 py-4"><div className="flex flex-wrap gap-2">
                            <button type="button" onClick={event => { event.stopPropagation(); startEditingInstrument(item) }} className={secondaryButtonClass}>Personal name</button>
                            <button type="button" disabled={submitting} onClick={event => { event.stopPropagation(); void removeInstrument(item) }} className={secondaryButtonClass}>Remove</button>
                          </div></td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                  {instruments.length === 0 && <EmptyState text="No active instruments in the catalog." />}
                </div>
              </section>
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <div className="flex items-center justify-between gap-3"><h3 className="font-bold">{editingInstrumentId ? 'Personal name' : 'Add instrument'}</h3>{editingInstrumentId && <button type="button" onClick={resetInstrumentForm} className={secondaryButtonClass}>Cancel</button>}</div>
                {editingInstrumentId ? (
                  <form onSubmit={event => { event.preventDefault(); void savePersonalName() }} className="mt-4 space-y-3">
                    <Field label="Code"><input readOnly className={`${inputClass} bg-slate-50`} value={instruments.find(item => item.id === editingInstrumentId)?.code ?? ''} /></Field>
                    <Field label="Personal name"><input required maxLength={150} className={inputClass} value={personalNameDraft} onChange={event => setPersonalNameDraft(event.target.value)} /></Field>
                    <p className="text-xs text-slate-500">This name applies to your views of the instrument. The official name and code remain unchanged.</p>
                    <div className="flex flex-wrap gap-2">
                      <button disabled={submitting || !personalNameDraft.trim()} className={buttonClass}>Save personal name</button>
                      <button type="button" disabled={submitting} onClick={() => void savePersonalName(true)} className={secondaryButtonClass}>Clear personal name</button>
                    </div>
                  </form>
                ) : <form onSubmit={submitInstrument} className="mt-4 space-y-3">
                  <div className="grid grid-cols-2 gap-3">
                    <Field label="Code"><input required={!instrumentIsin.trim()} maxLength={40} className={inputClass} value={instrumentCode} onChange={event => setInstrumentCode(event.target.value)} placeholder="PETR4" /></Field>
                    <Field label="Currency"><select className={inputClass} value={instrumentCurrency} onChange={event => setInstrumentCurrency(event.target.value)}><option>BRL</option><option>USD</option><option>EUR</option></select></Field>
                  </div>
                  <Field label="Official name"><input required maxLength={150} className={inputClass} value={instrumentName} onChange={event => setInstrumentName(event.target.value)} placeholder="Petrobras PN" /></Field>
                  <Field label="Personal name (optional)"><input maxLength={150} className={inputClass} value={personalNameDraft} onChange={event => setPersonalNameDraft(event.target.value)} /></Field>
                  <Field label="Asset class"><select className={inputClass} value={instrumentClass} onChange={event => { const next = event.target.value as AssetClass; setInstrumentClass(next); if (next !== 'FUTURES') setInstrumentFuturesPointValue(''); if (!['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(next)) setInstrumentFundType('') }}>{assetClasses.map(item => <option key={item.value} value={item.value}>{item.label}</option>)}</select></Field>
                  <Field label="ISIN"><input required={!instrumentCode.trim()} maxLength={12} className={inputClass} value={instrumentIsin} onChange={event => setInstrumentIsin(event.target.value)} /></Field>
                  <div className="grid grid-cols-2 gap-3">
                    <Field label="Issuer"><input maxLength={150} className={inputClass} value={instrumentIssuer} onChange={event => setInstrumentIssuer(event.target.value)} /></Field>
                    <Field label="Exchange"><input maxLength={30} className={inputClass} value={instrumentExchange} onChange={event => setInstrumentExchange(event.target.value)} placeholder="B3" /></Field>
                  </div>
                  {instrumentClass === 'FIXED_INCOME' && <Field label="Maturity date"><input type="date" className={inputClass} value={instrumentMaturity} onChange={event => setInstrumentMaturity(event.target.value)} /></Field>}
                  {instrumentClass === 'FUTURES' && <Field label="Point value / contract multiplier"><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={instrumentFuturesPointValue} onChange={event => setInstrumentFuturesPointValue(event.target.value)} placeholder="Monetary value per point" /></Field>}
                  {['INVESTMENT_FUND', 'ETF', 'REAL_ESTATE_FUND'].includes(instrumentClass) && <Field label="Fund classification"><select required className={inputClass} value={instrumentFundType} onChange={event => setInstrumentFundType(event.target.value as FundType | '')}><option value="">Select classification</option><option value="EQUITY">Equity</option><option value="FIXED_INCOME">Fixed income</option><option value="MULTIMARKET">Multimarket</option><option value="FOREIGN_EXCHANGE">Foreign exchange</option><option value="INDEX">Index</option><option value="REAL_ESTATE">Real estate</option><option value="COMMODITIES">Commodities</option><option value="OTHER">Other</option></select><span className="mt-1 block text-xs text-slate-500">Economic classification for future tax rules; not a tax treatment calculation.</span></Field>}
                  <button disabled={submitting} className={buttonClass}>{submitting ? 'Saving...' : 'Add instrument'}</button>
                </form>}
              </section>
            </div>
          )}

          {tab === 'transactions' && (
            <div className="space-y-5">
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <div className="flex flex-wrap items-center justify-between gap-3"><div><h3 className="font-bold">Record investment operation</h3><p className="mt-1 text-xs text-slate-500">Every BUY and SELL requires an explicitly selected portfolio. Operations are idempotent and validated against available quantity.</p></div><span className="rounded-full bg-blue-50 px-3 py-1.5 text-xs font-semibold text-blue-700">{selectedPortfolio?.name ?? 'No portfolio selected'}</span></div>
                <div className="mt-5 flex flex-wrap gap-2 rounded-xl bg-slate-100 p-2">
                  {([{ value: 'FIXED_INCOME', label: 'Fixed income' }, { value: 'FUTURES', label: 'Futures' }, { value: 'EQUITY', label: 'Stocks' }, { value: 'OPTIONS', label: 'Options' }, { value: 'FUNDS', label: 'Funds / ETFs / FII' }, { value: 'OTHER', label: 'Others' }] as const).map(item => (
                    <button key={item.value} type="button" onClick={() => setTransactionAssetGroup(item.value)}
                      className={`rounded-lg px-3 py-2 text-xs font-semibold transition ${transactionAssetGroup === item.value ? 'bg-white text-blue-700 shadow-sm' : 'text-slate-500 hover:text-slate-800'}`}>
                      {item.label}
                    </button>
                  ))}
                </div>
                <p className="mt-2 text-xs text-slate-500">
                  {transactionAssetGroup === 'FIXED_INCOME'
                    ? 'Dedicated workflow for fixed-income purchases. Contract terms are saved on the individual purchase lot.'
                    : transactionAssetGroup === 'FUTURES' ? 'Dedicated futures operations; each contract uses its registered point value.' : transactionAssetGroup === 'OPTIONS' ? 'Dedicated options operations; futures point value is not applicable.' : transactionAssetGroup === 'EQUITY' ? 'Dedicated stock operations.' : transactionAssetGroup === 'FUNDS' ? 'Dedicated funds, ETFs and real-estate funds operations.' : 'Operations for other asset categories.'}
                </p>
                <form onSubmit={submitInvestmentTransaction} className="mt-5 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
                  <Field label="Portfolio"><select required className={inputClass} value={selectedPortfolioId} onChange={event => { setSelectedPortfolioId(event.target.value); setShortSaleConfirmation(null) }}><option value="">Select portfolio</option>{portfolios.filter(item => item.status === 'ACTIVE').map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select></Field>
                  <Field label="Instrument"><select required className={inputClass} value={transactionInstrumentId} onChange={event => { setTransactionInstrumentId(event.target.value); setTransactionAccountId(''); setShortSaleConfirmation(null) }}><option value="">Select instrument</option>{transactionInstruments.map(item => <option key={item.id} value={item.id}>{item.code} — {item.personalName || item.name}</option>)}</select></Field>
                  <Field label="Settlement account (required)"><select required className={inputClass} value={transactionAccountId} onChange={event => setTransactionAccountId(event.target.value)}><option value="">Select account for settlement</option>{settlementAccounts.filter(account => account.currency === instruments.find(item => item.id === transactionInstrumentId)?.currency).map(account => <option key={account.id} value={account.id}>{account.institutionName} · {account.accountHolder} · {account.accountNumber} ({account.currency})</option>)}</select></Field>
                  <p className="text-xs text-slate-500 sm:col-span-2 xl:col-span-4">Every BUY/SELL operation is linked to this owner account. Only accounts matching the selected instrument currency are available.</p>
                  <Field label="Side"><select className={inputClass} value={transactionSide} onChange={event => { setTransactionSide(event.target.value as TransactionSide); setShortSaleConfirmation(null) }}><option value="BUY">BUY</option><option value="SELL">SELL</option></select></Field>
                  <Field label="Quantity"><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={transactionQuantity} onChange={event => { setTransactionQuantity(event.target.value); setShortSaleConfirmation(null) }} /></Field>
                  <Field label="Unit price"><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={transactionPrice} onChange={event => { setTransactionPrice(event.target.value); setShortSaleConfirmation(null) }} /></Field>
                  <Field label="Fees"><input required type="number" min="0" step="0.00000001" className={inputClass} value={transactionFees} onChange={event => { setTransactionFees(event.target.value); setShortSaleConfirmation(null) }} /></Field>
                  <Field label="Trade date"><input required type="date" className={inputClass} value={tradeDate} onChange={event => { setTradeDate(event.target.value); setShortSaleConfirmation(null) }} /></Field>
                  <Field label="Settlement date"><input required type="date" min={tradeDate} className={inputClass} value={settlementDate} onChange={event => { setSettlementDate(event.target.value); setShortSaleConfirmation(null) }} /></Field>
                  {transactionAssetGroup === 'FIXED_INCOME' && transactionSide === 'BUY' && (
                    <div className="sm:col-span-2 xl:col-span-4 rounded-xl border border-blue-100 bg-blue-50/50 p-4">
                      <h4 className="font-semibold text-slate-900">Contractual terms for this purchase</h4>
                      <p className="mt-1 text-xs text-slate-600">These details belong to this specific lot. Leave unknown terms blank; they can be completed later with an audited edit. No yield or valuation is calculated from these fields yet.</p>
                      <div className="mt-4 grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
                        <Field label="Indexer"><select className={inputClass} value={fixedIncomeIndexer} onChange={event => { setFixedIncomeIndexer(event.target.value); if (event.target.value !== 'PREFIXED') setFixedIncomePreFixedRatePercent('') }}><option value="">Not informed</option><option value="PREFIXED">PREFIXED</option>{referenceIndices.filter(item => item.active).map(item => <option key={item.id} value={item.code}>{item.code} — {item.name}</option>)}</select></Field>
                        <Field label="Contracted rate"><input type="number" min="0" step="0.0000000001" className={inputClass} value={fixedIncomeRate} onChange={event => setFixedIncomeRate(event.target.value)} placeholder="e.g. 110" /></Field>
                        <Field label="Rate unit"><select className={inputClass} value={fixedIncomeRateUnit} onChange={event => setFixedIncomeRateUnit(event.target.value as typeof fixedIncomeRateUnit)}><option value="">Not informed</option><option value="PERCENTAGE_POINTS_PER_YEAR">% points per year (e.g. 12.5%)</option><option value="PERCENTAGE_OF_INDEX">% of index (e.g. 110% CDI)</option></select></Field>
                        <Field label="Issue date (optional)"><input type="date" max={tradeDate} className={inputClass} value={fixedIncomeIssueDate} onChange={event => setFixedIncomeIssueDate(event.target.value)} /></Field>
                        <Field label="Accrual start date (optional)"><input type="date" min={fixedIncomeIssueDate || undefined} max={fixedIncomeMaturity || undefined} className={inputClass} value={fixedIncomeAccrualStartDate} onChange={event => setFixedIncomeAccrualStartDate(event.target.value)} /></Field>
                        <Field label="Maturity date"><input type="date" min={tradeDate} className={inputClass} value={fixedIncomeMaturity} onChange={event => setFixedIncomeMaturity(event.target.value)} /></Field>
                        <Field label="Coupon payments per year"><select className={inputClass} value={fixedIncomeCouponFrequency} onChange={event => setFixedIncomeCouponFrequency(event.target.value)}><option value="">Not informed</option><option value="0">No coupons (bullet)</option><option value="1">1 — Annual</option><option value="2">2 — Semiannual</option><option value="4">4 — Quarterly</option><option value="6">6 — Every two months</option><option value="12">12 — Monthly</option></select></Field>
                        {fixedIncomeIndexer === "PREFIXED" && <Field label="Pre-fixed rate (%)"><input type="number" min="0" step="0.0000000001" className={inputClass} value={fixedIncomePreFixedRatePercent} onChange={event => setFixedIncomePreFixedRatePercent(event.target.value)} placeholder="e.g. 12.5" /></Field>}
                        <Field label="Yield day basis"><select className={inputClass} value={fixedIncomeYieldDayBasis} onChange={event => setFixedIncomeYieldDayBasis(event.target.value as typeof fixedIncomeYieldDayBasis)}><option value="">Not informed</option><option value="BUSINESS_DAYS">Business days</option><option value="CALENDAR_DAYS">Calendar days</option></select></Field>
                        <Field label="Yield rate convention"><select className={inputClass} value={fixedIncomeYieldRateConvention} onChange={event => setFixedIncomeYieldRateConvention(event.target.value as typeof fixedIncomeYieldRateConvention)}><option value="">Not informed</option><option value="EXPONENTIAL">Exponential</option><option value="LINEAR">Linear</option></select></Field>
                        <Field label="Day-count convention"><select className={inputClass} value={fixedIncomeDayCount} onChange={event => setFixedIncomeDayCount(event.target.value)}><option value="">Not informed</option><option value="ACT_365">Actual / 365</option><option value="ACT_360">Actual / 360</option><option value="BUSINESS_252">Business days / 252</option><option value="THIRTY_360">30 / 360</option></select></Field>
                        <Field label="Amortization"><select className={inputClass} value={fixedIncomeAmortization} onChange={event => setFixedIncomeAmortization(event.target.value)}><option value="">Not informed</option><option value="BULLET">Bullet</option><option value="PERIODIC_INTEREST">Periodic interest</option><option value="PRICE">Price</option><option value="SAC">SAC</option><option value="CUSTOM">Custom</option></select></Field>
                      </div>
                    </div>
                  )}
                  <div className="sm:col-span-2 xl:col-span-4"><button disabled={submitting || !selectedPortfolioId || !transactionInstrumentId || !transactionAccountId || (transactionAssetGroup === 'FIXED_INCOME' && transactionSide === 'BUY' && Boolean(fixedIncomeRate) !== Boolean(fixedIncomeRateUnit))} className={buttonClass}>Record {transactionSide.toLowerCase()}</button></div>
                </form>
                {shortSaleConfirmation && (
                  <div role="alert" className="mt-4 rounded-xl border border-amber-300 bg-amber-50 p-4">
                    <h4 className="font-bold text-amber-950">Attention: sale exceeds the current position</h4>
                    <p className="mt-1 text-sm text-amber-900">Confirming this operation will open or increase a short position. The platform records the position; it does not verify borrow availability or execute a broker order.</p>
                    <dl className="mt-3 grid grid-cols-3 gap-3 text-sm">
                      <div><dt className="text-xs text-amber-800">Available</dt><dd className="font-semibold text-amber-950">{quantity(Number(shortSaleConfirmation.availableQuantity))}</dd></div>
                      <div><dt className="text-xs text-amber-800">Requested</dt><dd className="font-semibold text-amber-950">{quantity(Number(shortSaleConfirmation.requestedQuantity))}</dd></div>
                      <div><dt className="text-xs text-amber-800">Short quantity</dt><dd className="font-semibold text-amber-950">{quantity(Number(shortSaleConfirmation.shortQuantity))}</dd></div>
                    </dl>
                    <div className="mt-4 flex flex-wrap gap-2">
                      <button type="button" disabled={submitting} onClick={() => setShortSaleConfirmation(null)} className={secondaryButtonClass}>Cancel</button>
                      <button type="button" disabled={submitting} onClick={() => void confirmShortSale()} className={buttonClass}>Confirm short sale</button>
                    </div>
                  </div>
                )}
              </section>
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title="Investment operations" subtitle="Most recent operations for the selected portfolio." action={<button type="button" onClick={() => void loadTransactions()} className={secondaryButtonClass}><RefreshCw size={15} /> Refresh</button>} />
                {loadingTransactions ? <EmptyState text="Loading investment operations..." /> : (
                  <div className="overflow-x-auto">
                    <table className="w-full min-w-[1050px] text-left text-sm">
                      <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Date</th><th className="px-5 py-3">Instrument</th><th className="px-5 py-3">Settlement account</th><th className="px-5 py-3">Side</th><th className="px-5 py-3">Quantity</th><th className="px-5 py-3">Unit price</th><th className="px-5 py-3">Net amount</th><th className="px-5 py-3">Status</th><th className="px-5 py-3">Actions</th></tr></thead>
                      <tbody className="divide-y divide-slate-100">
                        {transactions.map(item => <tr key={item.id}><td className="px-5 py-4 text-slate-500">{dateOnly(item.tradeDate)}</td><td className="px-5 py-4"><p className="font-semibold">{item.instrumentCode}</p><p className="text-xs text-slate-500">{instrumentDisplayName(item.instrumentId, item.instrumentName)}</p></td><td className="px-5 py-4"><p className="font-semibold">{item.institutionName ?? "Legacy / not informed"}</p><p className="text-xs text-slate-500">{item.accountHolder ?? "—"} · {item.accountNumber ?? "—"}</p></td><td className="px-5 py-4"><span className={`rounded-full px-2.5 py-1 text-xs font-bold ${item.side === 'BUY' ? 'bg-blue-50 text-blue-700' : 'bg-amber-50 text-amber-700'}`}>{item.side}</span></td><td className="px-5 py-4">{quantity(item.quantity)}</td><td className="px-5 py-4">{money(item.unitPrice, item.currency)}</td><td className="px-5 py-4 font-semibold">{money(item.netAmount, item.currency)}</td><td className="px-5 py-4">{item.status} · v{item.revision}</td><td className="px-5 py-4"><div className="flex gap-1"><button type="button" className={secondaryButtonClass} onClick={() => beginTransactionCorrection(item)}>Correct</button><button type="button" className={secondaryButtonClass} onClick={() => void showTransactionAudit(item)}>Audit</button></div></td></tr>)}
                      </tbody>
                    </table>
                    {transactions.length === 0 && <EmptyState text="No investment operations for this portfolio yet." />}
                  </div>
                )}
                {editingTransaction && (
                  <form onSubmit={submitTransactionCorrection} className="space-y-4 border-t border-slate-100 bg-amber-50/40 p-5">
                    <div className="flex flex-wrap items-start justify-between gap-3">
                      <div><h3 className="font-bold text-slate-900">Correct investment operation</h3><p className="text-xs text-slate-500">{editingTransaction.instrumentCode} · {dateOnly(editingTransaction.tradeDate)} · Revision {editingTransaction.revision}</p></div>
                      <button type="button" className={secondaryButtonClass} onClick={() => { setEditingTransaction(null); setCorrectionShortConfirmation(null) }}>Cancel</button>
                    </div>
                    <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
                      <Field label="Side"><select className={inputClass} value={correctionSide} onChange={event => setCorrectionSide(event.target.value as TransactionSide)}><option value="BUY">BUY</option><option value="SELL">SELL</option></select></Field>
                      <Field label="Quantity"><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={correctionQuantity} onChange={event => setCorrectionQuantity(event.target.value)} /></Field>
                      <Field label="Unit price"><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={correctionUnitPrice} onChange={event => setCorrectionUnitPrice(event.target.value)} /></Field>
                      <Field label="Fees"><input required type="number" min="0" step="0.00000001" className={inputClass} value={correctionFees} onChange={event => setCorrectionFees(event.target.value)} /></Field>
                      <Field label="Trade date"><input required type="date" className={inputClass} value={correctionTradeDate} onChange={event => setCorrectionTradeDate(event.target.value)} /></Field>
                      <Field label="Settlement date"><input required type="date" min={correctionTradeDate} className={inputClass} value={correctionSettlementDate} onChange={event => setCorrectionSettlementDate(event.target.value)} /></Field>
                    </div>
                    <Field label="Reason for correction"><textarea required maxLength={500} rows={3} className={inputClass} value={correctionReason} onChange={event => setCorrectionReason(event.target.value)} placeholder="Explain what was recorded incorrectly and the source of the correction." /></Field>
                    {correctionShortConfirmation && (
                      <div role="alert" className="rounded-xl border border-amber-300 bg-amber-50 p-4">
                        <p className="font-semibold text-amber-950">This correction opens or increases a short position.</p>
                        <p className="mt-1 text-sm text-amber-900">{correctionShortConfirmation.message}</p>
                        <dl className="mt-3 grid grid-cols-3 gap-3">
                          <div><dt className="text-xs text-amber-800">Available</dt><dd className="font-semibold">{quantity(Number(correctionShortConfirmation.availableQuantity))}</dd></div>
                          <div><dt className="text-xs text-amber-800">Requested</dt><dd className="font-semibold">{quantity(Number(correctionShortConfirmation.requestedQuantity))}</dd></div>
                          <div><dt className="text-xs text-amber-800">Short quantity</dt><dd className="font-semibold">{quantity(Number(correctionShortConfirmation.shortQuantity))}</dd></div>
                        </dl>
                        <div className="mt-4 flex flex-wrap gap-2">
                          <button type="button" disabled={submitting} className={secondaryButtonClass} onClick={() => setCorrectionShortConfirmation(null)}>Cancel</button>
                          <button type="button" disabled={submitting} className={buttonClass} onClick={() => void saveTransactionCorrection(correctionShortConfirmation.shortQuantity)}>Confirm correction and short position</button>
                        </div>
                      </div>
                    )}
                    <button disabled={submitting || !correctionReason.trim()} className={buttonClass}>Save correction</button>
                    <p className="text-xs text-slate-500">The original values, actor, reason and new revision are preserved. FIFO allocations and later positions are rebuilt; the cash ledger receives compensating entries rather than edits.</p>
                  </form>
                )}
                {auditTransactionId && (
                  <div className="border-t border-slate-100 bg-slate-50 p-5">
                    <div className="flex items-center justify-between gap-3"><h3 className="font-bold">Immutable transaction audit history</h3><button type="button" className={secondaryButtonClass} onClick={() => { setAuditTransactionId(null); setTransactionAuditEntries([]) }}>Close</button></div>
                    <div className="mt-3 space-y-3">
                      {transactionAuditEntries.map(entry => (
                        <article key={entry.id} className="rounded-lg border border-slate-200 bg-white p-3">
                          <div className="flex flex-wrap justify-between gap-2"><strong>Revision {entry.revision} · {entry.action}</strong><span className="text-xs text-slate-500">{new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(entry.occurredAt))}</span></div>
                          <p className="mt-1 text-sm text-slate-700">{entry.reason}</p>
                          <p className="mt-1 text-xs text-slate-500">Actor: {entry.actor}</p>
                          <details className="mt-2 text-xs"><summary className="cursor-pointer font-semibold text-slate-600">View before and after values</summary><div className="mt-2 grid gap-2 md:grid-cols-2"><pre className="overflow-x-auto rounded bg-slate-50 p-2">{entry.beforeValues ? JSON.stringify(JSON.parse(entry.beforeValues), null, 2) : 'No previous version'}</pre><pre className="overflow-x-auto rounded bg-slate-50 p-2">{JSON.stringify(JSON.parse(entry.afterValues), null, 2)}</pre></div></details>
                        </article>
                      ))}
                      {transactionAuditEntries.length === 0 && <p className="text-sm text-slate-500">No audit entries found.</p>}
                    </div>
                  </div>
                )}
              </section>
            </div>
          )}

          {tab === 'positions' && (
            <>
            <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
              <SectionHeading title="Portfolio positions" subtitle="Event-driven positions, cost basis and market valuation." action={<button type="button" onClick={() => void loadPositions()} className={secondaryButtonClass}><RefreshCw size={15} /> Refresh positions</button>} />
              <div className="flex flex-wrap items-center gap-3 border-b border-slate-100 px-5 py-4">
                <label className="text-xs font-semibold text-slate-500">Portfolio</label>
                <select className={`${inputClass} max-w-sm`} value={selectedPortfolioId} onChange={event => { setSelectedPortfolioId(event.target.value); setShortSaleConfirmation(null) }}><option value="">Select portfolio</option>{portfolios.map(item => <option key={item.id} value={item.id}>{item.name}</option>)}</select>
                <label className="text-xs font-semibold text-slate-500">Price policy</label>
                <select className={`${inputClass} max-w-xs`} value={pricePolicy} onChange={event => setPricePolicy(event.target.value as PricePolicy)}>
                  <option value="PREFER_PERSONAL">Personal, then official</option>
                  <option value="OFFICIAL_ONLY">Official only</option>
                  <option value="PERSONAL_ONLY">Personal only</option>
                </select>
                {loadingPositions && <span className="text-xs text-slate-400">Refreshing...</span>}
              </div>
              {editingAlias && (
                <form className="flex flex-wrap items-end gap-3 border-b border-blue-100 bg-blue-50/50 px-5 py-4" onSubmit={event => { event.preventDefault(); void saveAlias() }}>
                  <Field label="Personal name"><input required maxLength={150} className={inputClass} value={editingAlias.alias} onChange={event => setEditingAlias({ ...editingAlias, alias: event.target.value })} /></Field>
                  <button disabled={submitting || !editingAlias.alias.trim()} className={buttonClass}>Save personal name</button>
                  <button type="button" disabled={submitting} className={secondaryButtonClass} onClick={() => void saveAlias(true)}>Clear personal name</button>
                  <button type="button" className={secondaryButtonClass} onClick={() => setEditingAlias(null)}>Cancel</button>
                </form>
              )}
              <div className="overflow-x-auto">
                <table className="w-full min-w-[1050px] text-left text-sm">
                  <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Instrument</th><th className="px-5 py-3">Quantity</th><th className="px-5 py-3">Average cost / short entry</th><th className="px-5 py-3">Cost basis / short proceeds</th><th className="px-5 py-3">Market price</th><th className="px-5 py-3">Market value</th><th className="px-5 py-3">Unrealized P&L</th><th className="px-5 py-3">Realized P&L</th></tr></thead>
                  <tbody className="divide-y divide-slate-100">
                    {positions.map(item => <tr key={item.id}><td className="px-5 py-4"><p className="font-semibold">{item.instrumentAlias || item.instrumentName}</p><p className="text-xs text-slate-500">{item.instrumentCode}</p><button type="button" className="mt-1 text-xs font-semibold text-blue-600" onClick={() => setEditingAlias({ instrumentId: item.instrumentId, alias: item.instrumentAlias ?? '' })}>Edit personal name</button></td><td className="px-5 py-4">{quantity(item.quantity)}</td><td className="px-5 py-4">{money(item.averageCost, item.currency)}</td><td className="px-5 py-4">{money(item.costBasis, item.currency)}</td><td className="px-5 py-4">{money(item.marketPrice, item.currency)}{item.priceSource && <p className="text-xs text-slate-500">{item.priceSource} ? {item.priceReferenceDate && dateOnly(item.priceReferenceDate)}</p>}</td><td className="px-5 py-4 font-semibold">{money(item.marketValue, item.currency)}</td><td className={`px-5 py-4 font-semibold ${(item.unrealizedPnl ?? 0) >= 0 ? 'text-green-700' : 'text-red-600'}`}>{money(item.unrealizedPnl, item.currency)}</td><td className="px-5 py-4">{money(item.realizedPnl, item.currency)}</td></tr>)}
                  </tbody>
                </table>
                {positions.length === 0 && <EmptyState text="No positions yet. Record an investment operation to build the portfolio position." />}
              </div>
              <p className="border-t border-slate-100 px-5 py-3 text-xs text-slate-400">Market value and unrealized P&L use the selected price policy. Positions and cost basis remain unchanged.</p>
            </section>
            <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
              <SectionHeading
                title="Investment lots / cautelas"
                subtitle="Each purchase remains an independent lot. Legacy opening lots preserve only the known balance and cost basis."
                action={<button type="button" onClick={() => void loadLots()} className={secondaryButtonClass}><RefreshCw size={15} /> Refresh lots</button>}
              />
              {editingLot && (
                <form onSubmit={submitLotTerms} className="border-y border-blue-100 bg-blue-50/50 p-5">
                  <div className="mb-4 flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <h4 className="font-bold text-slate-900">Edit contract terms — {editingLot.instrumentCode}</h4>
                      <p className="mt-1 text-xs text-slate-600">These fields do not change acquisition cost, quantity or FIFO allocations. Every edit is retained in an immutable audit history.</p>
                    </div>
                    <button type="button" onClick={() => setEditingLot(null)} className={secondaryButtonClass}>Cancel</button>
                  </div>
                  <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
                    <Field label="Indexer">
                      <select className={inputClass} value={editingLot.indexer ?? ''} onChange={event => setEditingLot(current => current ? { ...current, indexer: event.target.value || null, preFixedRatePercent: event.target.value === 'PREFIXED' ? current.preFixedRatePercent : null } : current)}><option value="">Not informed</option><option value="PREFIXED">PREFIXED</option>{editingLot.indexer && editingLot.indexer !== 'PREFIXED' && !referenceIndices.some(item => item.code === editingLot.indexer) && <option value={editingLot.indexer}>{editingLot.indexer} (legacy)</option>}{referenceIndices.filter(item => item.active).map(item => <option key={item.id} value={item.code}>{item.code} — {item.name}</option>)}</select>
                    </Field>
                    <Field label="Contracted rate">
                      <input type="number" min="0" step="0.0000000001" className={inputClass} value={contractedRateDraft} onChange={event => setContractedRateDraft(event.target.value)} />
                    </Field>
                    <Field label="Rate unit">
                      <select className={inputClass} value={editingLot.contractedRateUnit ?? ''} onChange={event => setEditingLot(current => current ? { ...current, contractedRateUnit: (event.target.value || null) as InvestmentLot['contractedRateUnit'] } : current)}>
                        <option value="">Not informed</option>
                        <option value="PERCENTAGE_POINTS_PER_YEAR">% points per year</option>
                        <option value="PERCENTAGE_OF_INDEX">% of index (e.g. CDI)</option>
                      </select>
                    </Field>
                    <Field label="Issue date (optional)">
                      <input type="date" max={editingLot.acquisitionDate} className={inputClass} value={editingLot.issueDate ?? ''} onChange={event => setEditingLot(current => current ? { ...current, issueDate: event.target.value || null } : current)} />
                    </Field>
                    <Field label="Accrual start date (optional)">
                      <input type="date" min={editingLot.issueDate ?? undefined} max={editingLot.maturityDate ?? undefined} className={inputClass} value={editingLot.accrualStartDate ?? ''} onChange={event => setEditingLot(current => current ? { ...current, accrualStartDate: event.target.value || null } : current)} />
                    </Field>
                    <Field label="Maturity date">
                      <input type="date" min={editingLot.acquisitionDate} className={inputClass} value={editingLot.maturityDate ?? ''} onChange={event => setEditingLot(current => current ? { ...current, maturityDate: event.target.value || null } : current)} />
                    </Field>
                    <Field label="Coupon payments per year">
                      <select className={inputClass} value={editingLot.couponPaymentsPerYear == null ? '' : String(editingLot.couponPaymentsPerYear)} onChange={event => setEditingLot(current => current ? { ...current, couponPaymentsPerYear: event.target.value === '' ? null : Number(event.target.value) } : current)}><option value="">Not informed</option><option value="0">No coupons (bullet)</option><option value="1">1 — Annual</option><option value="2">2 — Semiannual</option><option value="4">4 — Quarterly</option><option value="6">6 — Every two months</option><option value="12">12 — Monthly</option></select>
                    </Field>
                    {editingLot.indexer === 'PREFIXED' && <Field label="Pre-fixed rate (%)">
                      <input type="number" min="0" step="0.0000000001" className={inputClass} value={editingLot.preFixedRatePercent ?? ''} onChange={event => setEditingLot(current => current ? { ...current, preFixedRatePercent: event.target.value === '' ? null : Number(event.target.value) } : current)} />
                    </Field>}
                    <Field label="Yield day basis">
                      <select className={inputClass} value={editingLot.yieldDayBasis ?? ''} onChange={event => setEditingLot(current => current ? { ...current, yieldDayBasis: event.target.value === '' ? null : event.target.value as 'BUSINESS_DAYS' | 'CALENDAR_DAYS' } : current)}><option value="">Not informed</option><option value="BUSINESS_DAYS">Business days</option><option value="CALENDAR_DAYS">Calendar days</option></select>
                    </Field>
                    <Field label="Yield rate convention">
                      <select className={inputClass} value={editingLot.yieldRateConvention ?? ''} onChange={event => setEditingLot(current => current ? { ...current, yieldRateConvention: event.target.value === '' ? null : event.target.value as 'EXPONENTIAL' | 'LINEAR' } : current)}><option value="">Not informed</option><option value="EXPONENTIAL">Exponential</option><option value="LINEAR">Linear</option></select>
                    </Field>
                    <Field label="Day-count convention">
                      <select className={inputClass} value={editingLot.dayCountConvention ?? ''} onChange={event => setEditingLot(current => current ? { ...current, dayCountConvention: event.target.value || null } : current)}>
                        <option value="">Not informed</option>
                        <option value="ACT_365">Actual / 365</option>
                        <option value="ACT_360">Actual / 360</option>
                        <option value="BUSINESS_252">Business days / 252</option>
                        <option value="THIRTY_360">30 / 360</option>
                      </select>
                    </Field>
                    <Field label="Amortization">
                      <select className={inputClass} value={editingLot.amortizationType ?? ''} onChange={event => setEditingLot(current => current ? { ...current, amortizationType: event.target.value || null } : current)}>
                        <option value="">Not informed</option>
                        <option value="BULLET">Bullet</option>
                        <option value="PERIODIC_INTEREST">Periodic interest</option>
                        <option value="PRICE">Price</option>
                        <option value="SAC">SAC</option>
                        <option value="CUSTOM">Custom</option>
                      </select>
                    </Field>
                  </div>
                  <p className="mt-3 text-xs text-slate-500">Rate values are stored as entered. Choose the unit explicitly; no yield or valuation calculation is performed from these fields yet.</p>
                  <button disabled={submitting} className={buttonClass + ' mt-4'}>Save contract terms</button>
                  <FixedIncomeCouponSchedule apiBaseUrl={apiBaseUrl} portfolioId={editingLot.portfolioId} lotId={editingLot.id} />
                </form>
              )}
              <div className="border-b border-slate-100 px-5 py-3 text-xs text-slate-500">
                {loadingLots ? 'Loading lots...' : `${lots.length} lot(s) for the selected portfolio`}
              </div>
              <div className="overflow-x-auto">
                <table className="w-full min-w-[1150px] text-left text-sm">
                  <thead className="bg-slate-50 text-xs uppercase text-slate-500">
                    <tr>
                      <th className="px-5 py-3">Instrument / origin</th>
                      <th className="px-5 py-3">Acquisition</th>
                      <th className="px-5 py-3">Original quantity</th>
                      <th className="px-5 py-3">Remaining quantity</th>
                      <th className="px-5 py-3">Original cost / proceeds</th>
                      <th className="px-5 py-3">Remaining cost / proceeds</th>
                      <th className="px-5 py-3">Unit price</th>
                      <th className="px-5 py-3">Indexer / rate</th>
                      <th className="px-5 py-3">Issue / accrual / maturity</th>
                      <th className="px-5 py-3">Coupons / year</th>
                      <th className="px-5 py-3">Status</th>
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
                              {lot.origin === 'SHORT_OPENING' ? 'SHORT OPENING' : lot.origin === 'LEGACY_OPENING' ? 'LEGACY OPENING' : 'PURCHASE'}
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
                            {lot.contractedRate !== null ? <p className="text-xs text-slate-500">Rate: {lot.contractedRate} {lot.contractedRateUnit === 'PERCENTAGE_POINTS_PER_YEAR' ? '% p.a.' : lot.contractedRateUnit === 'PERCENTAGE_OF_INDEX' ? '% of index' : '(unit missing)'}</p> : null}
                            {lot.preFixedRatePercent !== null ? <p className="text-xs text-slate-500">Pre-fixed: {lot.preFixedRatePercent}%</p> : null}
                            {(lot.yieldDayBasis || lot.yieldRateConvention) ? <p className="text-xs text-slate-500">{lot.yieldDayBasis ?? 'Day basis n/a'} · {lot.yieldRateConvention ?? 'Rate convention n/a'}</p> : null}
                          </td>
                          <td className="px-5 py-4"><p>Issue: {lot.issueDate ? dateOnly(lot.issueDate) : '—'}</p><p className="text-xs text-slate-500">Accrual: {lot.accrualStartDate ? dateOnly(lot.accrualStartDate) : '—'}</p><p className="text-xs text-slate-500">Maturity: {lot.maturityDate ? dateOnly(lot.maturityDate) : '—'}</p></td>
                          <td className="px-5 py-4">{lot.couponPaymentsPerYear == null ? '—' : lot.couponPaymentsPerYear === 0 ? 'None' : lot.couponPaymentsPerYear}</td>
                          <td className="px-5 py-4">
                            <span className={closed ? 'rounded-full bg-slate-100 px-2.5 py-1 text-xs font-bold text-slate-500' : 'rounded-full bg-green-50 px-2.5 py-1 text-xs font-bold text-green-700'}>
                              {closed ? 'CLOSED' : 'OPEN'}
                            </span>
                          </td>
                          <td className="px-5 py-4">
                            {instruments.some(instrument => instrument.id === lot.instrumentId && instrument.assetClass === 'FIXED_INCOME') && <button type="button" onClick={() => { setEditingLot(lot); setContractedRateDraft(lot.contractedRate === null ? '' : String(lot.contractedRate)) }} className={secondaryButtonClass}>Edit terms</button>}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
                {!loadingLots && lots.length === 0 && <EmptyState text="No investment lots found for this portfolio." />}
              </div>
              <p className="border-t border-slate-100 px-5 py-3 text-xs text-slate-400">
                Missing contractual fields are intentionally shown as —. Historical opening lots do not invent a unit price, indexer, rate or maturity date.
              </p>
            </section>
            </>
          )}

          {tab === 'indices' && <ReferenceIndices apiBaseUrl={apiBaseUrl} onIndicesChanged={() => void loadReferenceIndices()} />}

          {tab === 'prices' && (
            <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_360px]">
              <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                <SectionHeading title="Market price history" subtitle="One active price per instrument and market date. Corrections preserve the previous value in audit history." />
                <div className="border-b border-slate-100 px-5 py-4">
                  <Field label="Instrument"><select className={`${inputClass} max-w-md`} value={selectedInstrumentId} onChange={event => { setSelectedInstrumentId(event.target.value); setAuditPriceId(null); setPriceAuditEntries([]) }}><option value="">Select instrument</option>{instruments.map(item => <option key={item.id} value={item.id}>{item.code} — {item.personalName || item.name}</option>)}</select></Field>
                </div>
                {loadingPrices ? <EmptyState text="Loading price history..." /> : (
                  <>
                  <div className="overflow-x-auto">
                    <table className="w-full min-w-[900px] text-left text-sm">
                      <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Date</th><th className="px-5 py-3">Price</th><th className="px-5 py-3">Currency</th><th className="px-5 py-3">Source</th><th className="px-5 py-3">Status</th><th className="px-5 py-3">Actions</th></tr></thead>
                      <tbody className="divide-y divide-slate-100">
                        {prices.map(item => <tr key={item.id}>
                          <td className="px-5 py-4 text-slate-500">{new Intl.DateTimeFormat('pt-BR', { timeZone: 'America/Sao_Paulo' }).format(new Date(item.effectiveAt))}</td>
                          <td className="px-5 py-4 font-semibold">{money(item.price, item.currency)}</td>
                          <td className="px-5 py-4">{item.currency}</td>
                          <td className="px-5 py-4">{item.source}</td>
                          <td className="px-5 py-4"><span className={item.status === 'ACTIVE' ? 'rounded-full bg-green-50 px-2 py-1 text-xs font-semibold text-green-700' : 'rounded-full bg-slate-100 px-2 py-1 text-xs font-semibold text-slate-600'}>{item.status}</span></td>
                          <td className="px-5 py-4"><div className="flex flex-wrap gap-1"><button type="button" className={secondaryButtonClass} onClick={() => void showPriceAudit(item)}>Audit</button></div>{item.supersededByPriceId && <p className="mt-1 text-[10px] text-slate-400">Replaced by {item.supersededByPriceId.slice(0, 8)}</p>}</td>
                        </tr>)}
                      </tbody>
                    </table>
                    {prices.length === 0 && <EmptyState text="No market price snapshots for this instrument." />}
                  </div>
                  {auditPriceId && (
                    <div className="mt-4 rounded-xl border border-slate-200 bg-slate-50 p-4">
                      <div className="flex items-center justify-between gap-3">
                        <h4 className="font-semibold text-slate-900">Immutable price audit history</h4>
                        <button type="button" className={secondaryButtonClass} onClick={() => { setAuditPriceId(null); setPriceAuditEntries([]) }}>Close</button>
                      </div>
                      <div className="mt-3 space-y-3">
                        {priceAuditEntries.map(entry => (
                          <div key={entry.id} className="border-l-2 border-slate-300 pl-3 text-sm">
                            <div className="flex flex-wrap justify-between gap-2"><strong>{entry.action}</strong><span className="text-xs text-slate-500">{dateTime(entry.occurredAt)}</span></div>
                            <p className="mt-1 text-slate-700">{entry.reason}</p>
                            <p className="mt-1 text-xs text-slate-500">Actor: {entry.actor}</p>
                            {(entry.previousPrice !== null || entry.newPrice !== null) && <p className="mt-1 text-xs text-slate-600">Price: {entry.previousPrice === null ? '—' : money(entry.previousPrice, selectedInstrument?.currency)} → {entry.newPrice === null ? '—' : money(entry.newPrice, selectedInstrument?.currency)}</p>}
                            {entry.relatedPriceId && <p className="text-xs text-slate-500">Related price: {entry.relatedPriceId}</p>}
                          </div>
                        ))}
                        {priceAuditEntries.length === 0 && <p className="text-sm text-slate-500">No audit entries found.</p>}
                      </div>
                    </div>
                  )}
                  </>
                )}
              </section>
              <section className="rounded-2xl border border-slate-200 bg-white p-5">
                <h3 className="font-bold">Record personal price</h3>
                <p className="mt-1 text-xs text-slate-500">Manual prices are saved for your user and can be selected when valuing positions.</p>
                <form onSubmit={submitPrice} className="mt-4 space-y-4">
                  <Field label="Instrument"><select required className={inputClass} value={selectedInstrumentId} onChange={event => setSelectedInstrumentId(event.target.value)}><option value="">Select instrument</option>{instruments.map(item => <option key={item.id} value={item.id}>{item.code}</option>)}</select></Field>
                  <Field label="Price"><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={priceValue} onChange={event => setPriceValue(event.target.value)} /></Field>
                  <Field label="Currency"><input readOnly className={`${inputClass} bg-slate-50`} value={selectedInstrument?.currency ?? ''} /></Field>
                  <Field label="Reason for personal price"><textarea required maxLength={500} rows={3} className={inputClass} value={manualPriceReason} onChange={event => setManualPriceReason(event.target.value)} placeholder="Explain the origin or rationale for this price" /></Field>
                  <Field label="Reference date"><input required type="date" className={inputClass} value={priceEffectiveAt} onChange={event => setPriceEffectiveAt(event.target.value)} /></Field>
                  <button disabled={submitting || !selectedInstrumentId} className={buttonClass}>Save personal price</button>
                </form>
                <div className="mt-6 space-y-3 border-t border-slate-200 pt-4">
                  <h4 className="font-semibold">Personal price history</h4>
                  {personalPrices.map(item => <div key={item.id} className="rounded-lg bg-slate-50 p-3 text-sm">
                    <p className="font-semibold">{money(item.price, item.currency)} ? {dateOnly(item.referenceDate)}</p>
                    <p className="text-xs text-slate-600">{item.reason}{item.supersededAt ? ' ? Superseded' : ''}</p>
                  </div>)}
                  {personalPrices.length === 0 && <p className="text-xs text-slate-500">No personal prices recorded.</p>}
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
                    <Metric title="Closing cash balance" value={money(cashSnapshots[cashSnapshots.length - 1]?.closingBalance ?? 0, cashCurrency)} detail="Last calculated daily balance" icon={<Wallet size={19} />} />
                    <Metric title="Total inflows" value={money(cashSnapshots.reduce((sum, day) => sum + day.inflows, 0), cashCurrency)} detail="Since the first recorded cash movement" icon={<TrendingUp size={19} />} />
                    <Metric title="Total outflows" value={money(cashSnapshots.reduce((sum, day) => sum + day.outflows, 0), cashCurrency)} detail="Since the first recorded cash movement" icon={<TrendingDown size={19} />} />
                  </div>
                  <div className="grid gap-5 xl:grid-cols-[minmax(0,1fr)_360px]">
                    <div className="space-y-5">
                      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                        <SectionHeading title="Daily cash history" subtitle="Balances are rebuilt from the append-only cash ledger. Each calendar day carries forward the previous closing balance." />
                        <div className="overflow-x-auto">
                          <table className="w-full min-w-[760px] text-left text-sm">
                            <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Date</th><th className="px-5 py-3">Opening</th><th className="px-5 py-3">Inflows</th><th className="px-5 py-3">Outflows</th><th className="px-5 py-3">Closing</th></tr></thead>
                            <tbody className="divide-y divide-slate-100">
                              {cashSnapshots.map(day => <tr key={day.referenceDate}><td className="px-5 py-3 text-slate-500">{dateOnly(day.referenceDate)}</td><td className="px-5 py-3">{money(day.openingBalance, day.currency)}</td><td className="px-5 py-3 text-emerald-700">{money(day.inflows, day.currency)}</td><td className="px-5 py-3 text-rose-700">{money(day.outflows, day.currency)}</td><td className="px-5 py-3 font-semibold">{money(day.closingBalance, day.currency)}</td></tr>)}
                            </tbody>
                          </table>
                          {cashSnapshots.length === 0 && <EmptyState text="No cash movements recorded for this currency yet." />}
                        </div>
                      </section>
                      <section className="overflow-hidden rounded-2xl border border-slate-200 bg-white">
                        <SectionHeading title="Cash ledger" subtitle="Original movements, investment settlements and compensating corrections remain visible." />
                        <div className="overflow-x-auto">
                          <table className="w-full min-w-[950px] text-left text-sm">
                            <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Date</th><th className="px-5 py-3">Type</th><th className="px-5 py-3">Amount</th><th className="px-5 py-3">Asset</th><th className="px-5 py-3">Source account</th><th className="px-5 py-3">Destination account</th><th className="px-5 py-3">Description</th><th className="px-5 py-3">Reason</th><th className="px-5 py-3">Actor</th><th className="px-5 py-3">Actions</th></tr></thead>
                            <tbody className="divide-y divide-slate-100">
                              {cashEntries.map(entry => <tr key={entry.id}><td className="px-5 py-3 text-slate-500">{dateOnly(entry.effectiveDate)}</td><td className="px-5 py-3 font-semibold">{entry.entryType}</td><td className={`px-5 py-3 font-semibold ${entry.signedAmount >= 0 ? 'text-emerald-700' : 'text-rose-700'}`}>{money(entry.signedAmount, entry.currency)}</td><td className="px-5 py-3">{entry.instrumentId ? (instruments.find(item => item.id === entry.instrumentId)?.code ?? "Asset unavailable") : "—"}</td><td className="px-5 py-3">{entry.sourceAccountId ? (() => { const account = settlementAccounts.find(item => item.id === entry.sourceAccountId); return account ? `${account.institutionName} · ${account.accountNumber}` : 'Account unavailable' })() : '—'}</td><td className="px-5 py-3">{entry.destinationAccountId ? (() => { const account = settlementAccounts.find(item => item.id === entry.destinationAccountId); return account ? `${account.institutionName} · ${account.accountNumber}` : 'Account unavailable' })() : '—'}</td><td className="px-5 py-3">{entry.description ?? '—'}</td><td className="px-5 py-3">{entry.reason}</td><td className="px-5 py-3 text-xs text-slate-500">{entry.actor}</td><td className="px-5 py-3"><div className="flex gap-2">{entry.entryType !== 'REVERSAL' && !entry.sourceTransactionId && <><button type="button" className={secondaryButtonClass} onClick={() => { setEditingCashEntry(entry); setCashEntryType(entry.entryType as CashEntryType); setCashEffectiveDate(entry.effectiveDate); setCashCurrency(entry.currency); setCashAmount(String(entry.entryType === 'ADJUSTMENT' ? entry.signedAmount : Math.abs(entry.signedAmount))); setCashDescription(entry.description ?? ''); setCashReason(''); setCashSourceAccountId(entry.sourceAccountId ?? ''); setCashDestinationAccountId(entry.destinationAccountId ?? ''); setCashInstrumentId(entry.instrumentId ?? ''); setReversingCashEntry(null) }}>Edit</button><button type="button" className={secondaryButtonClass} onClick={() => { setReversingCashEntry(entry); setEditingCashEntry(null); setCashReversalReason('') }}>Reverse</button></>}</div></td></tr>)}
                            </tbody>
                          </table>
                          {cashEntries.length === 0 && <EmptyState text="No cash ledger entries yet." />}
                        </div>
                        {reversingCashEntry && (
                          <form onSubmit={submitCashReversal} className="border-t border-slate-100 bg-amber-50/50 p-4">
                            <div className="flex items-start justify-between gap-3"><div><h4 className="font-semibold text-slate-900">Reverse cash entry</h4><p className="text-xs text-slate-500">{reversingCashEntry.entryType} · {money(reversingCashEntry.signedAmount, reversingCashEntry.currency)}</p></div><button type="button" className={secondaryButtonClass} onClick={() => setReversingCashEntry(null)}>Cancel</button></div>
                            <div className="mt-3 grid gap-3 sm:grid-cols-2"><Field label="Reversal effective date"><input required type="date" min={reversingCashEntry.effectiveDate} className={inputClass} value={cashReversalDate} onChange={event => setCashReversalDate(event.target.value)} /></Field><Field label="Reason"><textarea required maxLength={500} rows={2} className={inputClass} value={cashReversalReason} onChange={event => setCashReversalReason(event.target.value)} /></Field></div>
                            <button disabled={submitting || !cashReversalReason.trim()} className={buttonClass}>Confirm reversal</button>
                          </form>
                        )}
                      </section>
                    </div>
                    <section className="rounded-2xl border border-slate-200 bg-white p-5">
                      <h3 className="font-bold">{editingCashEntry ? "Correct cash movement" : "Record cash movement"}</h3>
                      <p className="mt-1 text-xs text-slate-500">Link at least one owner account to each cash movement. Use Source for contributions and payments such as fees/taxes; use Destination for withdrawals and income credits such as dividends, interest and amortization. For adjustments, choose the side that matches the documented direction. Account currency must match the ledger currency.</p>
                      <form onSubmit={submitCashEntry} className="mt-4 space-y-4">
                        <Field label="Movement type"><select className={inputClass} value={cashEntryType} onChange={event => setCashEntryType(event.target.value as CashEntryType)}>
                          <option value="CONTRIBUTION">Contribution / deposit</option><option value="WITHDRAWAL">Withdrawal</option><option value="DIVIDEND">Dividend</option><option value="INTEREST">Interest</option><option value="AMORTIZATION">Amortization</option><option value="FEE">Fee</option><option value="TAX">Tax</option><option value="ADJUSTMENT">Adjustment (+/-)</option>
                        </select></Field>
                        <Field label="Effective date"><input required type="date" className={inputClass} value={cashEffectiveDate} onChange={event => setCashEffectiveDate(event.target.value)} /></Field>
                        <Field label="Currency"><input required maxLength={3} minLength={3} className={inputClass} value={cashCurrency} onChange={event => setCashCurrency(event.target.value.toUpperCase())} /></Field>
                        <Field label="Related portfolio asset (optional)">
                          <select className={inputClass} value={cashInstrumentId} onChange={event => setCashInstrumentId(event.target.value)}>
                            <option value="">No linked asset</option>
                            {cashInstrumentId && !positions.some(item => item.instrumentId === cashInstrumentId) && !lots.some(item => item.instrumentId === cashInstrumentId) && <option value={cashInstrumentId}>{instruments.find(item => item.id === cashInstrumentId)?.code ?? 'Legacy asset'}</option>}
                            {instruments.filter(item => positions.some(position => position.instrumentId === item.id) || lots.some(lot => lot.instrumentId === item.id)).map(item => <option key={item.id} value={item.id}>{item.code} — {item.personalName || item.name}</option>)}
                          </select>
                        </Field>
                        <Field label="Source account"><select className={inputClass} value={cashSourceAccountId} onChange={event => setCashSourceAccountId(event.target.value)}><option value="">No source account</option>{settlementAccounts.filter(account => account.currency === cashCurrency).map(account => <option key={account.id} value={account.id}>{account.institutionName} · {account.accountNumber} ({account.currency})</option>)}</select></Field>
                        <Field label="Destination account"><select className={inputClass} value={cashDestinationAccountId} onChange={event => setCashDestinationAccountId(event.target.value)}><option value="">No destination account</option>{settlementAccounts.filter(account => account.currency === cashCurrency).map(account => <option key={account.id} value={account.id}>{account.institutionName} · {account.accountNumber} ({account.currency})</option>)}</select></Field>
                        <Field label={cashEntryType === 'ADJUSTMENT' ? 'Signed amount (+/-)' : 'Amount'}><input required type="number" min={cashEntryType === 'ADJUSTMENT' ? undefined : '0.00000001'} step="0.00000001" className={inputClass} value={cashAmount} onChange={event => setCashAmount(event.target.value)} /></Field>
                        <Field label="Description"><input maxLength={500} className={inputClass} value={cashDescription} onChange={event => setCashDescription(event.target.value)} placeholder="e.g. Initial cash balance" /></Field>
                        <Field label="Reason / source"><textarea required maxLength={500} rows={3} className={inputClass} value={cashReason} onChange={event => setCashReason(event.target.value)} placeholder="Document the source of this movement." /></Field>
                        <div className="flex flex-wrap gap-2"><button disabled={submitting || !cashAmount || !cashReason.trim()} className={buttonClass}>{editingCashEntry ? "Save correction" : "Record movement"}</button>{editingCashEntry && <button type="button" className={secondaryButtonClass} onClick={() => { setEditingCashEntry(null); setCashAmount(""); setCashDescription(""); setCashReason(""); setCashSourceAccountId(""); setCashDestinationAccountId(""); setCashInstrumentId("") }}>Cancel edit</button>}</div>
                      </form>
                      <p className="mt-4 rounded-lg bg-slate-50 p-3 text-xs text-slate-500">The cash history starts from the first recorded ledger movement. If the portfolio already had cash before this ledger was introduced, record an opening contribution or signed adjustment to establish that balance.</p>
                    </section>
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
                    <SectionHeading title="Stock lending and borrowing" subtitle="Track LEND and BORROW contracts by portfolio. Fee rates are stored as annual percentages; no accrual or tax calculation is implied." />
                    <div className="overflow-x-auto">
                      <table className="w-full min-w-[1050px] text-left text-sm">
                        <thead className="bg-slate-50 text-xs uppercase text-slate-500"><tr><th className="px-5 py-3">Instrument</th><th className="px-5 py-3">Direction</th><th className="px-5 py-3">Quantity</th><th className="px-5 py-3">Annual fee</th><th className="px-5 py-3">Period</th><th className="px-5 py-3">Account</th><th className="px-5 py-3">Status</th><th className="px-5 py-3">Action</th></tr></thead>
                        <tbody className="divide-y divide-slate-100">
                          {lendingContracts.map(contract => (
                            <tr key={contract.id}>
                              <td className="px-5 py-3"><p className="font-semibold">{contract.instrumentCode}</p><p className="text-xs text-slate-500">{instrumentDisplayName(contract.instrumentId, contract.instrumentName)}</p></td>
                              <td className="px-5 py-3">{contract.direction === 'LEND' ? 'Lending' : 'Borrowing'}</td>
                              <td className="px-5 py-3">{quantity(contract.quantity)}</td>
                              <td className="px-5 py-3">{contract.annualFeeRate.toLocaleString('pt-BR')}% p.a.</td>
                              <td className="px-5 py-3">{dateOnly(contract.startDate)} – {contract.endDate ? dateOnly(contract.endDate) : 'Open-ended'}</td>
                              <td className="px-5 py-3"><p>{contract.institutionName}</p><p className="text-xs text-slate-500">{contract.accountNumber}</p></td>
                              <td className="px-5 py-3">{contract.status}</td>
                              <td className="px-5 py-3">{contract.status === 'OPEN' && <button type="button" className={secondaryButtonClass} onClick={() => { setClosingLendingContractId(contract.id); setLendingCloseReason('') }}>Close</button>}</td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                      {lendingContracts.length === 0 && <EmptyState text="No securities lending contracts recorded for this portfolio." />}
                    </div>
                    {closingLendingContractId && (
                      <form onSubmit={submitLendingClose} className="border-t border-slate-100 bg-amber-50/50 p-4">
                        <div className="flex flex-wrap items-center justify-between gap-3"><h4 className="font-semibold">Close lending contract</h4><button type="button" className={secondaryButtonClass} onClick={() => setClosingLendingContractId(null)}>Cancel</button></div>
                        <div className="mt-3 flex flex-wrap gap-3"><div className="min-w-[240px] flex-1"><Field label="Reason for closing"><textarea required maxLength={500} rows={2} className={inputClass} value={lendingCloseReason} onChange={event => setLendingCloseReason(event.target.value)} /></Field></div><div className="flex items-end"><button disabled={submitting || !lendingCloseReason.trim()} className={buttonClass}>Confirm close</button></div></div>
                      </form>
                    )}
                  </section>
                  <section className="rounded-2xl border border-slate-200 bg-white p-5">
                    <h3 className="font-bold">Record lending contract</h3>
                    <p className="mt-1 text-xs text-slate-500">For listed stocks and ETFs. Choose the portfolio and settlement account explicitly.</p>
                    <form onSubmit={submitLendingContract} className="mt-4 space-y-4">
                      <Field label="Direction"><select className={inputClass} value={lendingDirection} onChange={event => setLendingDirection(event.target.value as 'LEND' | 'BORROW')}><option value="LEND">Lend my securities</option><option value="BORROW">Borrow securities</option></select></Field>
                      <Field label="Stock / ETF"><select required className={inputClass} value={lendingInstrumentId} onChange={event => { setLendingInstrumentId(event.target.value); setLendingAccountId('') }}><option value="">Select instrument</option>{instruments.filter(item => item.assetClass === 'EQUITY' || item.assetClass === 'ETF').map(item => <option key={item.id} value={item.id}>{item.code} — {item.personalName || item.name}</option>)}</select></Field>
                      <Field label="Settlement account"><select required className={inputClass} value={lendingAccountId} onChange={event => setLendingAccountId(event.target.value)}><option value="">Select account</option>{settlementAccounts.filter(account => account.currency === instruments.find(item => item.id === lendingInstrumentId)?.currency).map(account => <option key={account.id} value={account.id}>{account.institutionName} · {account.accountNumber} ({account.currency})</option>)}</select></Field>
                      <Field label="Quantity"><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={lendingQuantity} onChange={event => setLendingQuantity(event.target.value)} /></Field>
                      <Field label="Annual fee rate (%)"><input required type="number" min="0.00000001" step="0.00000001" className={inputClass} value={lendingAnnualFeeRate} onChange={event => setLendingAnnualFeeRate(event.target.value)} placeholder="e.g. 2.5" /></Field>
                      <Field label="Collateral (%) (optional)"><input type="number" min="0" step="0.00000001" className={inputClass} value={lendingCollateralPercent} onChange={event => setLendingCollateralPercent(event.target.value)} /></Field>
                      <div className="grid grid-cols-2 gap-3"><Field label="Start date"><input required type="date" className={inputClass} value={lendingStartDate} onChange={event => setLendingStartDate(event.target.value)} /></Field><Field label="End date (optional)"><input type="date" min={lendingStartDate} className={inputClass} value={lendingEndDate} onChange={event => setLendingEndDate(event.target.value)} /></Field></div>
                      <Field label="Counterparty (optional)"><input maxLength={150} className={inputClass} value={lendingCounterparty} onChange={event => setLendingCounterparty(event.target.value)} /></Field>
                      <Field label="Contract reference (optional)"><input maxLength={100} className={inputClass} value={lendingContractReference} onChange={event => setLendingContractReference(event.target.value)} /></Field>
                      <Field label="Notes (optional)"><textarea maxLength={500} rows={2} className={inputClass} value={lendingNotes} onChange={event => setLendingNotes(event.target.value)} /></Field>
                      <button disabled={submitting || !selectedPortfolioId || !lendingInstrumentId || !lendingAccountId} className={buttonClass}>Record contract</button>
                    </form>
                    <p className="mt-4 rounded-lg bg-slate-50 p-3 text-xs text-slate-500">This records the contract only. Record actual rental income, fees and taxes in Cash & income when they occur; projected provisions are not created.</p>
                  </section>
                </div>
              )}
            </div>
          )}

        </>
      )}
    </div>
  )
}

function Metric({ title, value, detail, icon }: { title: string; value: string; detail: string; icon: React.ReactNode }) {
  return <div className="rounded-2xl border border-slate-200 bg-white p-5"><div className="flex items-center justify-between"><p className="text-sm text-slate-500">{title}</p><span className="rounded-xl bg-blue-50 p-2.5 text-blue-600">{icon}</span></div><p className="mt-4 break-words text-xl font-bold text-slate-950">{value}</p><p className="mt-1 text-xs text-slate-400">{detail}</p></div>
}

function SummaryRow({ label, value }: { label: string; value: string }) {
  return <div className="flex items-center justify-between gap-4 border-b border-slate-100 pb-3 last:border-0 last:pb-0"><span className="text-sm text-slate-500">{label}</span><span className="text-sm font-semibold text-slate-800">{value}</span></div>
}

function SectionHeading({ title, subtitle, action }: { title: string; subtitle: string; action?: React.ReactNode }) {
  return <div className="flex flex-wrap items-center justify-between gap-3 p-5"><div><h3 className="font-bold text-slate-900">{title}</h3><p className="mt-1 text-xs text-slate-500">{subtitle}</p></div>{action}</div>
}

function EmptyState({ text }: { text: string }) {
  return <div className="px-5 py-10 text-center text-sm text-slate-400">{text}</div>
}
