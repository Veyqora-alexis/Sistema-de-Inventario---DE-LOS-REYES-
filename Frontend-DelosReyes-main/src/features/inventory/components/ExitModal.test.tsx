// Salida de mercadería (PB11): el motivo es obligatorio y viaja al servidor.
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ExitModal } from '@features/inventory/components/ExitModal'
import type { Product } from '@interfaces/api.types'

const mutateAsync = vi.fn()

vi.mock('@features/inventory/hooks/useInventory', () => ({
  useRegisterExit: () => ({ mutateAsync, isPending: false }),
}))

const products = [{ id: 7, code: 'PEU-001', name: 'Filtro de aceite', stock: 10 }] as unknown as Product[]

async function fillProductAndQuantity() {
  await userEvent.selectOptions(screen.getAllByRole('combobox')[0], '7')
}

describe('ExitModal — motivo de la salida', () => {
  beforeEach(() => {
    mutateAsync.mockReset().mockResolvedValue({})
  })

  it('ofrece los tres motivos', () => {
    render(<ExitModal products={products} onClose={vi.fn()} />)

    const motivo = screen.getByLabelText(/Motivo/)
    expect(motivo).toBeRequired()
    expect(screen.getByRole('option', { name: 'Merma' })).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'Pérdida' })).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'Devolución al proveedor' })).toBeInTheDocument()
  })

  it('sin motivo no envía la salida', async () => {
    render(<ExitModal products={products} onClose={vi.fn()} />)
    await fillProductAndQuantity()

    await userEvent.click(screen.getByRole('button', { name: 'Registrar salida' }))

    expect(mutateAsync).not.toHaveBeenCalled()
  })

  it('con motivo envía la salida con ese motivo', async () => {
    const onClose = vi.fn()
    render(<ExitModal products={products} onClose={onClose} />)
    await fillProductAndQuantity()
    await userEvent.selectOptions(screen.getByLabelText(/Motivo/), 'LOSS')

    await userEvent.click(screen.getByRole('button', { name: 'Registrar salida' }))

    expect(mutateAsync).toHaveBeenCalledWith(expect.objectContaining({ productId: 7, exitReason: 'LOSS' }))
    expect(onClose).toHaveBeenCalled()
  })
})
