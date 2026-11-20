#!/usr/bin/env node
// Sends a sample GitHub webhook to the local MergeMate backend, signed like GitHub does.
//
// Usage (backend running in fake mode):
//   node scripts/send-webhook.mjs clean-small-change
//   node scripts/send-webhook.mjs clean-small-change --bad-signature
//   node scripts/send-webhook.mjs failing-test            (a failed GitHub Actions build)
//   node scripts/send-webhook.mjs path/to/payload.json --event workflow_run
//
// It logs in as the demo user, finds (or adds) the repository named in the payload,
// signs the payload with that repository's webhook secret and posts it.

import { createHmac } from 'node:crypto'
import { existsSync, readFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const API = process.env.API_URL || 'http://localhost:8080'
const SAMPLES = join(dirname(fileURLToPath(import.meta.url)), '../backend/src/main/resources/sample-data')

const args = process.argv.slice(2)
if (!args[0]) {
  console.log('Usage: node scripts/send-webhook.mjs <fixture-name | payload.json> [--event <name>] [--bad-signature]')
  process.exit(1)
}
const arg = (name) => (args.includes(name) ? args[args.indexOf(name) + 1] : undefined)

// a payload file, a PR fixture (sample-data/prs/<name>) or a failed build (sample-data/build-logs/<name>)
const file = [args[0], join(SAMPLES, 'prs', args[0], 'webhook.json'), join(SAMPLES, 'build-logs', args[0], 'webhook.json')]
  .find((f) => existsSync(f) && f.endsWith('.json'))
if (!file) {
  console.log(`No sample named "${args[0]}"`)
  process.exit(1)
}
const body = readFileSync(file)
const payload = JSON.parse(body)
const event = arg('--event') || (payload.workflow_run ? 'workflow_run' : 'pull_request')
const fullName = payload.repository.full_name

async function call(method, path, token, data) {
  const res = await fetch(API + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }) },
    body: data && JSON.stringify(data),
  })
  const text = await res.text()
  if (!res.ok) throw new Error(`${method} ${path} -> ${res.status} ${text}`)
  return text ? JSON.parse(text) : null
}

const { token } = await call('POST', '/api/auth/demo-login')
let repo = (await call('GET', '/api/repos', token)).find((r) => r.fullName === fullName)
if (!repo) {
  repo = await call('POST', '/api/repos', token, { fullName })
  console.log(`Added ${fullName} for demo-user (repo id ${repo.id})`)
}

const secret = args.includes('--bad-signature') ? 'wrong-secret' : repo.webhookSecret
const signature = 'sha256=' + createHmac('sha256', secret).update(body).digest('hex')

const res = await fetch(`${API}/api/webhook/${repo.id}`, {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', 'X-GitHub-Event': event, 'X-Hub-Signature-256': signature },
  body,
})
console.log(`${event} -> ${res.status} ${await res.text()}`)
