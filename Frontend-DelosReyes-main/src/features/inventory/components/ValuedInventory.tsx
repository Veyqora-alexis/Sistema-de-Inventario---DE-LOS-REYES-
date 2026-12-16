// features/inventory/components/ValuedInventory.tsx
// Inventario valorizado (PB14): por producto, el stock al empezar el período,
// lo que se movió, el stock al terminar y cuánto vale (stock final x costo).
import { useState } from 'react'
import { FileSpreadsheet, FileText, Search } from 'lucide-react'
import { Button } from '@components/ui/Button'
import { formatCurrency, formatNumber } from '@lib/utils'
import { useValuedInventory, useDownloadValuedInventory } from '@features/reports/hooks/useReports'

const pad = (n: number) => String(n).padStart(2, '0')
// Fecha local como yyyy-MM-dd (toISOString usaría UTC y de noche cambiaría de día)
const toDateInput = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`

function defaultRange() {
  const today = new Date()
  return { from: toDateInput(new Date(today.getFullYear(), today.getMonth(), 1)), to: toDateInput(today) }
}

const COLUMNS = ['Código', 'Producto', 'Categoría', 'Costo unit.', 'Stock inicial', 'Entradas', 'Salidas',
  'Ventas', 'Ajustes', 'Stock final', 'Mínimo', 'Valor']

function Summary({ label, value, tone }: { label: string; value: string; tone?: 'danger' }) {
  return (
    <div className="card px-4 py-3">
      <p className="text-xs text-[var(--text-muted)]">{label}</p>
      <p className={`text-lg font-bold ${tone === 'danger' ? 'text-[var(--danger)]' : 'text-[var(--text-primary)]'}`}>{value}</p>
    </div>
  )
}

export function ValuedInventory() {
  const [draft, setDraft]     = useState(defaultRange)
  const [applied, setApplied] = useState(defaultRange)
  const [search, setSearch]   = useState('')

  const { data, isLoading, isFetching } = useValuedInventory(applied)
  const download = useDownloadValuedInventory()

  const invalidRange = !draft.from || !draft.to || draft.from > draft.to
  const q = search.trim().toLowerCase()
  const rows = (data?.rows ?? []).filter(r =>
    !q || r.code.toLowerCase().includes(q) || r.name.toLowerCase().includes(q) || r.category.toLowerCase().includes(q))

  return (
    <div className="space-y-4">
      <form
        className="flex flex-wrap items-end gap-3"
        onSubmit={e => { e.preventDefault(); if (!invalidRange) setApplied(draft) }}
      >
        <div>
          <label htmlFor="valued-from" className="field-label">Desde</label>
          <input id="valued-from" type="date" className="field-input" value={draft.from} max={draft.to || undefined}
            onChange={e => setDraft(d => ({ ...d, from: e.target.value }))} />
        </div>
        <div>
          <label htmlFor="valued-to" className="field-label">Hasta</label>
          <input id="valued-to" type="date" className="field-input" value={draft.to} min={draft.from || undefined}
            onChange={e => setDraft(d => ({ ...d, to: e.target.value }))} />
        </div>
        <Button type="submit" disabled={invalidRange} loading={isFetching && !isLoading}>Generar</Button>

        <div className="relative ml-auto w-full sm:w-64">
          <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-[var(--text-muted)]" />
          <input className="field-input pl-9" placeholder="Buscar producto..." value={search}
            onChange={e => setSearch(e.target.value)} aria-label="Buscar producto" />
        </div>
      </form>

      {invalidRange && (
        <p className="text-xs text-[var(--danger)]">La fecha de inicio no puede ser posterior a la fecha de fin.</p>
      )}

      {data && (
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
          <Summary label="Valor del inventario" value={formatCurrency(data.totalValue)} />
          <Summary label="Unidades en stock" value={formatNumber(data.totalUnits)} />
          <Summary label="Productos" value={formatNumber(data.productCount)} />
          <Summary label="Bajo su stock mínimo" value={formatNumber(data.lowStockCount)} tone={data.lowStockCount > 0 ? 'danger' : undefined} />
        </div>
      )}

      <div className="flex items-center justify-between gap-3 flex-wrap">
        <p className="text-xs text-[var(--text-muted)]">
          Del {applied.from} al {applied.to}. El valor es el stock final por el costo actual de cada producto.
        </p>
        <div className="flex gap-2">
          <Button variant="secondary" leftIcon={<FileSpreadsheet className="w-4 h-4" />}
            loading={download.isPending && download.variables?.format === 'excel'}
            disabled={!data} onClick={() => download.mutate({ format: 'excel', ...applied })}>
            Exportar Excel
          </Button>
          <Button variant="secondary" leftIcon={<FileText className="w-4 h-4" />}
            loading={download.isPending && download.variables?.format === 'pdf'}
            disabled={!data} onClick={() => download.mutate({ format: 'pdf', ...applied })}>
            Exportar PDF
          </Button>
        </div>
      </div>

      <div className="card overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full">
            <thead>
              <tr className="border-b border-[var(--border)]">
                {COLUMNS.map(h => (
                  <th key={h} className="text-left px-4 py-3 text-xs font-semibold text-[var(--text-muted)] uppercase tracking-wider whitespace-nowrap">{h}</th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-[var(--border)]">
              {isLoading ? (
                <tr><td colSpan={COLUMNS.length} className="px-4 py-12 text-center text-[var(--text-muted)]">Generando inventario...</td></tr>
              ) : rows.length === 0 ? (
                <tr><td colSpan={COLUMNS.length} className="px-4 py-12 text-center text-[var(--text-muted)]">Sin productos para mostrar</td></tr>
              ) : rows.map(r => (
                <tr key={r.productId} data-low-stock={r.lowStock || undefined}
                  className={r.lowStock ? 'bg-[var(--danger-light)]' : 'hover:bg-[var(--bg-subtle)] transition-colors'}>
                  <td className="px-4 py-3 text-sm font-mono text-[var(--accent-text)] whitespace-nowrap">{r.code}</td>
                  <td className="px-4 py-3 text-sm text-[var(--text-primary)] max-w-[220px] truncate">{r.name}</td>
                  <td className="px-4 py-3 text-sm text-[var(--text-muted)] whitespace-nowrap">{r.category}</td>
                  <td className="px-4 py-3 text-sm text-[var(--text-muted)] whitespace-nowrap">{formatCurrency(r.costPrice)}</td>
                  <td className="px-4 py-3 text-sm text-[var(--text-primary)]">{r.initialStock}</td>
                  <td className="px-4 py-3 text-sm text-[var(--success)]">{r.entries > 0 ? `+${r.entries}` : r.entries}</td>
                  <td className="px-4 py-3 text-sm text-[var(--danger)]">{r.exits > 0 ? `-${r.exits}` : r.exits}</td>
                  <td className="px-4 py-3 text-sm text-[var(--danger)]">{r.sales > 0 ? `-${r.sales}` : r.sales}</td>
                  <td className="px-4 py-3 text-sm text-[var(--warning)]">{r.adjustments > 0 ? `+${r.adjustments}` : r.adjustments}</td>
                  <td className={`px-4 py-3 text-sm font-semibold ${r.lowStock ? 'text-[var(--danger)]' : 'text-[var(--text-primary)]'}`}>{r.finalStock}</td>
                  <td className="px-4 py-3 text-sm text-[var(--text-muted)]">{r.minimumStock}</td>
                  <td className="px-4 py-3 text-sm font-medium text-[var(--text-primary)] whitespace-nowrap">{formatCurrency(r.value)}</td>
                </tr>
              ))}
            </tbody>
            {data && rows.length > 0 && (
              <tfoot>
                <tr className="border-t-2 border-[var(--border)] bg-[var(--bg-subtle)]">
                  <td colSpan={9} className="px-4 py-3 text-sm font-semibold text-[var(--text-primary)]">
                    Total {q ? '(todo el inventario)' : ''}
                  </td>
                  <td className="px-4 py-3 text-sm font-semibold text-[var(--text-primary)]">{formatNumber(data.totalUnits)}</td>
                  <td />
                  <td className="px-4 py-3 text-sm font-bold text-[var(--text-primary)] whitespace-nowrap">{formatCurrency(data.totalValue)}</td>
                </tr>
              </tfoot>
            )}
          </table>
        </div>
      </div>
    </div>
  )
}
