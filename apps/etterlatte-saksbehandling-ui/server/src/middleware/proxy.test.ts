import assert from 'node:assert/strict'
import { once } from 'node:events'
import { createServer, Server } from 'node:http'
import { test, TestContext } from 'node:test'
import express from 'express'
import { proxy } from './proxy'

const startServer = async (server: Server, context: TestContext): Promise<string> => {
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  context.after(
    () =>
      new Promise<void>((resolve, reject) => {
        server.closeAllConnections()
        server.close((error) => (error ? reject(error) : resolve()))
      })
  )
  const address = server.address()
  assert(address && typeof address !== 'string')
  return `http://127.0.0.1:${address.port}`
}

test('proxy velger behandling uten å endre sti, metode, body eller query-parametere', async (context) => {
  const backend = (navn: string) =>
    createServer(async (req, res) => {
      let body = ''
      for await (const chunk of req) {
        body += chunk
      }
      res.setHeader('Content-Type', 'application/json')
      res.end(
        JSON.stringify({
          backend: navn,
          url: req.url,
          method: req.method,
          body,
          authorization: req.headers.authorization,
        })
      )
    })
  const behandlingUrl = await startServer(backend('behandling'), context)

  const app = express()
  app.use((_req, res, next) => {
    res.locals.token = 'test-token'
    next()
  })
  app.use('/api/beregning', proxy(behandlingUrl))
  const proxyUrl = await startServer(createServer(app), context)

  for (const method of ['GET', 'POST', 'DELETE']) {
    const body = method === 'POST' ? JSON.stringify({ inntekter: [] }) : undefined
    const response = await fetch(`${proxyUrl}/api/beregning/avkorting/behandling-id/liste?aar=2026&fra=a%2Fb`, {
      method,
      headers: { 'Content-Type': 'application/json' },
      body,
    })

    assert.equal(response.status, 200)
    assert.deepEqual(await response.json(), {
      backend: 'behandling',
      url: '/api/beregning/avkorting/behandling-id/liste?aar=2026&fra=a%2Fb',
      method,
      body: body ?? '',
      authorization: 'Bearer test-token',
    })
  }
})
