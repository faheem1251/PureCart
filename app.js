import express from 'express'
import { createHash } from 'node:crypto'
import { parseScan, verify } from './verify.js'

export function createApp(profiles, blocked, interpret) {
  const app = express()
  app.use(express.json({ limit: '40kb' }))
  app.post('/scan', async (req, res) => {
    const scan = parseScan(req.body)
    if (!scan) return res.status(400).json({ error: 'Invalid scan' })
    const { profile, restrictions, label } = scan
    const result = await verify(scan, interpret)
    const updatedAt = new Date()
    await profiles.updateOne({ _id: profile }, { $set: { restrictions, updatedAt } }, { upsert: true })
    if (result.matches.length) {
      const fingerprint = createHash('sha256').update(label.toLowerCase().replace(/\s+/g, ' ')).digest('hex')
      await blocked.updateOne({ profile, fingerprint },
        { $set: { matches: result.matches, updatedAt } }, { upsert: true })
    }
    res.json(result)
  })
  app.use((err, req, res, next) => {
    res.status(err.status || 500).json({ error: 'Could not process scan' })
  })
  return app
}
