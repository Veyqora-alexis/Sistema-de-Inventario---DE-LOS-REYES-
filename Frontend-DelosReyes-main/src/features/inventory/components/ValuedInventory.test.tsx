// Inventario valorizado (PB14): reporte por rango de fechas, productos bajo mínimo en rojo y exportación.
import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ValuedInventory } from '@features/inventory/components/ValuedInventory'
import type { ValuedInventoryReport } from '@interfaces/api.types'

const report: ValuedInventoryReport = {
  from: '2026-11-01',
  to: '2026-11-22',
  productCount: 2,
  lowStockCount: 1,
  totalUnits: 19,
  totalValue: 250,
  rows: [
    { productId: 1, code: 'PEU-001', name: 'Pastilla de freno', category: 'Frenos', costPrice: 10, minimumStock: 5,
      initialStock: 12, entries: 8, exits: 1, sales: 4, adjustments: -2, finalStock: 16, value: 160, lowStock: false },
    { productId: 2, code: 'REN-002', name: 'Filtro de aceite', category: 'Motor', costPrice: 30, minimumStock: 5,
      initialStock: 3, entries: 0, exits: 0, sales: 0, adjustments: 0, finalStock: 3, value: 90, lowStock: true },
  ],
}

const useValuedInventory = vi.fn()
const mutate = vi.fn()

vi.mock('@features/reports/hooks/useReports', () => ({
  useValuedInventory: (params: unknown) => useValuedInventory(params),
  useDownloadValuedInventory: () => ({ mutate, isPending: false, variables: undefined }),
}))

describe('ValuedInventory', () => {
  beforeEach(() => {
    useValuedInventory.mockReset().mockReturnValue({ data: report, isLoading: false, isFetching: false })
    mutate.mockReset()
  })

  it('muestra cada producto con su stock inicial, movimientos, stock final y valor', () => {
    render(<ValuedInventory />)

    const row = screen.getByText('PEU-001').closest('tr') as HTMLElement
    expect(row).toHaveTextContent('Pastilla de freno')
    expect(row).toHaveTextContent('12')
    expect(row).toHaveTextContent('+8')
    expect(row).toHaveTextContent('-4')
    expect(row).toHaveTextContent('-2')
    expect(row).toHaveTextContent('16')
  })

  it('resalta en rojo los productos bajo su stock mínimo', () => {
    render(<ValuedInventory />)

    expect(screen.getByText('REN-002').closest('tr')).toHaveAttribute('data-low-stock', 'true')
    expect(screen.getByText('PEU-001').closest('tr')).not.toHaveAttribute('data-low-stock')
  })

  it('muestra el valor total y cuántos están bajo el mínimo', () => {
    render(<ValuedInventory />)

    expect(screen.getByText('Valor del inventario')).toBeInTheDocument()
    expect(screen.getByText('Bajo su stock mínimo').nextElementSibling).toHaveTextContent('1')
  })

  it('pide el reporte con el rango de fechas elegido al presionar Generar', async () => {
    render(<ValuedInventory />)

    fireEvent.change(screen.getByLabelText('Desde'), { target: { value: '2026-10-01' } })
    fireEvent.change(screen.getByLabelText('Hasta'), { target: { value: '2026-10-31' } })
    await userEvent.click(screen.getByRole('button', { name: 'Generar' }))

    expect(useValuedInventory).toHaveBeenLastCalledWith({ from: '2026-10-01', to: '2026-10-31' })
  })

  it('no deja generar con la fecha de inicio posterior a la de fin', () => {
    render(<ValuedInventory />)

    fireEvent.change(screen.getByLabelText('Desde'), { target: { value: '2026-12-01' } })
    fireEvent.change(screen.getByLabelText('Hasta'), { target: { value: '2026-11-01' } })

    expect(screen.getByRole('button', { name: 'Generar' })).toBeDisabled()
    expect(screen.getByText(/no puede ser posterior/)).toBeInTheDocument()
  })

  it('exporta a Excel y a PDF con el rango generado', async () => {
    render(<ValuedInventory />)
    const { from, to } = useValuedInventory.mock.calls[0][0] as { from: string; to: string }

    await userEvent.click(screen.getByRole('button', { name: /Exportar Excel/ }))
    await userEvent.click(screen.getByRole('button', { name: /Exportar PDF/ }))

    expect(mutate).toHaveBeenCalledWith({ format: 'excel', from, to })
    expect(mutate).toHaveBeenCalledWith({ format: 'pdf', from, to })
  })

  it('busca por código o nombre sin cambiar los totales', async () => {
    render(<ValuedInventory />)

    await userEvent.type(screen.getByLabelText('Buscar producto'), 'filtro')

    expect(screen.queryByText('PEU-001')).not.toBeInTheDocument()
    expect(screen.getByText('REN-002')).toBeInTheDocument()
  })

  it('mientras carga no habilita la exportación', () => {
    useValuedInventory.mockReturnValue({ data: undefined, isLoading: true, isFetching: true })
    render(<ValuedInventory />)

    expect(screen.getByRole('button', { name: /Exportar Excel/ })).toBeDisabled()
    expect(screen.getByText('Generando inventario...')).toBeInTheDocument()
  })
})
