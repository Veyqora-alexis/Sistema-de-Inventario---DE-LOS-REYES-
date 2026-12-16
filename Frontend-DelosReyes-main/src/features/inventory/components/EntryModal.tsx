// features/inventory/components/EntryModal.tsx
// Guía de entrada de mercadería (PB10): proveedor, N° de factura y uno o
// varios productos con su cantidad y costo unitario. Todo queda en una sola
// guía con su correlativo.
import { useState } from 'react'
import { PackagePlus, Plus, Trash2 } from 'lucide-react'
import { useRegisterReceipt } from '@features/inventory/hooks/useInventory'
import { Button } from '@components/ui/Button'
import { ModalBody, ModalFooter } from '@components/ui/Modal'
import { formatCurrency } from '@lib/utils'
import type { Product } from '@interfaces/api.types'
import { InventoryModal, ProductOptions } from '@features/inventory/components/InventoryModal'

interface Line {
  key: number
  productId: number
  quantity: number
  unitCost: string   // texto: así el campo puede quedar vacío mientras se escribe
}

let nextKey = 1
const newLine = (productId = 0): Line => ({ key: nextKey++, productId, quantity: 1, unitCost: '' })

export function EntryModal({ products, initialProductId = 0, onClose }: {
  products: Product[]
  // Producto ya elegido cuando se llega desde "Alertas de stock"
  initialProductId?: number
  onClose: () => void
}) {
  const [supplier, setSupplier]           = useState('')
  const [invoiceNumber, setInvoiceNumber] = useState('')
  const [observation, setObservation]     = useState('')
  const [lines, setLines]                 = useState<Line[]>(() => [newLine(initialProductId)])
  const receiptMutation = useRegisterReceipt()

  const updateLine = (key: number, patch: Partial<Line>) =>
    setLines(ls => ls.map(l => (l.key === key ? { ...l, ...patch } : l)))

  const removeLine = (key: number) =>
    setLines(ls => (ls.length > 1 ? ls.filter(l => l.key !== key) : ls))

  // Un producto no puede repetirse en la guía: se oculta de las demás líneas
  const optionsFor = (line: Line) =>
    products.filter(p => p.id === line.productId || !lines.some(l => l.productId === p.id))

  const total = lines.reduce((sum, l) => sum + l.quantity * (Number(l.unitCost) || 0), 0)

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    await receiptMutation.mutateAsync({
      supplier:      supplier.trim(),
      invoiceNumber: invoiceNumber.trim() || undefined,
      observation:   observation.trim() || undefined,
      items: lines.map(l => ({
        productId: l.productId,
        quantity:  l.quantity,
        unitCost:  Number(l.unitCost),
      })),
    })
    onClose()
  }

  return (
    <InventoryModal
      size="xl"
      icon={<PackagePlus />}
      tone="success"
      title="Guía de entrada"
      description="Registra la mercadería que llega de un proveedor."
      onClose={onClose}
    >
      <form onSubmit={handleSubmit}>
        <ModalBody>
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div>
            <label htmlFor="receipt-supplier" className="field-label">Proveedor *</label>
            <input
              id="receipt-supplier"
              className="field-input"
              required
              maxLength={200}
              value={supplier}
              onChange={e => setSupplier(e.target.value)}
            />
          </div>
          <div>
            <label htmlFor="receipt-invoice" className="field-label">N° de factura</label>
            <input
              id="receipt-invoice"
              className="field-input"
              maxLength={50}
              placeholder="F001-000123"
              value={invoiceNumber}
              onChange={e => setInvoiceNumber(e.target.value)}
            />
          </div>
        </div>

        <div>
          <p className="field-label">Productos *</p>
          <div className="space-y-2">
            {lines.map((line, i) => (
              <div key={line.key} className="grid grid-cols-12 gap-2 items-center">
                <select
                  aria-label={`Producto ${i + 1}`}
                  className="field-input col-span-12 sm:col-span-6"
                  required
                  value={line.productId || ''}
                  onChange={e => updateLine(line.key, { productId: Number(e.target.value) })}
                >
                  <ProductOptions products={optionsFor(line)} />
                </select>
                <input
                  type="number"
                  aria-label={`Cantidad ${i + 1}`}
                  className="field-input col-span-5 sm:col-span-2"
                  required
                  min={1}
                  value={line.quantity}
                  onChange={e => updateLine(line.key, { quantity: Number(e.target.value) })}
                />
                <input
                  type="number"
                  aria-label={`Costo unitario ${i + 1}`}
                  className="field-input col-span-5 sm:col-span-3"
                  required
                  min={0}
                  step="0.01"
                  placeholder="Costo"
                  value={line.unitCost}
                  onChange={e => updateLine(line.key, { unitCost: e.target.value })}
                />
                <button
                  type="button"
                  aria-label={`Quitar producto ${i + 1}`}
                  disabled={lines.length === 1}
                  onClick={() => removeLine(line.key)}
                  className="col-span-2 sm:col-span-1 flex justify-center text-[var(--text-muted)] hover:text-[var(--danger)] disabled:opacity-30"
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>
            ))}
          </div>
          <button
            type="button"
            onClick={() => setLines(ls => [...ls, newLine()])}
            disabled={lines.length >= products.length}
            className="mt-2 flex items-center gap-1.5 text-xs font-medium text-[var(--accent)] disabled:opacity-40"
          >
            <Plus className="w-3.5 h-3.5" /> Agregar producto
          </button>
        </div>

        <div>
          <label htmlFor="receipt-observation" className="field-label">Observación</label>
          <input
            id="receipt-observation"
            className="field-input"
            maxLength={500}
            value={observation}
            onChange={e => setObservation(e.target.value)}
          />
        </div>

        <p className="text-sm text-[var(--text-muted)] text-right">
          Costo total de la guía: <span className="font-semibold text-[var(--text-primary)]">{formatCurrency(total)}</span>
        </p>

        </ModalBody>
        <ModalFooter>
          <Button type="button" variant="secondary" onClick={onClose}>Cancelar</Button>
          <Button type="submit" loading={receiptMutation.isPending}>
            Registrar guía
          </Button>
        </ModalFooter>
      </form>
    </InventoryModal>
  )
}
