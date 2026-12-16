import { describe, expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { VehicleCompatibilityField } from '@features/products/components/VehicleCompatibilityField'
import type { Vehicle } from '@interfaces/api.types'

const vehicles: Vehicle[] = [
  { id: 1, brand: 'Peugeot', model: '208', year: 2020, engine: '1.6L', displayName: 'Peugeot 208' },
  { id: 2, brand: 'Renault', model: 'Duster', year: 2019, engine: '', displayName: 'Renault Duster' },
]

describe('VehicleCompatibilityField', () => {
  it('marca un vehículo y avisa la nueva selección', async () => {
    const onChange = vi.fn()
    render(<VehicleCompatibilityField vehicles={vehicles} selectedIds={[1]} onChange={onChange} />)

    await userEvent.setup().click(screen.getByLabelText(/Renault Duster 2019/))

    expect(onChange).toHaveBeenCalledWith([1, 2])
  })

  it('quita un vehículo ya seleccionado, también el último', async () => {
    const onChange = vi.fn()
    render(<VehicleCompatibilityField vehicles={vehicles} selectedIds={[1]} onChange={onChange} />)

    await userEvent.setup().click(screen.getByRole('button', { name: /Quitar Peugeot 208/ }))

    expect(onChange).toHaveBeenCalledWith([])
  })

  it('filtra la lista al buscar', async () => {
    render(<VehicleCompatibilityField vehicles={vehicles} selectedIds={[]} onChange={vi.fn()} />)

    await userEvent.setup().type(screen.getByPlaceholderText(/Buscar marca/), 'duster')

    expect(screen.queryByLabelText(/Peugeot 208/)).not.toBeInTheDocument()
    expect(screen.getByLabelText(/Renault Duster/)).toBeInTheDocument()
  })

  it('avisa cuando todavía no hay vehículos registrados', () => {
    render(<VehicleCompatibilityField vehicles={[]} selectedIds={[]} onChange={vi.fn()} />)

    expect(screen.getByText(/Aún no hay vehículos registrados/)).toBeInTheDocument()
  })
})
