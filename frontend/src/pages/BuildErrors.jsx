import { useEffect, useState } from 'react'
import api, { errorMessage } from '../api'
import EmptyState from '../components/EmptyState'

const label = {
  TEST_FAILURE: 'Test failure',
  COMPILE_ERROR: 'Compile error',
  DEPENDENCY_ERROR: 'Dependency error',
  LINT_ERROR: 'Style check',
  TIMEOUT: 'Timeout',
  OTHER: 'Other',
}

export default function BuildErrors() {
  const [items, setItems] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    api.get('/api/build-errors').then((res) => setItems(res.data)).catch((err) => setError(errorMessage(err)))
  }, [])

  return (
    <div>
      <h1 className="text-2xl font-semibold text-slate-900">Build errors</h1>
      <p className="mt-1 text-slate-500">Failed GitHub Actions runs, explained in simple English.</p>

      {error && <p className="mt-6 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      <div className="mt-6 space-y-4">
        {items === null && !error && <p className="text-sm text-slate-400">Loading…</p>}
        {items?.length === 0 && <EmptyState title="No failed builds" text="When a GitHub Actions run fails, its explanation shows up here." />}
        {items?.map((e) => {
          const [whatFailed, ...why] = (e.explanation || '').split('\n')
          return (
            <article key={e.id} className="rounded-2xl bg-white p-5 shadow-sm ring-1 ring-slate-200">
              <div className="flex flex-wrap items-center gap-2 text-xs">
                <span className="rounded-full bg-red-50 px-2 py-0.5 font-medium text-red-700 ring-1 ring-red-200">{label[e.errorType] ?? e.errorType}</span>
                <span className="text-slate-500">
                  {e.repoName}{e.prNumber ? ` · PR #${e.prNumber}` : ''} · {e.workflowName} / {e.jobName} · {new Date(e.createdAt).toLocaleString()}
                </span>
              </div>
              <p className="mt-3 text-sm font-medium text-slate-900">{whatFailed}</p>
              {why.length > 0 && <p className="mt-1 text-sm text-slate-600">{why.join(' ')}</p>}
              <div className="mt-3 rounded-xl bg-green-50 p-3 text-sm text-green-900">
                <span className="font-medium">How to fix: </span>{e.fix}
              </div>
              <div className="mt-3 flex gap-4 text-sm">
                {e.runUrl && <a href={e.runUrl} target="_blank" rel="noreferrer" className="text-indigo-600 hover:underline">View run</a>}
                {e.commentUrl && <a href={e.commentUrl} target="_blank" rel="noreferrer" className="text-indigo-600 hover:underline">PR comment</a>}
              </div>
            </article>
          )
        })}
      </div>
    </div>
  )
}
