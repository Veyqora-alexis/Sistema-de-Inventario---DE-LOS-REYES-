// features/products/components/VehicleCompatibilityField.tsx
// Elegir los vehículos con los que es compatible un producto (PB08).
// Es solo de presentación: la lista y la selección vienen de la página.
import { useMemo, useState } from 'react'
import { Search, X } from 'lucide-react'
import type { Vehicle } from '@interfaces/api.types'

interface Props {
  vehicles:    Vehicle[]
  selectedIds: number[]
  onChange:    (ids: number[]) => void
  isLoading?:  boolean
}

const vehicleLabel = (v: Vehicle) =>
  `${v.brand} ${v.model} ${v.year}${v.engine ? ` · ${v.engine}` : ''}`

export function VehicleCompatibilityField({ vehicles, selectedIds, onChange, isLoading }: Props) {
  const [search, setSearch] = useState('')

  const selected = useMemo(
    () => vehicles.filter(v => selectedIds.includes(v.id)),
    [vehicles, selectedIds],
  )

  const visible = useMemo(() => {
    const q = search.trim().toLowerCase()
    if (!q) return vehicles
    return vehicles.filter(v => vehicleLabel(v).toLowerCase().includes(q))
  }, [vehicles, search])

  const toggle = (id: number) =>
    onChange(selectedIds.includes(id) ? selectedIds.filter(x => x !== id) : [...selectedIds, id])

  if (isLoading) {
    return <p className="text-sm text-[var(--text-muted)]">Cargando vehículos...</p>
  }

  if (vehicles.length === 0) {
    return (
      <p className="text-sm text-[var(--text-muted)]">
        Aún no hay vehículos registrados. Créalos primero en la sección Vehículos.
      </p>
    )
  }

  return (
    <div className="space-y-3">
      {selected.length > 0 && (
        <div className="flex flex-wrap gap-2">
          {selected.map(v => (
            <span key={v.id}
              className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-[var(--accent-light)] text-xs text-[var(--text-primary)]">
              {vehicleLabel(v)}
              <button type="button" aria-label={`Quitar ${vehicleLabel(v)}`} onClick={() => toggle(v.id)}
                className="text-[var(--text-muted)] hover:text-[var(--text-primary)]">
                <X className="w-3 h-3" />
              </button>
            </span>
          ))}
        </div>
      )}

      <div className="relative">
        <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-[var(--text-muted)]" />
        <input
          value={search}
          onChange={e => setSearch(e.target.value)}
          placeholder="Buscar marca, modelo, año o motor..."
          className="w-full pl-9 pr-4 py-2 bg-[var(--bg-base)] border border-[var(--border)] rounded-lg text-[var(--text-primary)] placeholder-[var(--text-disabled)] focus:outline-none focus:ring-2 focus:ring-[var(--accent)]"
        />
      </div>

      <div className="max-h-56 overflow-y-auto rounded-lg border border-[var(--border)] divide-y divide-[var(--border)]">
        {visible.length === 0 ? (
          <p className="px-4 py-3 text-sm text-[var(--text-muted)]">No hay vehículos que coincidan.</p>
        ) : (
          visible.map(v => (
            <label key={v.id}
              className="flex items-center gap-3 px-4 py-2 text-sm text-[var(--text-primary)] cursor-pointer hover:bg-[var(--bg-subtle)]">
              <input type="checkbox" checked={selectedIds.includes(v.id)} onChange={() => toggle(v.id)} />
              {vehicleLabel(v)}
            </label>
          ))
        )}
      </div>

      <p className="text-xs text-[var(--text-muted)]">
        {selected.length === 0
          ? 'Sin vehículos seleccionados.'
          : `${selected.length} vehículo${selected.length === 1 ? '' : 's'} compatible${selected.length === 1 ? '' : 's'}.`}
      </p>
    </div>
  )
}
