// backup.js — Copias de seguridad: base de datos + imágenes subidas.
//
// Cada respaldo es una carpeta backups\AAAA-MM-DD_HHMMSS\ con:
//   base-de-datos.dump   (pg_dump formato custom, comprimido)
//   uploads\             (fotos de productos y avatares)
//   info.json            (versión, fecha, tamaño)
// Se crea uno automático al iniciar (si el último tiene más de 20 h) y otro
// al cerrar la app. Se conservan los últimos N (settings.keepBackups).
'use strict'

const fs = require('node:fs')
const path = require('node:path')
const log = require('./log')

const DUMP_NAME = 'base-de-datos.dump'

function stamp(d = new Date()) {
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}_${p(d.getHours())}${p(d.getMinutes())}${p(d.getSeconds())}`
}

function listBackups(backupsDir) {
  if (!fs.existsSync(backupsDir)) return []
  return fs.readdirSync(backupsDir, { withFileTypes: true })
    .filter(d => d.isDirectory() && fs.existsSync(path.join(backupsDir, d.name, DUMP_NAME)))
    .map(d => ({ name: d.name, dir: path.join(backupsDir, d.name), mtime: fs.statSync(path.join(backupsDir, d.name, DUMP_NAME)).mtimeMs }))
    .sort((a, b) => b.mtime - a.mtime)
}

async function createBackup({ pg, paths, label = 'manual', appVersion }) {
  const dir = path.join(paths.backups, `${stamp()}_${label}`)
  const tmpDir = dir + '.tmp'
  fs.mkdirSync(tmpDir, { recursive: true })
  try {
    const dumpFile = path.join(tmpDir, DUMP_NAME)
    await pg.dump(dumpFile)
    if (fs.existsSync(paths.uploads)) {
      fs.cpSync(paths.uploads, path.join(tmpDir, 'uploads'), { recursive: true })
    }
    fs.writeFileSync(path.join(tmpDir, 'info.json'), JSON.stringify({
      createdAt: new Date().toISOString(),
      label,
      appVersion,
      dumpBytes: fs.statSync(dumpFile).size,
    }, null, 2))
    // Solo cuando todo está escrito se publica con su nombre final: un
    // respaldo a medias (corte de luz) nunca aparece como válido.
    fs.renameSync(tmpDir, dir)
    log.info(`Respaldo creado: ${dir}`)
    return dir
  } catch (e) {
    fs.rmSync(tmpDir, { recursive: true, force: true })
    throw e
  }
}

function pruneBackups(backupsDir, keep) {
  const all = listBackups(backupsDir)
  for (const b of all.slice(Math.max(keep, 1))) {
    try {
      fs.rmSync(b.dir, { recursive: true, force: true })
      log.info(`Respaldo antiguo eliminado: ${b.name}`)
    } catch (e) {
      log.warn(`No se pudo eliminar el respaldo antiguo ${b.name}`, e)
    }
  }
  // Restos de respaldos interrumpidos
  for (const d of fs.readdirSync(backupsDir)) {
    if (d.endsWith('.tmp')) fs.rmSync(path.join(backupsDir, d), { recursive: true, force: true })
  }
}

function lastBackupAgeHours(backupsDir) {
  const [latest] = listBackups(backupsDir)
  return latest ? (Date.now() - latest.mtime) / 3600000 : Infinity
}

/**
 * Restaura un respaldo. `source` puede ser la carpeta de un respaldo o un
 * archivo .dump suelto (p. ej. el exportado desde Docker).
 */
async function restoreBackup({ pg, paths, source }) {
  const isDir = fs.statSync(source).isDirectory()
  const dumpFile = isDir ? path.join(source, DUMP_NAME) : source
  if (!fs.existsSync(dumpFile)) {
    throw new Error(`No se encontró ${DUMP_NAME} en la carpeta seleccionada`)
  }

  await pg.restore(dumpFile)

  const uploadsSrc = isDir ? path.join(source, 'uploads') : path.join(path.dirname(source), 'uploads')
  if (fs.existsSync(uploadsSrc)) {
    // Las imágenes actuales se conservan aparte por si se necesitan
    if (fs.existsSync(paths.uploads)) {
      fs.renameSync(paths.uploads, path.join(paths.appData, `uploads_antes_de_restaurar_${stamp()}`))
    }
    fs.cpSync(uploadsSrc, paths.uploads, { recursive: true })
  }
  log.info(`Respaldo restaurado desde ${source}`)
}

module.exports = { createBackup, restoreBackup, pruneBackups, listBackups, lastBackupAgeHours, DUMP_NAME }
