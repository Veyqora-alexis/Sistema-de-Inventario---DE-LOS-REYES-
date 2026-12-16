// config.js — Ajustes y secretos de la instalación.
//
// settings.json (editable): puertos y modo red local.
// secrets.json: contraseña de PostgreSQL y secreto JWT, GENERADOS al azar en
// el primer inicio. Se cifran con safeStorage (DPAPI de Windows: solo el
// usuario de Windows que instaló puede descifrarlos). Nunca hay secretos
// fijos en el código.
'use strict'

const fs = require('node:fs')
const crypto = require('node:crypto')

const DEFAULT_SETTINGS = {
  // Puertos locales. Cambiar solo si otro programa ya usa alguno.
  pgPort: 54329,
  backendPort: 18080,
  uiPort: 5180,
  // false: solo esta PC. true: otras PCs de la red pueden abrir
  // http://<IP-de-esta-PC>:5180 en su navegador (requiere permitir el puerto
  // en el Firewall de Windows).
  lanMode: false,
  // Copias de seguridad automáticas a conservar
  keepBackups: 30,
  // Memoria máxima del backend (MB)
  backendMaxMemoryMb: 768,
}

function loadSettings(file) {
  let saved = {}
  if (fs.existsSync(file)) {
    try {
      saved = JSON.parse(fs.readFileSync(file, 'utf8'))
    } catch (e) {
      throw new Error(`El archivo de configuración está dañado: ${file}\n${e.message}`)
    }
  }
  const settings = { ...DEFAULT_SETTINGS, ...saved }
  // Se reescribe para que aparezcan las claves nuevas con su valor por defecto
  fs.writeFileSync(file, JSON.stringify(settings, null, 2))
  return settings
}

function randomSecret(bytes) {
  return crypto.randomBytes(bytes).toString('base64url')
}

function loadSecrets(file, safeStorage) {
  const canEncrypt = safeStorage && safeStorage.isEncryptionAvailable()

  if (fs.existsSync(file)) {
    const stored = JSON.parse(fs.readFileSync(file, 'utf8'))
    const read = (v) => stored.encrypted
      ? safeStorage.decryptString(Buffer.from(v, 'base64'))
      : v
    return { dbPassword: read(stored.dbPassword), jwtSecret: read(stored.jwtSecret), isNew: false }
  }

  const secrets = { dbPassword: randomSecret(24), jwtSecret: randomSecret(48) }
  const write = (v) => canEncrypt ? safeStorage.encryptString(v).toString('base64') : v
  fs.writeFileSync(file, JSON.stringify({
    encrypted: !!canEncrypt,
    createdAt: new Date().toISOString(),
    dbPassword: write(secrets.dbPassword),
    jwtSecret: write(secrets.jwtSecret),
  }, null, 2))
  return { ...secrets, isNew: true }
}

module.exports = { loadSettings, loadSecrets, DEFAULT_SETTINGS }
