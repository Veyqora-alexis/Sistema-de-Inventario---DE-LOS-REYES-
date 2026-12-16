// Menú móvil (PB02): en pantallas chicas el menú se abre con un botón.
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { MainLayout } from '@components/layout/MainLayout'
import { useUIStore } from '@store/ui.store'

// Sidebar y Header traen datos del servidor: aquí solo importa el menú
vi.mock('@components/layout/Sidebar', () => ({
  Sidebar: ({ isDesktop }: { isDesktop: boolean }) => <aside data-testid="sidebar" data-desktop={String(isDesktop)} />,
}))
vi.mock('@components/layout/Header', async () => {
  const { useUIStore: store } = await import('@store/ui.store')
  return {
    Header: () => {
      const { mobileMenuOpen, setMobileMenuOpen } = store()
      return (
        <button aria-label={mobileMenuOpen ? 'Cerrar menú' : 'Abrir menú'} onClick={() => setMobileMenuOpen(!mobileMenuOpen)} />
      )
    },
  }
})

function mockScreen(isDesktop: boolean) {
  window.matchMedia = vi.fn().mockReturnValue({
    matches: isDesktop,
    addEventListener: vi.fn(),
    removeEventListener: vi.fn(),
  })
}

const renderLayout = () =>
  render(<MemoryRouter><MainLayout /></MemoryRouter>)

describe('MainLayout — menú móvil', () => {
  beforeEach(() => {
    useUIStore.setState({ mobileMenuOpen: false })
  })

  it('en pantalla chica el menú empieza cerrado y sin fondo oscuro', () => {
    mockScreen(false)
    renderLayout()

    expect(screen.getByTestId('sidebar')).toHaveAttribute('data-desktop', 'false')
    expect(screen.queryByTestId('menu-backdrop')).toBeNull()
  })

  it('el botón abre el menú y el fondo oscuro lo cierra', async () => {
    mockScreen(false)
    renderLayout()

    await userEvent.click(screen.getByRole('button', { name: 'Abrir menú' }))
    expect(useUIStore.getState().mobileMenuOpen).toBe(true)

    await userEvent.click(screen.getByTestId('menu-backdrop'))
    expect(useUIStore.getState().mobileMenuOpen).toBe(false)
  })

  it('Escape cierra el menú abierto', async () => {
    mockScreen(false)
    renderLayout()

    await userEvent.click(screen.getByRole('button', { name: 'Abrir menú' }))
    await userEvent.keyboard('{Escape}')

    expect(useUIStore.getState().mobileMenuOpen).toBe(false)
  })

  it('en escritorio no hay fondo oscuro', () => {
    mockScreen(true)
    renderLayout()

    expect(screen.getByTestId('sidebar')).toHaveAttribute('data-desktop', 'true')
    expect(screen.queryByTestId('menu-backdrop')).toBeNull()
  })
})
