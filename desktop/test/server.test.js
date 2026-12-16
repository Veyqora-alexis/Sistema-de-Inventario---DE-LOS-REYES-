// Pruebas del servidor de la interfaz: archivos estáticos, rutas de la SPA,
// protección contra ../ y reenvío de /api (incluida la cookie del refresh).
'use strict'
const { test, before, after } = require('node:test')
const assert = require('node:assert')
const http = require('node:http')
const fs = require('node:fs')
const os = require('node:os')
const path = require('node:path')
const { createUiServer } = require('../src/server')

let dir, ui, fakeBackend, uiPort, backendPort

function get(port, urlPath, opts = {}) {
  return new Promise((resolve, reject) => {
    const req = http.request({ host: '127.0.0.1', port, path: urlPath, method: opts.method || 'GET', headers: opts.headers }, (res) => {
      let body = ''
      res.on('data', c => { body += c })
      res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, body }))
    })
    req.on('error', reject)
    if (opts.body) req.write(opts.body)
    req.end()
  })
}

before(async () => {
  dir = fs.mkdtempSync(path.join(os.tmpdir(), 'dlr-ui-'))
  fs.writeFileSync(path.join(dir, 'index.html'), '<html>SPA</html>')
  fs.mkdirSync(path.join(dir, 'assets'))
  fs.writeFileSync(path.join(dir, 'assets', 'app-123.js'), 'console.log(1)')
  fs.writeFileSync(path.join(os.tmpdir(), 'secreto-fuera.txt'), 'NO')

  fakeBackend = http.createServer((req, res) => {
    let body = ''
    req.on('data', c => { body += c })
    req.on('end', () => {
      res.writeHead(200, { 'Content-Type': 'application/json', 'Set-Cookie': 'dlr_refresh=abc; HttpOnly; Path=/api/v1/auth' })
      res.end(JSON.stringify({ method: req.method, url: req.url, cookie: req.headers.cookie || null, body }))
    })
  })
  await new Promise(r => fakeBackend.listen(0, '127.0.0.1', r))
  backendPort = fakeBackend.address().port

  ui = await createUiServer({ frontendDir: dir, backendPort, host: '127.0.0.1', port: 0 })
  uiPort = ui.address().port
})

after(() => { ui.close(); fakeBackend.close(); fs.rmSync(dir, { recursive: true, force: true }) })

test('sirve index.html en la raíz', async () => {
  const r = await get(uiPort, '/')
  assert.strictEqual(r.status, 200)
  assert.match(r.body, /SPA/)
  assert.match(r.headers['content-type'], /text\/html/)
})

test('las rutas de la SPA devuelven index.html (BrowserRouter)', async () => {
  const r = await get(uiPort, '/sales/new')
  assert.strictEqual(r.status, 200)
  assert.match(r.body, /SPA/)
})

test('sirve assets con su tipo y caché larga', async () => {
  const r = await get(uiPort, '/assets/app-123.js')
  assert.strictEqual(r.body, 'console.log(1)')
  assert.match(r.headers['content-type'], /javascript/)
  assert.match(r.headers['cache-control'], /immutable/)
})

test('no permite salir de la carpeta del frontend', async () => {
  const r = await get(uiPort, '/..%2f..%2fsecreto-fuera.txt')
  assert.notStrictEqual(r.body, 'NO')
})

test('reenvía /api al backend con método, cuerpo y cookie, y devuelve Set-Cookie', async () => {
  const r = await get(uiPort, '/api/v1/auth/refresh', {
    method: 'POST', headers: { Cookie: 'dlr_refresh=xyz', 'Content-Type': 'application/json' }, body: '{"a":1}',
  })
  const data = JSON.parse(r.body)
  assert.strictEqual(data.method, 'POST')
  assert.strictEqual(data.url, '/api/v1/auth/refresh')
  assert.strictEqual(data.cookie, 'dlr_refresh=xyz')
  assert.strictEqual(data.body, '{"a":1}')
  assert.match(String(r.headers['set-cookie']), /dlr_refresh=abc/)
})

test('si el backend no responde devuelve 503 con mensaje', async () => {
  const dead = await createUiServer({ frontendDir: dir, backendPort: 1, host: '127.0.0.1', port: 0 })
  const r = await get(dead.address().port, '/api/v1/products')
  dead.close()
  assert.strictEqual(r.status, 503)
  assert.match(r.body, /no está disponible/)
})
