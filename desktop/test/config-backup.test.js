'use strict'
const { test } = require('node:test')
const assert = require('node:assert')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const { loadSettings, loadSecrets, DEFAULT_SETTINGS } = require('../src/config')
const backup = require('../src/backup')

const tmp = () => fs.mkdtempSync(path.join(os.tmpdir(), 'dlr-'))

// safeStorage falso: "cifra" invirtiendo el texto
const fakeSafe = {
  isEncryptionAvailable: () => true,
  encryptString: (s) => Buffer.from([...s].reverse().join('')),
  decryptString: (b) => [...b.toString()].reverse().join(''),
}

test('settings: crea el archivo con valores por defecto y respeta lo guardado', () => {
  const d = tmp(); const f = path.join(d, 'settings.json')
  assert.deepStrictEqual(loadSettings(f), DEFAULT_SETTINGS)
  fs.writeFileSync(f, JSON.stringify({ uiPort: 6000 }))
  const s = loadSettings(f)
  assert.strictEqual(s.uiPort, 6000)
  assert.strictEqual(s.pgPort, DEFAULT_SETTINGS.pgPort)
})

test('settings: un archivo dañado da un error claro (no se sobrescribe)', () => {
  const d = tmp(); const f = path.join(d, 'settings.json')
  fs.writeFileSync(f, '{roto')
  assert.throws(() => loadSettings(f), /dañado/)
  assert.strictEqual(fs.readFileSync(f, 'utf8'), '{roto')
})

test('secretos: se generan al azar, se guardan cifrados y se recuperan iguales', () => {
  const d = tmp(); const f = path.join(d, 'secrets.json')
  const first = loadSecrets(f, fakeSafe)
  assert.strictEqual(first.isNew, true)
  assert.ok(first.jwtSecret.length >= 48)
  const raw = fs.readFileSync(f, 'utf8')
  assert.ok(!raw.includes(first.jwtSecret), 'el secreto no debe quedar en claro')
  const again = loadSecrets(f, fakeSafe)
  assert.strictEqual(again.isNew, false)
  assert.strictEqual(again.jwtSecret, first.jwtSecret)
  assert.strictEqual(again.dbPassword, first.dbPassword)
  const other = loadSecrets(path.join(tmp(), 'secrets.json'), fakeSafe)
  assert.notStrictEqual(other.jwtSecret, first.jwtSecret)
})

test('respaldos: lista solo los completos y conserva los N más recientes', async () => {
  const d = tmp()
  const mk = (name, ageMin) => {
    fs.mkdirSync(path.join(d, name))
    const f = path.join(d, name, backup.DUMP_NAME)
    fs.writeFileSync(f, 'x')
    const t = new Date(Date.now() - ageMin * 60000)
    fs.utimesSync(f, t, t)
  }
  mk('a', 30); mk('b', 20); mk('c', 10)
  fs.mkdirSync(path.join(d, 'incompleto.tmp'))
  fs.mkdirSync(path.join(d, 'sin-dump'))
  assert.deepStrictEqual(backup.listBackups(d).map(b => b.name), ['c', 'b', 'a'])
  backup.pruneBackups(d, 2)
  assert.deepStrictEqual(backup.listBackups(d).map(b => b.name), ['c', 'b'])
  assert.ok(!fs.existsSync(path.join(d, 'incompleto.tmp')))
  assert.ok(backup.lastBackupAgeHours(d) < 1)
  assert.strictEqual(backup.lastBackupAgeHours(tmp()), Infinity)
})

test('respaldo: crea la carpeta completa y no deja restos si falla', async () => {
  const d = tmp()
  const paths = { backups: path.join(d, 'backups'), uploads: path.join(d, 'uploads') }
  fs.mkdirSync(paths.backups); fs.mkdirSync(paths.uploads)
  fs.writeFileSync(path.join(paths.uploads, 'foto.jpg'), 'img')
  const okPg = { dump: async (file) => fs.writeFileSync(file, 'DUMP') }
  const dir = await backup.createBackup({ pg: okPg, paths, label: 'test', appVersion: '1.0.0' })
  assert.strictEqual(fs.readFileSync(path.join(dir, backup.DUMP_NAME), 'utf8'), 'DUMP')
  assert.strictEqual(fs.readFileSync(path.join(dir, 'uploads', 'foto.jpg'), 'utf8'), 'img')

  const badPg = { dump: async () => { throw new Error('pg_dump falló') } }
  await assert.rejects(backup.createBackup({ pg: badPg, paths, label: 'malo' }), /pg_dump falló/)
  assert.strictEqual(backup.listBackups(paths.backups).length, 1)
  assert.ok(!fs.readdirSync(paths.backups).some(n => n.endsWith('.tmp')))
})
