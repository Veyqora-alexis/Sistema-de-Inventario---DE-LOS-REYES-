// backend.js — Inicia y detiene el backend Spring Boot con el JRE incluido.
'use strict'

const fs = require('node:fs')
const path = require('node:path')
const http = require('node:http')
const { spawn } = require('node:child_process')
const { sleep } = require('./proc')
const log = require('./log')

class Backend {
  constructor(paths, settings, secrets, pg) {
    this.p = paths
    this.settings = settings
    this.secrets = secrets
    this.pg = pg
    this.child = null
    this.expectedExit = false
    this.onUnexpectedExit = null
  }

  get port() { return this.settings.backendPort }

  start() {
    const uiOrigins = [`http://127.0.0.1:${this.settings.uiPort}`, `http://localhost:${this.settings.uiPort}`]
    if (this.settings.lanMode) uiOrigins.push(`http://*:${this.settings.uiPort}`)

    const env = {
      ...process.env,
      APP_PROFILE: 'desktop',
      DB_URL: this.pg.jdbcUrl,
      DB_USERNAME: 'postgres',
      DB_PASSWORD: this.secrets.dbPassword,
      JWT_SECRET: this.secrets.jwtSecret,
      DLR_DATA_DIR: this.p.appData,
      LOG_PATH: path.join(this.p.logs, 'backend.log'),
      FRONTEND_URL: `http://127.0.0.1:${this.settings.uiPort}`,
      CORS_ORIGINS: uiOrigins.join(','),
      SWAGGER_ENABLED: 'false',
    }

    const args = [
      '-Xms128m', `-Xmx${this.settings.backendMaxMemoryMb}m`,
      '-Dfile.encoding=UTF-8', '-Duser.timezone=America/Lima',
      '-jar', this.p.backendJar,
      `--server.port=${this.port}`,
      // El backend SOLO escucha en esta PC; la red local (si se activa)
      // entra por el servidor de la interfaz, que reenvía /api.
      '--server.address=127.0.0.1',
    ]

    const out = fs.openSync(path.join(this.p.logs, 'backend-console.log'), 'a')
    log.info(`Iniciando backend en 127.0.0.1:${this.port}`)
    this.expectedExit = false
    this.child = spawn(this.p.java, args, {
      cwd: this.p.appData,
      env,
      windowsHide: true,
      stdio: ['ignore', out, out],
    })
    this.child.on('exit', (code, signal) => {
      log.info(`Backend terminó (code=${code} signal=${signal})`)
      this.child = null
      if (!this.expectedExit && this.onUnexpectedExit) this.onUnexpectedExit(code)
    })
  }

  health() {
    return new Promise((resolve) => {
      const req = http.get({ host: '127.0.0.1', port: this.port, path: '/api/v1/actuator/health', timeout: 3000 }, (res) => {
        let body = ''
        res.on('data', c => { body += c })
        res.on('end', () => resolve(res.statusCode === 200 && body.includes('UP')))
      })
      req.on('error', () => resolve(false))
      req.on('timeout', () => { req.destroy(); resolve(false) })
    })
  }

  async waitReady(timeoutMs = 180000) {
    const end = Date.now() + timeoutMs
    while (Date.now() < end) {
      if (!this.child) {
        throw new Error('El backend se cerró al iniciar. Revise logs\\backend.log y logs\\backend-console.log')
      }
      if (await this.health()) return
      await sleep(1500)
    }
    throw new Error('El backend no respondió a tiempo. Revise logs\\backend.log')
  }

  async stop() {
    if (!this.child) return
    log.info('Deteniendo backend')
    this.expectedExit = true
    const child = this.child
    const exited = new Promise(resolve => child.once('exit', resolve))
    // En Windows kill() termina el proceso. Los datos están a salvo: cada
    // operación es una transacción de PostgreSQL (se confirma completa o no
    // se aplica).
    child.kill()
    await Promise.race([exited, sleep(15000)])
  }
}

module.exports = { Backend }
