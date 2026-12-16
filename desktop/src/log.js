// log.js — Registro de la app de escritorio en logs\desktop.log
'use strict'

const fs = require('node:fs')
const path = require('node:path')

let file = null

function init(logsDir) {
  fs.mkdirSync(logsDir, { recursive: true })
  file = path.join(logsDir, 'desktop.log')
  // Rotación simple: si pasa de 5 MB se archiva como desktop.log.1
  try {
    if (fs.existsSync(file) && fs.statSync(file).size > 5 * 1024 * 1024) {
      fs.renameSync(file, file + '.1')
    }
  } catch { /* si no se puede rotar se sigue escribiendo en el mismo archivo */ }
}

function write(level, msg, err) {
  const line = `${new Date().toISOString()} [${level}] ${msg}${err ? ' :: ' + (err.stack || err.message || String(err)) : ''}\n`
  if (level === 'ERROR') process.stderr.write(line)
  else process.stdout.write(line)
  if (file) {
    try { fs.appendFileSync(file, line) } catch { /* el log nunca debe tumbar la app */ }
  }
}

module.exports = {
  init,
  info: (m) => write('INFO', m),
  warn: (m, e) => write('WARN', m, e),
  error: (m, e) => write('ERROR', m, e),
}
