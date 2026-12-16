// proc.js — Ejecutar programas sin shell (rutas con espacios seguras).
'use strict'

const { execFile } = require('node:child_process')

function run(file, args, { env, timeoutMs = 120000, cwd } = {}) {
  return new Promise((resolve, reject) => {
    execFile(file, args, {
      env: { ...process.env, ...env },
      cwd,
      timeout: timeoutMs,
      windowsHide: true,
      maxBuffer: 20 * 1024 * 1024,
    }, (error, stdout, stderr) => {
      if (error) {
        error.message = `${file} ${args.join(' ')}\n${stderr || stdout || error.message}`
        reject(error)
      } else {
        resolve({ stdout: String(stdout), stderr: String(stderr) })
      }
    })
  })
}

const sleep = (ms) => new Promise(r => setTimeout(r, ms))

module.exports = { run, sleep }
