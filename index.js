import { MongoClient } from 'mongodb'
import { createApp } from './app.js'
import { interpret } from './verify.js'

const client = new MongoClient(process.env.MONGODB_URI || 'mongodb://127.0.0.1:27017/purecart')
await client.connect()
const profiles = client.db().collection('profiles')
const blocked = client.db().collection('blockedProducts')
// MongoDB supplies a unique index on profiles._id.
await blocked.createIndex({ profile: 1, fingerprint: 1 }, { unique: true })

const app = createApp(profiles, blocked, interpret)
app.listen(3000, '127.0.0.1', () => console.log('PureCart listening on localhost:3000'))
