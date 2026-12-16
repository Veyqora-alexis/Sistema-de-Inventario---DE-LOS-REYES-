// features/vehicles/components/VehicleProductsModal.tsx
// Productos compatibles con un vehículo (PB08).
import { Package } from 'lucide-react'
import { Button } from '@components/ui/Button'
import { Modal, ModalBody, ModalFooter } from '@components/ui/Modal'
import { useProductsByVehicle } from '@features/products/hooks/useProducts'
import type { Vehicle } from '@interfaces/api.types'

interface Props {
  vehicle: Vehicle
  onClose: () => void
}

export function VehicleProductsModal({ vehicle, onClose }: Props) {
  const { data, isLoading } = useProductsByVehicle(vehicle.id)
  const products = data?.content ?? []

  return (
    <Modal
      size="lg"
      icon={<Package />}
      title="Productos compatibles"
      description={`${vehicle.brand} ${vehicle.model} ${vehicle.year}${vehicle.engine ? ` · ${vehicle.engine}` : ''}`}
      onClose={onClose}
    >
      <ModalBody>
        {isLoading ? (
          <p className="text-sm py-6 text-center" style={{ color: 'var(--text-muted)' }}>Cargando productos...</p>
        ) : products.length === 0 ? (
          <div className="py-8 text-center">
            <Package className="w-10 h-10 mx-auto mb-2" style={{ color: 'var(--border-hover)' }} />
            <p className="text-sm" style={{ color: 'var(--text-muted)' }}>
              Este vehículo aún no tiene productos compatibles.
            </p>
          </div>
        ) : (
          <ul className="max-h-80 overflow-y-auto divide-y" style={{ borderColor: 'var(--border)' }}>
            {products.map(p => (
              <li key={p.id} className="flex items-center justify-between gap-3 py-2.5">
                <div className="min-w-0">
                  <p className="text-sm font-medium truncate" style={{ color: 'var(--text-primary)' }}>{p.name}</p>
                  <p className="text-xs" style={{ color: 'var(--text-muted)' }}>{p.code}</p>
                </div>
                <span className="text-xs whitespace-nowrap" style={{ color: p.lowStock ? 'var(--danger)' : 'var(--text-muted)' }}>
                  Stock: {p.stock}
                </span>
              </li>
            ))}
          </ul>
        )}
      </ModalBody>
      <ModalFooter>
        <Button variant="secondary" onClick={onClose}>Cerrar</Button>
      </ModalFooter>
    </Modal>
  )
}
