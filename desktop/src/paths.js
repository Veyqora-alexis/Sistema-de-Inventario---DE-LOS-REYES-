// paths.js — Dónde está cada cosa.
//
// Programa (solo lectura): carpeta de instalación → resources\{jre,pgsql,backend,frontend}
// Datos (lectura/escritura): %LOCALAPPDATA%\DeLosReyesERP  — NO se borran al
// desinstalar ni al actualizar, y no dependen de la carpeta de instalación.
'use strict'

const path = require('node:path')
const fs = require('node:fs')
const os = require('node:os')

function resourcesDir(app) {
  // Empaquetado: process.resourcesPath. Desarrollo (npm start): desktop\resources
  return app.isPackaged ? process.resourcesPath : path.join(__dirname, '..', 'resources')
}

function dataRoot() {
  const base = process.env.DLR_DESKTOP_DATA
    || process.env.LOCALAPPDATA
    || path.join(os.homedir(), 'AppData', 'Local')
  return process.env.DLR_DESKTOP_DATA ? base : path.join(base, 'DeLosReyesERP')
}

function buildPaths(app) {
  const res = resourcesDir(app)
  const data = dataRoot()
  const exe = process.platform === 'win32' ? '.exe' : ''
  return {
    resources: res,
    java: path.join(res, 'jre', 'bin', 'java' + exe),
    pgBin: path.join(res, 'pgsql', 'bin'),
    pgTool: (name) => path.join(res, 'pgsql', 'bin', name + exe),
    backendJar: path.join(res, 'backend', 'erp.jar'),
    frontend: path.join(res, 'frontend'),

    data,
    pgData: path.join(data, 'pgdata'),
    appData: path.join(data, 'data'),        // DLR_DATA_DIR del backend (uploads/)
    uploads: path.join(data, 'data', 'uploads'),
    logs: path.join(data, 'logs'),
    backups: path.join(data, 'backups'),
    config: path.join(data, 'config'),
    settingsFile: path.join(data, 'config', 'settings.json'),
    secretsFile: path.join(data, 'config', 'secrets.json'),
  }
}

function ensureDirs(p) {
  for (const dir of [p.data, p.appData, p.uploads, p.logs, p.backups, p.config]) {
    fs.mkdirSync(dir, { recursive: true })
  }
}

module.exports = { buildPaths, ensureDirs }
