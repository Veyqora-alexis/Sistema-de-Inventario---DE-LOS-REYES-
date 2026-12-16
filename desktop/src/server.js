// server.js — Sirve la interfaz (build de Vite) y reenvía /api al backend.
//
// Hace en producción lo mismo que el proxy de Vite en desarrollo: el
// frontend usa la ruta relativa /api/v1, así que la interfaz y la API quedan
// en el MISMO origen (http://127.0.0.1:5180). Con eso funcionan la cookie
// HttpOnly del refresh token, las rutas del navegador (BrowserRouter) y no
// hace falta CORS.
'use strict'

const http = require('node:http')
const fs = require('node:fs')
const path = require('node:path')
const log = require('./log')

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.svg': 'image/svg+xml',
  '.ico': 'image/x-icon',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.ttf': 'font/ttf',
  '.map': 'application/json',
  '.txt': 'text/plain; charset=utf-8',
}

const SECURITY_HEADERS = {
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'SAMEORIGIN',
  'Referrer-Policy': 'same-origin',
}

function createUiServer({ frontendDir, backendPort, host, port }) {
  const root = path.resolve(frontendDir)
  const indexFile = path.join(root, 'index.html')

  const server = http.createServer((req, res) => {
    if (req.url.startsWith('/api/')) {
      return proxy(req, res, backendPort)
    }
    return serveStatic(req, res, root, indexFile)
  })

  return new Promise((resolve, reject) => {
    server.once('error', reject)
    server.listen(port, host, () => {
      log.info(`Interfaz disponible en http://${host}:${port}`)
      resolve(server)
    })
  })
}

function proxy(req, res, backendPort) {
  const upstream = http.request({
    host: '127.0.0.1',
    port: backendPort,
    method: req.method,
    path: req.url,
    headers: {
      ...req.headers,
      host: `127.0.0.1:${backendPort}`,
      'x-forwarded-for': req.socket.remoteAddress || '',
    },
  }, (up) => {
    res.writeHead(up.statusCode || 502, up.headers)
    up.pipe(res)
  })
  upstream.on('error', () => {
    if (!res.headersSent) {
      res.writeHead(503, { 'Content-Type': 'application/json; charset=utf-8' })
    }
    res.end(JSON.stringify({ success: false, message: 'El servidor del sistema no está disponible. Espere unos segundos o reinicie la aplicación.' }))
  })
  req.pipe(upstream)
}

function serveStatic(req, res, root, indexFile) {
  let urlPath
  try {
    urlPath = decodeURIComponent(new URL(req.url, 'http://x').pathname)
  } catch {
    res.writeHead(400); return res.end()
  }
  // Evita salir de la carpeta del frontend (../)
  const filePath = path.resolve(root, '.' + urlPath)
  if (!filePath.startsWith(root)) {
    res.writeHead(403); return res.end()
  }

  fs.stat(filePath, (err, stat) => {
    // Rutas de la SPA (/dashboard, /sales/new, ...) → index.html
    const target = !err && stat.isFile() ? filePath : indexFile
    const ext = path.extname(target).toLowerCase()
    const isAsset = target !== indexFile && urlPath.startsWith('/assets/')
    res.writeHead(200, {
      ...SECURITY_HEADERS,
      'Content-Type': MIME[ext] || 'application/octet-stream',
      // Los assets de Vite llevan hash en el nombre: se pueden cachear
      'Cache-Control': isAsset ? 'public, max-age=31536000, immutable' : 'no-cache',
    })
    fs.createReadStream(target).on('error', () => res.end()).pipe(res)
  })
}

module.exports = { createUiServer }
