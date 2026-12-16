import { IncomingMessage, ServerResponse } from 'node:http'
import { Duplex } from 'node:stream'
import test from 'node:test'
import assert from 'node:assert/strict'
import { createApp } from './app.js'
import { verify } from './verify.js'

const scan = {
  profile: '8ad9c45e-9197-443b-bce5-41727badf21e',
  label: 'Ingredients: whey, coconut, SALT.',
  restrictions: ['milk', 'nut', 'salt']
}

test('direct matches survive model failure and respect word boundaries', async () => {
  assert.deepEqual(await verify(scan, async () => { throw Error() }),
    { matches: ['salt'], complete: false, status: 'flagged' })
})

test('invalid or uncertain model output cannot clear a scan', async () => {
  for (const review of [null, { matches: ['soy'], uncertain: false }, { matches: [], uncertain: true }]) {
    const result = await verify({ ...scan, restrictions: ['milk'] }, async () => review)
    assert.equal(result.status, 'uncertain')
  }
})

test('a complete review can return no match', async () => {
  const result = await verify({ ...scan, restrictions: ['soy'] }, async () => ({ matches: [], uncertain: false }))
  assert.equal(result.status, 'no_match')
})

test('POST /scan validates input, combines both stages and saves flags', async () => {
  const writes = []
  const collection = { updateOne: (...args) => writes.push(args) }
  const app = createApp(collection, collection, async () => ({ matches: ['milk', 'salt'], uncertain: false }))
  // Exercise Express and its body parser without opening a network port.
  const post = body => new Promise((resolve, reject) => {
    const socket = new Duplex({ read() {}, write(chunk, encoding, done) { done() } })
    const req = new IncomingMessage(socket)
    const json = JSON.stringify(body)
    req.method = 'POST'
    req.url = '/scan'
    req.headers = { 'content-type': 'application/json', 'content-length': String(Buffer.byteLength(json)) }
    req.push(Buffer.from(json))
    req.push(null)
    const res = new ServerResponse(req)
    res.end = data => resolve({ status: res.statusCode, json: () => JSON.parse(data) })
    app(req, res, reject)
  })
  assert.equal((await post({ ...scan, restrictions: [] })).status, 400)
  assert.equal(writes.length, 0)
  assert.deepEqual(await (await post(scan)).json(), { matches: ['salt', 'milk'], complete: true, status: 'flagged' })
  assert.deepEqual(writes[0][0], { _id: scan.profile })
  assert.equal(writes[1][0].fingerprint.length, 64)
  assert.equal(writes[1][2].upsert, true)
})
