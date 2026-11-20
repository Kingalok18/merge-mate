import { useEffect, useState } from 'react'
import api, { errorMessage } from '../api'
import CopyButton from '../components/CopyButton'
import EmptyState from '../components/EmptyState'

/** Picker that lists the user's GitHub repositories. */
function AddRepoPanel({ onAdded, onClose }) {
  const [repos, setRepos] = useState(null)
  const [search, setSearch] = useState('')
  const [adding, setAdding] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    api.get('/api/repos/github').then((res) => setRepos(res.data)).catch((err) => setError(errorMessage(err)))
  }, [])

  const add = async (fullName) => {
    setAdding(fullName)
    setError('')
    try {
      const res = await api.post('/api/repos', { fullName })
      onAdded(res.data)
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setAdding(null)
    }
  }

  const shown = (repos || []).filter((r) => r.fullName.toLowerCase().includes(search.toLowerCase()))

  return (
    <div className="mt-6 rounded-2xl bg-white p-5 shadow-sm ring-1 ring-slate-200">
      <div className="flex items-center justify-between gap-4">
        <h2 className="font-medium text-slate-900">Choose a repository from GitHub</h2>
        <button onClick={onClose} className="text-sm text-slate-500 hover:text-slate-800">Close</button>
      </div>
      <input
        value={search}
        onChange={(e) => setSearch(e.target.value)}
        placeholder="Search your repositories…"
        className="mt-4 w-full rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-indigo-400 focus:ring-2 focus:ring-indigo-100"
      />
      {error && <p className="mt-3 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {!repos && !error && <p className="mt-4 text-sm text-slate-400">Loading your repositories…</p>}

      <ul className="mt-3 max-h-80 divide-y divide-slate-100 overflow-y-auto">
        {shown.map((r) => (
          <li key={r.fullName} className="flex items-center gap-3 py-3">
            <div className="min-w-0 flex-1">
              <p className="truncate text-sm font-medium text-slate-800">
                {r.fullName}
                {r.privateRepo && <span className="ml-2 rounded bg-slate-100 px-1.5 py-0.5 text-xs text-slate-500">private</span>}
              </p>
              {r.description && <p className="truncate text-xs text-slate-500">{r.description}</p>}
            </div>
            {r.alreadyAdded ? (
              <span className="text-xs text-slate-400">Added</span>
            ) : r.canAdd ? (
              <button
                onClick={() => add(r.fullName)}
                disabled={adding !== null}
                className="rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-medium text-white hover:bg-indigo-500 disabled:opacity-50"
              >
                {adding === r.fullName ? 'Adding…' : 'Add'}
              </button>
            ) : (
              <span className="text-xs text-slate-400" title="Creating a webhook needs admin rights on the repo">
                Needs admin access
              </span>
            )}
          </li>
        ))}
        {repos && shown.length === 0 && <li className="py-4 text-sm text-slate-400">No repositories match.</li>}
      </ul>
    </div>
  )
}

function RepoCard({ repo, onChange, onRemove }) {
  const [showDetails, setShowDetails] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  const retryWebhook = async () => {
    setBusy(true)
    setError('')
    try {
      onChange((await api.post(`/api/repos/${repo.id}/webhook`)).data)
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  const remove = async () => {
    if (!confirm(`Remove ${repo.fullName} from MergeMate? Its webhook on GitHub is deleted too.`)) return
    try {
      await api.delete(`/api/repos/${repo.id}`)
      onRemove(repo.id)
    } catch (err) {
      setError(errorMessage(err))
    }
  }

  return (
    <li className="rounded-2xl bg-white p-5 shadow-sm ring-1 ring-slate-200">
      <div className="flex flex-wrap items-start gap-3">
        <div className="min-w-0 flex-1">
          <a
            href={`https://github.com/${repo.fullName}`}
            target="_blank"
            rel="noreferrer"
            className="font-medium break-all text-slate-900 hover:text-indigo-700"
          >
            {repo.fullName}
          </a>
          <p className="mt-0.5 text-xs text-slate-500">
            branch <span className="font-mono">{repo.defaultBranch}</span>
            {repo.privateRepo && ' · private'}
          </p>
        </div>
        <button onClick={remove} className="text-sm text-slate-400 hover:text-red-600">Remove</button>
      </div>

      <div className="mt-4 grid gap-3 sm:grid-cols-2">
        <div className="rounded-xl bg-slate-50 p-3">
          <p className="text-xs font-medium text-slate-500 uppercase">Webhook</p>
          {repo.webhookActive ? (
            <p className="mt-1 text-sm text-green-700">● Connected — pull requests are reviewed automatically</p>
          ) : (
            <>
              <p className="mt-1 text-sm text-red-700">● Not connected</p>
              {repo.webhookError && <p className="mt-1 text-xs text-slate-500">{repo.webhookError}</p>}
              <button
                onClick={retryWebhook}
                disabled={busy}
                className="mt-2 rounded-lg border border-slate-200 bg-white px-3 py-1 text-xs hover:bg-slate-100 disabled:opacity-50"
              >
                {busy ? 'Trying…' : 'Try again'}
              </button>
            </>
          )}
        </div>
        <div className="rounded-xl bg-slate-50 p-3">
          <p className="text-xs font-medium text-slate-500 uppercase">Knowledge base</p>
          <p className="mt-1 text-sm text-slate-600">
            {repo.indexStatus === 'READY' ? `Ready · ${repo.chunkCount} chunks` : 'Not built yet'}
          </p>
          <button
            disabled
            title="Available after Phase 5"
            className="mt-2 rounded-lg border border-slate-200 bg-white px-3 py-1 text-xs text-slate-400"
          >
            Build knowledge base
          </button>
        </div>
      </div>

      {error && <p className="mt-3 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

      <button onClick={() => setShowDetails(!showDetails)} className="mt-4 text-xs text-indigo-600 hover:underline">
        {showDetails ? 'Hide webhook details' : 'Show webhook details'}
      </button>
      {showDetails && (
        <div className="mt-3 space-y-2 text-sm">
          {[['Payload URL', repo.webhookUrl], ['Secret', repo.webhookSecret]].map(([label, value]) => (
            <div key={label} className="flex items-center gap-2">
              <span className="w-24 shrink-0 text-slate-500">{label}</span>
              <code className="min-w-0 flex-1 truncate rounded bg-slate-100 px-2 py-1 text-xs">{value}</code>
              <CopyButton text={value} />
            </div>
          ))}
          {!repo.webhookActive && (
            <ol className="mt-3 list-decimal space-y-1 pl-5 text-xs text-slate-500">
              <li>On GitHub open the repo → Settings → Webhooks → Add webhook.</li>
              <li>Paste the Payload URL and Secret, and set Content type to application/json.</li>
              <li>Choose “Let me select individual events” → tick Pull requests and Workflow runs → Add webhook.</li>
            </ol>
          )}
        </div>
      )}
    </li>
  )
}

export default function Repositories() {
  const [repos, setRepos] = useState(null)
  const [adding, setAdding] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    api.get('/api/repos').then((res) => setRepos(res.data)).catch((err) => setError(errorMessage(err)))
  }, [])

  const replace = (updated) => setRepos(repos.map((r) => (r.id === updated.id ? updated : r)))

  return (
    <div>
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold text-slate-900">Repositories</h1>
          <p className="mt-1 text-slate-500">Repositories MergeMate reviews pull requests for.</p>
        </div>
        {!adding && (
          <button
            onClick={() => setAdding(true)}
            className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white hover:bg-indigo-500"
          >
            + Add repository
          </button>
        )}
      </div>

      {adding && (
        <AddRepoPanel
          onClose={() => setAdding(false)}
          onAdded={(repo) => {
            setRepos([repo, ...repos])
            setAdding(false)
          }}
        />
      )}

      {error && <p className="mt-6 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

      <div className="mt-6">
        {repos === null && !error && <p className="text-sm text-slate-400">Loading…</p>}
        {repos?.length === 0 && !adding && (
          <EmptyState title="No repositories yet" text="Add one of your GitHub repositories to start getting reviews." />
        )}
        {repos?.length > 0 && (
          <ul className="space-y-4">
            {repos.map((r) => (
              <RepoCard
                key={r.id}
                repo={r}
                onChange={replace}
                onRemove={(id) => setRepos(repos.filter((x) => x.id !== id))}
              />
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}
