import { useCallback, useEffect, useState } from 'react'
import { apiFetch } from '../api'

type Coupon = {
  id: string
  investmentLotId: string
  couponNumber: number
  paymentDate: string
  amortizationPercent: number
  amortizationBasis: 'ISSUE_VALUE' | 'COUPON_DATE_VALUE'
  interestReincorporated: boolean
}

export default function FixedIncomeCouponSchedule({
  apiBaseUrl,
  portfolioId,
  lotId,
}: {
  apiBaseUrl: string
  portfolioId: string
  lotId: string
}) {
  const [coupons, setCoupons] = useState<Coupon[]>([])
  const [loading, setLoading] = useState(false)
  const [savingId, setSavingId] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)

  const endpoint = `${apiBaseUrl}/api/portfolios/${portfolioId}/investment-lots/${lotId}/coupons`

  const load = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      const response = await apiFetch(endpoint)
      if (!response.ok) throw new Error(`Unable to load coupons (HTTP ${response.status})`)
      setCoupons(await response.json() as Coupon[])
    } catch (loadError) {
      setError(loadError instanceof Error ? loadError.message : 'Unable to load coupon schedule.')
    } finally {
      setLoading(false)
    }
  }, [endpoint])

  useEffect(() => { void load() }, [load])

  async function generate() {
    if (coupons.length > 0 && !window.confirm('Regenerating replaces all current coupon dates and per-coupon settings. Continue?')) return
    setLoading(true)
    setError(null)
    setMessage(null)
    try {
      const response = await apiFetch(`${endpoint}/generate`, { method: 'POST' })
      if (!response.ok) throw new Error((await response.text()) || `Unable to generate schedule (HTTP ${response.status})`)
      setCoupons(await response.json() as Coupon[])
      setMessage('Coupon dates generated. Review and save each coupon below.')
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : 'Unable to generate coupon schedule.')
    } finally {
      setLoading(false)
    }
  }

  async function save(coupon: Coupon) {
    setSavingId(coupon.id)
    setError(null)
    setMessage(null)
    try {
      const response = await apiFetch(`${endpoint}/${coupon.id}`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          paymentDate: coupon.paymentDate,
          amortizationPercent: coupon.amortizationPercent,
          amortizationBasis: coupon.amortizationBasis,
          interestReincorporated: coupon.interestReincorporated,
        }),
      })
      if (!response.ok) throw new Error((await response.text()) || `Unable to save coupon (HTTP ${response.status})`)
      const saved = await response.json() as Coupon
      setCoupons(current => current.map(item => item.id === saved.id ? saved : item))
      setMessage(`Coupon ${saved.couponNumber} saved.`)
    } catch (saveError) {
      setError(saveError instanceof Error ? saveError.message : 'Unable to save coupon.')
    } finally {
      setSavingId(null)
    }
  }

  function updateCoupon(id: string, patch: Partial<Coupon>) {
    setCoupons(current => current.map(item => item.id === id ? { ...item, ...patch } : item))
  }

  return (
    <section className="mt-5 rounded-xl border border-slate-200 bg-slate-50 p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h4 className="font-semibold text-slate-900">Coupon and amortization schedule</h4>
          <p className="mt-1 text-xs text-slate-500">Generate dates from accrual start, coupon frequency and maturity. Dates are not adjusted for holidays yet; business-calendar adjustment will be added with the calendar engine.</p>
        </div>
        <button type="button" className="rounded-lg border border-slate-300 bg-white px-3 py-2 text-xs font-semibold text-slate-700 disabled:opacity-50" disabled={loading} onClick={() => void generate()}>
          {loading ? 'Working…' : coupons.length ? 'Regenerate schedule' : 'Generate coupon dates'}
        </button>
      </div>
      {error && <p className="mt-3 text-sm text-rose-700">{error}</p>}
      {message && <p className="mt-3 text-sm text-emerald-700">{message}</p>}
      {coupons.length > 0 && (
        <div className="mt-4 overflow-x-auto">
          <table className="w-full min-w-[850px] text-left text-sm">
            <thead className="text-xs uppercase text-slate-500"><tr><th className="pb-2 pr-3">#</th><th className="pb-2 pr-3">Payment date</th><th className="pb-2 pr-3">Amortized (%)</th><th className="pb-2 pr-3">Percentage base</th><th className="pb-2 pr-3">Interest reincorporated</th><th className="pb-2">Action</th></tr></thead>
            <tbody className="divide-y divide-slate-200">
              {coupons.map(coupon => (
                <tr key={coupon.id}>
                  <td className="py-2 pr-3 font-semibold">{coupon.couponNumber}</td>
                  <td className="py-2 pr-3"><input type="date" className="min-h-9 rounded-md border border-slate-300 bg-white px-2" value={coupon.paymentDate} onChange={event => updateCoupon(coupon.id, { paymentDate: event.target.value })} /></td>
                  <td className="py-2 pr-3"><input type="number" min="0" max="100" step="0.000001" className="min-h-9 w-28 rounded-md border border-slate-300 bg-white px-2" value={coupon.amortizationPercent} onChange={event => updateCoupon(coupon.id, { amortizationPercent: Number(event.target.value) })} /></td>
                  <td className="py-2 pr-3"><select className="min-h-9 rounded-md border border-slate-300 bg-white px-2" value={coupon.amortizationBasis} onChange={event => updateCoupon(coupon.id, { amortizationBasis: event.target.value as Coupon['amortizationBasis'] })}><option value="ISSUE_VALUE">Issue value</option><option value="COUPON_DATE_VALUE">Value on coupon date</option></select></td>
                  <td className="py-2 pr-3"><label className="flex items-center gap-2"><input type="checkbox" checked={coupon.interestReincorporated} onChange={event => updateCoupon(coupon.id, { interestReincorporated: event.target.checked })} /><span className="text-xs">Yes</span></label></td>
                  <td className="py-2"><button type="button" className="rounded-md bg-blue-600 px-3 py-2 text-xs font-semibold text-white disabled:opacity-50" disabled={savingId === coupon.id} onClick={() => void save(coupon)}>{savingId === coupon.id ? 'Saving…' : 'Save'}</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {!loading && coupons.length === 0 && <p className="mt-3 text-xs text-slate-500">No coupon dates generated yet.</p>}
    </section>
  )
}
