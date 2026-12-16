// Guía de entrada (PB10): proveedor, varios productos y envío de todo en una sola guía.
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { EntryModal } from '@features/inventory/components/EntryModal'
import type { Product } from '@interfaces/api.types'

const mutateAsync = vi.fn()

vi.mock('@features/inventory/hooks/useInventory', () => ({
  useRegisterReceipt: () => ({ mutateAsync, isPending: false }),
}))

const products = [
  { id: 7, code: 'PEU-001', name: 'Filtro de aceite', stock: 10 },
  { id: 8, code: 'REN-002', name: 'Pastilla de freno', stock: 4 },
] as unknown as Product[]

describe('EntryModal — guía de entrada', () => {
  beforeEach(() => {
    mutateAsync.mockReset().mockResolvedValue({ receiptNumber: 'GE-000001' })
  })

  it('el proveedor es obligatorio', () => {
    render(<EntryModal products={products} onClose={vi.fn()} />)

    expect(screen.getByLabelText(/Proveedor/)).toBeRequired()
  })

  it('arranca con el producto de la alerta ya elegido', () => {
    render(<EntryModal products={products} initialProductId={8} onClose={vi.fn()} />)

    expect(screen.getByLabelText('Producto 1')).toHaveValue('8')
  })

  it('un producto ya elegido no se ofrece en las otras líneas', async () => {
    render(<EntryModal products={products} onClose={vi.fn()} />)
    await userEvent.selectOptions(screen.getByLabelText('Producto 1'), '7')
    await userEvent.click(screen.getByRole('button', { name: /Agregar producto/ }))

    const segunda = screen.getByLabelText('Producto 2')
    expect(segunda).not.toHaveTextContent('PEU-001')
    expect(segunda).toHaveTextContent('REN-002')
  })

  it('envía todos los productos en una sola guía', async () => {
    const onClose = vi.fn()
    render(<EntryModal products={products} onClose={onClose} />)

    await userEvent.type(screen.getByLabelText(/Proveedor/), '  Repuestos Perú SAC ')
    await userEvent.type(screen.getByLabelText(/factura/), 'F001-123')

    await userEvent.selectOptions(screen.getByLabelText('Producto 1'), '7')
    await userEvent.clear(screen.getByLabelText('Cantidad 1'))
    await userEvent.type(screen.getByLabelText('Cantidad 1'), '5')
    await userEvent.type(screen.getByLabelText('Costo unitario 1'), '12.5')

    await userEvent.click(screen.getByRole('button', { name: /Agregar producto/ }))
    await userEvent.selectOptions(screen.getByLabelText('Producto 2'), '8')
    await userEvent.clear(screen.getByLabelText('Cantidad 2'))
    await userEvent.type(screen.getByLabelText('Cantidad 2'), '3')
    await userEvent.type(screen.getByLabelText('Costo unitario 2'), '8')

    await userEvent.click(screen.getByRole('button', { name: 'Registrar guía' }))

    expect(mutateAsync).toHaveBeenCalledTimes(1)
    expect(mutateAsync).toHaveBeenCalledWith({
      supplier: 'Repuestos Perú SAC',
      invoiceNumber: 'F001-123',
      observation: undefined,
      items: [
        { productId: 7, quantity: 5, unitCost: 12.5 },
        { productId: 8, quantity: 3, unitCost: 8 },
      ],
    })
    expect(onClose).toHaveBeenCalled()
  })

  it('sin proveedor no envía la guía', async () => {
    render(<EntryModal products={products} initialProductId={7} onClose={vi.fn()} />)
    await userEvent.type(screen.getByLabelText('Costo unitario 1'), '10')

    await userEvent.click(screen.getByRole('button', { name: 'Registrar guía' }))

    expect(mutateAsync).not.toHaveBeenCalled()
  })

  it('no se puede quitar la única línea', () => {
    render(<EntryModal products={products} onClose={vi.fn()} />)

    expect(screen.getByRole('button', { name: 'Quitar producto 1' })).toBeDisabled()
  })
})
