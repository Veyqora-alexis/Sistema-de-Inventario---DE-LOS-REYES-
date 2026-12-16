// postgres.js — PostgreSQL 16 local (sin Docker, sin servicio de Windows).
//
// - La primera vez crea el clúster en %LOCALAPPDATA%\DeLosReyesERP\pgdata con
//   una contraseña aleatoria (autenticación scram-sha-256).
// - Escucha SOLO en 127.0.0.1 y en un puerto propio (54329) para no chocar
//   con otro PostgreSQL instalado.
// - Se inicia al abrir la app y se detiene al cerrarla (pg_ctl -m fast:
//   cierra conexiones y guarda todo en disco). Si Windows se apaga de golpe,
//   PostgreSQL se recupera solo en el siguiente inicio (WAL).
'use strict'

const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const crypto = require('node:crypto')
const { run, sleep } = require('./proc')
const log = require('./log')

const DB_NAME = 'delosreyes_erp'
const DB_USER = 'postgres'

class Postgres {
  constructor(paths, settings, password) {
    this.p = paths
    this.port = settings.pgPort
    this.password = password
    this.env = { PGPASSWORD: password, PGHOST: '127.0.0.1', PGPORT: String(this.port), PGUSER: DB_USER }
  }

  get jdbcUrl() {
    return `jdbc:postgresql://127.0.0.1:${this.port}/${DB_NAME}`
  }

  isInitialized() {
    return fs.existsSync(path.join(this.p.pgData, 'PG_VERSION'))
  }

  async initCluster() {
    log.info('Creando la base de datos local por primera vez...')
    // Nunca se borra una carpeta con contenido: si pgdata existe sin ser un
    // clúster válido, se detiene y se avisa (puede ser un respaldo manual).
    if (fs.existsSync(this.p.pgData) && fs.readdirSync(this.p.pgData).length > 0) {
      throw new Error(`La carpeta de datos ${this.p.pgData} no está vacía pero no es una base de datos válida. `
        + 'Muévala a otro lugar (no la borre si contiene información) y vuelva a abrir la app.')
    }
    // La contraseña va en un archivo temporal (no en la línea de comandos)
    const pwFile = path.join(os.tmpdir(), `dlr-pw-${crypto.randomBytes(6).toString('hex')}.txt`)
    fs.writeFileSync(pwFile, this.password, { mode: 0o600 })
    const base = ['-D', this.p.pgData, '-U', DB_USER, '--pwfile', pwFile, '--auth=scram-sha-256', '-E', 'UTF8']
    try {
      try {
        // ICU es-PE: orden y mayúsculas/minúsculas correctos con tildes y ñ
        await run(this.p.pgTool('initdb'), [...base, '--locale-provider=icu', '--icu-locale=es-PE', '--locale=C'],
          { timeoutMs: 180000 })
      } catch (e) {
        log.warn('initdb con ICU falló; se usa la configuración regional estándar', e)
        fs.rmSync(this.p.pgData, { recursive: true, force: true })
        await run(this.p.pgTool('initdb'), [...base, '--no-locale'], { timeoutMs: 180000 })
      }
    } finally {
      fs.rmSync(pwFile, { force: true })
    }
  }

  async status() {
    try {
      await run(this.p.pgTool('pg_ctl'), ['status', '-D', this.p.pgData], { timeoutMs: 15000 })
      return true
    } catch {
      return false
    }
  }

  async start() {
    if (!this.isInitialized()) {
      await this.initCluster()
    }
    if (await this.status()) {
      log.info('PostgreSQL ya estaba en ejecución (se reutiliza)')
    } else {
      log.info(`Iniciando PostgreSQL en 127.0.0.1:${this.port}`)
      await run(this.p.pgTool('pg_ctl'), [
        'start', '-D', this.p.pgData, '-w', '-t', '90',
        '-l', path.join(this.p.logs, 'postgresql.log'),
        '-o', `-p ${this.port} -c listen_addresses=127.0.0.1`,
      ], { timeoutMs: 120000 })
    }
    await this.waitReady()
    await this.ensureDatabase()
  }

  async waitReady(timeoutMs = 60000) {
    const end = Date.now() + timeoutMs
    while (Date.now() < end) {
      try {
        await run(this.p.pgTool('pg_isready'), ['-h', '127.0.0.1', '-p', String(this.port), '-d', 'postgres'],
          { timeoutMs: 10000 })
        return
      } catch {
        await sleep(1000)
      }
    }
    throw new Error('PostgreSQL no respondió a tiempo. Revise logs\\postgresql.log')
  }

  async ensureDatabase() {
    const { stdout } = await run(this.p.pgTool('psql'),
      ['-d', 'postgres', '-tAc', `SELECT 1 FROM pg_database WHERE datname = '${DB_NAME}'`],
      { env: this.env, timeoutMs: 30000 })
    if (stdout.trim() !== '1') {
      log.info(`Creando la base de datos ${DB_NAME}`)
      await run(this.p.pgTool('createdb'), ['-T', 'template0', '-E', 'UTF8', DB_NAME],
        { env: this.env, timeoutMs: 60000 })
    }
  }

  async stop() {
    if (!this.isInitialized() || !(await this.status())) return
    log.info('Deteniendo PostgreSQL')
    try {
      await run(this.p.pgTool('pg_ctl'), ['stop', '-D', this.p.pgData, '-m', 'fast', '-w', '-t', '60'],
        { timeoutMs: 90000 })
    } catch (e) {
      log.error('No se pudo detener PostgreSQL de forma ordenada', e)
    }
  }

  // ── Respaldo / restauración ──────────────────────────────
  async dump(file) {
    await run(this.p.pgTool('pg_dump'), ['-d', DB_NAME, '-Fc', '-Z', '6', '-f', file],
      { env: this.env, timeoutMs: 600000 })
  }

  async restore(file) {
    // Se recrea la base vacía y se carga el respaldo completo. El llamador
    // detiene el backend antes y crea un respaldo de seguridad.
    await run(this.p.pgTool('psql'), ['-d', 'postgres', '-v', 'ON_ERROR_STOP=1', '-c',
      `SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '${DB_NAME}' AND pid <> pg_backend_pid()`],
      { env: this.env, timeoutMs: 30000 })
    await run(this.p.pgTool('dropdb'), ['--if-exists', DB_NAME], { env: this.env, timeoutMs: 120000 })
    await run(this.p.pgTool('createdb'), ['-T', 'template0', '-E', 'UTF8', DB_NAME], { env: this.env, timeoutMs: 60000 })
    await run(this.p.pgTool('pg_restore'), ['-d', DB_NAME, '--no-owner', '--no-privileges', '--exit-on-error', '-1', file],
      { env: this.env, timeoutMs: 1800000 })
  }
}

module.exports = { Postgres, DB_NAME, DB_USER }
