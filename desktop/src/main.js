// main.js — Proceso principal de la app de escritorio De los Reyes ERP.
//
// Orden de arranque:  PostgreSQL → respaldo automático → backend → interfaz
// Orden de cierre:    interfaz → backend → respaldo de cierre → PostgreSQL
'use strict'

const { app, BrowserWindow, Menu, dialog, shell, safeStorage } = require('electron')
const path = require('node:path')
const fs = require('node:fs')
const net = require('node:net')

const log = require('./log')
const { buildPaths, ensureDirs } = require('./paths')
const { loadSettings, loadSecrets } = require('./config')
const { Postgres } = require('./postgres')
const { Backend } = require('./backend')
const { createUiServer } = require('./server')
const backup = require('./backup')

let paths, settings, pg, backend, uiServer
let mainWindow = null
let splash = null
let quitting = false
let busy = false

// Una sola instancia: abrir el acceso directo otra vez enfoca la ventana
if (!app.requestSingleInstanceLock()) {
  app.quit()
} else {
  app.on('second-instance', () => {
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore()
      mainWindow.focus()
    }
  })
  app.whenReady().then(startup)
}

function setStatus(text) {
  log.info(text)
  if (splash && !splash.isDestroyed()) {
    splash.webContents.executeJavaScript(`document.getElementById('status').textContent = ${JSON.stringify(text)}`)
      .catch(() => {})
  }
}

function showSplash() {
  splash = new BrowserWindow({
    width: 420, height: 240, frame: false, resizable: false, show: true,
    backgroundColor: '#0f1115', alwaysOnTop: false,
    webPreferences: { contextIsolation: true, sandbox: true, nodeIntegration: false },
  })
  splash.loadFile(path.join(__dirname, 'splash.html'))
}

function portFree(port, host) {
  return new Promise((resolve) => {
    const srv = net.createServer()
    srv.once('error', () => resolve(false))
    srv.once('listening', () => srv.close(() => resolve(true)))
    srv.listen(port, host)
  })
}

function checkResources() {
  const missing = [
    [paths.java, 'Java (resources\\jre)'],
    [paths.pgTool('pg_ctl'), 'PostgreSQL (resources\\pgsql)'],
    [paths.backendJar, 'backend (resources\\backend\\erp.jar)'],
    [path.join(paths.frontend, 'index.html'), 'interfaz (resources\\frontend)'],
  ].filter(([file]) => !fs.existsSync(file)).map(([, name]) => name)
  if (missing.length) {
    throw new Error('La instalación está incompleta. Falta: ' + missing.join(', ')
      + '\nReinstale la aplicación.')
  }
}

async function startup() {
  paths = buildPaths(app)
  ensureDirs(paths)
  log.init(paths.logs)
  log.info(`==== De los Reyes ERP ${app.getVersion()} — inicio ====`)
  showSplash()

  try {
    checkResources()
    settings = loadSettings(paths.settingsFile)
    const secrets = loadSecrets(paths.secretsFile, safeStorage)

    const uiHost = settings.lanMode ? '0.0.0.0' : '127.0.0.1'
    if (!(await portFree(settings.backendPort, '127.0.0.1')) || !(await portFree(settings.uiPort, uiHost))) {
      throw new Error(`Los puertos ${settings.backendPort} o ${settings.uiPort} están ocupados por otro programa `
        + '(¿la app ya está abierta en otra sesión de Windows?). '
        + `Puede cambiarlos en ${paths.settingsFile}`)
    }

    setStatus('Iniciando base de datos…')
    pg = new Postgres(paths, settings, secrets.dbPassword)
    await pg.start()

    if (backup.lastBackupAgeHours(paths.backups) > 20) {
      setStatus('Creando copia de seguridad automática…')
      try {
        await backup.createBackup({ pg, paths, label: 'auto', appVersion: app.getVersion() })
        backup.pruneBackups(paths.backups, settings.keepBackups)
      } catch (e) {
        // Un respaldo fallido NO impide trabajar, pero se avisa.
        log.error('Falló el respaldo automático', e)
        dialog.showErrorBox('Copia de seguridad', 'No se pudo crear la copia de seguridad automática.\n'
          + 'Puede seguir trabajando; revise logs\\desktop.log.\n\n' + e.message)
      }
    }

    setStatus('Iniciando servidor del sistema…')
    backend = new Backend(paths, settings, secrets, pg)
    backend.onUnexpectedExit = onBackendCrash
    backend.start()
    await backend.waitReady()

    setStatus('Abriendo…')
    uiServer = await createUiServer({
      frontendDir: paths.frontend, backendPort: settings.backendPort, host: uiHost, port: settings.uiPort,
    })

    createMainWindow()
  } catch (e) {
    log.error('Error al iniciar', e)
    dialog.showErrorBox('De los Reyes ERP — no se pudo iniciar',
      `${e.message}\n\nRegistros: ${paths ? paths.logs : ''}`)
    await shutdown()
    app.exit(1)
  }
}

function createMainWindow() {
  const appUrl = `http://127.0.0.1:${settings.uiPort}`
  mainWindow = new BrowserWindow({
    width: 1440, height: 900, minWidth: 1100, minHeight: 680,
    show: false, backgroundColor: '#0f1115',
    title: 'De los Reyes ERP',
    icon: path.join(__dirname, '..', 'build', 'icon.png'),
    webPreferences: { contextIsolation: true, sandbox: true, nodeIntegration: false, spellcheck: false },
  })
  Menu.setApplicationMenu(buildMenu())

  // Solo se navega dentro de la app. Los PDF (blob:) se abren en una ventana
  // propia con el visor integrado; cualquier enlace externo se bloquea
  // (la app no depende de Internet).
  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (url.startsWith('blob:') || url.startsWith(appUrl)) {
      return { action: 'allow', overrideBrowserWindowOptions: { autoHideMenuBar: true, width: 1000, height: 800 } }
    }
    log.warn(`Apertura externa bloqueada: ${url}`)
    return { action: 'deny' }
  })
  mainWindow.webContents.on('will-navigate', (event, url) => {
    if (!url.startsWith(appUrl)) {
      event.preventDefault()
      log.warn(`Navegación externa bloqueada: ${url}`)
    }
  })

  mainWindow.once('ready-to-show', () => {
    mainWindow.maximize()
    mainWindow.show()
    if (splash && !splash.isDestroyed()) splash.close()
  })
  mainWindow.on('close', (event) => {
    if (!quitting) {
      event.preventDefault()
      requestQuit()
    }
  })
  mainWindow.loadURL(appUrl)
}

function buildMenu() {
  return Menu.buildFromTemplate([
    {
      label: 'Archivo',
      submenu: [
        { label: 'Crear copia de seguridad ahora', click: manualBackup },
        { label: 'Restaurar copia de seguridad…', click: restoreFromDialog },
        { type: 'separator' },
        { label: 'Abrir carpeta de copias de seguridad', click: () => shell.openPath(paths.backups) },
        { label: 'Abrir carpeta de datos', click: () => shell.openPath(paths.data) },
        { type: 'separator' },
        { label: 'Salir', accelerator: 'Alt+F4', click: requestQuit },
      ],
    },
    {
      label: 'Ver',
      submenu: [
        { role: 'reload', label: 'Recargar' },
        { role: 'resetZoom', label: 'Tamaño normal' },
        { role: 'zoomIn', label: 'Acercar' },
        { role: 'zoomOut', label: 'Alejar' },
        { type: 'separator' },
        { role: 'togglefullscreen', label: 'Pantalla completa' },
      ],
    },
    {
      label: 'Ayuda',
      submenu: [
        { label: 'Abrir registros (logs)', click: () => shell.openPath(paths.logs) },
        { label: 'Herramientas de desarrollo', accelerator: 'Ctrl+Shift+I', click: () => mainWindow?.webContents.toggleDevTools() },
        { type: 'separator' },
        {
          label: 'Acerca de',
          click: () => dialog.showMessageBox(mainWindow, {
            type: 'info', title: 'De los Reyes ERP',
            message: `De los Reyes ERP ${app.getVersion()}`,
            detail: `Accesorios, repuestos y servicio técnico automotriz.\n\nDatos: ${paths.data}\n`
              + `Modo red local: ${settings.lanMode ? 'activado (puerto ' + settings.uiPort + ')' : 'desactivado'}`,
          }),
        },
      ],
    },
  ])
}

async function manualBackup() {
  if (busy) return
  busy = true
  try {
    const dir = await backup.createBackup({ pg, paths, label: 'manual', appVersion: app.getVersion() })
    backup.pruneBackups(paths.backups, Math.max(settings.keepBackups, 1))
    const { response } = await dialog.showMessageBox(mainWindow, {
      type: 'info', title: 'Copia de seguridad', buttons: ['Aceptar', 'Abrir carpeta'],
      message: 'Copia de seguridad creada correctamente.',
      detail: `${dir}\n\nRecomendación: copie esta carpeta periódicamente a un USB o disco externo.`,
    })
    if (response === 1) shell.showItemInFolder(dir)
  } catch (e) {
    log.error('Respaldo manual fallido', e)
    dialog.showErrorBox('Copia de seguridad', 'No se pudo crear la copia de seguridad.\n\n' + e.message)
  } finally {
    busy = false
  }
}

async function restoreFromDialog() {
  if (busy) return
  const { canceled, filePaths } = await dialog.showOpenDialog(mainWindow, {
    title: 'Seleccione el archivo base-de-datos.dump de la copia a restaurar',
    defaultPath: paths.backups,
    properties: ['openFile'],
    filters: [{ name: 'Copia de seguridad', extensions: ['dump'] }],
  })
  if (canceled || !filePaths.length) return
  const file = filePaths[0]
  const source = path.basename(file) === backup.DUMP_NAME ? path.dirname(file) : file

  const { response } = await dialog.showMessageBox(mainWindow, {
    type: 'warning', buttons: ['Cancelar', 'Restaurar'], defaultId: 0, cancelId: 0,
    title: 'Restaurar copia de seguridad',
    message: 'Se reemplazarán TODOS los datos actuales por los de la copia seleccionada.',
    detail: `Copia: ${source}\n\nAntes de restaurar se guardará automáticamente una copia de los datos actuales.`,
  })
  if (response !== 1) return

  busy = true
  try {
    const safety = await backup.createBackup({ pg, paths, label: 'antes-de-restaurar', appVersion: app.getVersion() })
    await backend.stop()
    await backup.restoreBackup({ pg, paths, source })
    backend.start()
    await backend.waitReady()
    mainWindow.webContents.reload()
    dialog.showMessageBox(mainWindow, {
      type: 'info', title: 'Restauración completa',
      message: 'Los datos se restauraron correctamente. Inicie sesión nuevamente.',
      detail: `Copia de los datos anteriores: ${safety}`,
    })
  } catch (e) {
    log.error('Restauración fallida', e)
    dialog.showErrorBox('Restaurar copia de seguridad',
      'No se pudo restaurar la copia.\n\n' + e.message
      + '\n\nLos datos anteriores están guardados en la carpeta de copias ("antes-de-restaurar").')
    if (!backend.child) {
      try { backend.start(); await backend.waitReady() } catch (err) { log.error('No se pudo reiniciar el backend', err) }
    }
  } finally {
    busy = false
  }
}

async function onBackendCrash(code) {
  if (quitting) return
  log.error(`El backend se detuvo inesperadamente (code=${code}); reiniciando`)
  try {
    backend.start()
    await backend.waitReady()
    mainWindow?.webContents.reload()
  } catch (e) {
    dialog.showErrorBox('De los Reyes ERP', 'El servidor del sistema se detuvo y no pudo reiniciarse.\n'
      + 'Cierre y vuelva a abrir la aplicación.\n\n' + e.message)
  }
}

async function requestQuit() {
  if (quitting) return
  if (busy) {
    dialog.showMessageBox(mainWindow, { type: 'info', message: 'Espere a que termine la copia de seguridad o restauración en curso.' })
    return
  }
  quitting = true
  if (mainWindow && !mainWindow.isDestroyed()) mainWindow.hide()
  await shutdown({ backupOnExit: true })
  app.exit(0)
}

async function shutdown({ backupOnExit = false } = {}) {
  try {
    if (uiServer) await new Promise(r => uiServer.close(() => r()))
  } catch (e) { log.warn('Error cerrando la interfaz', e) }
  try {
    if (backend) await backend.stop()
  } catch (e) { log.warn('Error deteniendo el backend', e) }
  if (backupOnExit && pg) {
    try {
      await backup.createBackup({ pg, paths, label: 'cierre', appVersion: app.getVersion() })
      backup.pruneBackups(paths.backups, settings.keepBackups)
    } catch (e) { log.error('Falló el respaldo de cierre', e) }
  }
  try {
    if (pg) await pg.stop()
  } catch (e) { log.warn('Error deteniendo PostgreSQL', e) }
  log.info('==== cierre completo ====')
}

// Apagado de Windows / cierre de sesión: se intenta cerrar ordenadamente
app.on('before-quit', (event) => {
  if (!quitting) {
    event.preventDefault()
    requestQuit()
  }
})
app.on('window-all-closed', () => { /* el cierre lo controla requestQuit */ })
