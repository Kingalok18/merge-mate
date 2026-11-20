import { useEffect, useState } from 'react'
import api, { errorMessage } from '../api'
import EmptyState from '../components/EmptyState'
import ReviewTable from '../components/ReviewTable'

export default function Reviews() {
  const [repos, setRepos] = useState([])
  const [repoId, setRepoId] = useState('')
  const [risk, setRisk] = useState('')
  const [page, setPage] = useState(0)
  const [data, setData] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    api.get('/api/repos').then((res) => setRepos(res.data))
  }, [])

  useEffect(() => {
    const params = { page, ...(repoId && { repoId }), ...(risk && { risk }) }
    api.get('/api/reviews', { params }).then((res) => setData(res.data)).catch((err) => setError(errorMessage(err)))
  }, [repoId, risk, page])

  const exportCsv = async () => {
    const params = { ...(repoId && { repoId }), ...(risk && { risk }) }
    const res = await api.get('/api/reviews/export', { params, responseType: 'blob' })
    const url = URL.createObjectURL(res.data)
    const a = document.createElement('a')
    a.href = url
    a.download = 'mergemate-reviews.csv'
    a.click()
    URL.revokeObjectURL(url)
  }

  const select = 'rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm'
  const totalPages = data?.page?.totalPages ?? data?.totalPages ?? 1

  return (
    <div>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold text-slate-900">Reviews</h1>
          <p className="mt-1 text-slate-500">Every pull request MergeMate has reviewed.</p>
        </div>
        <div className="flex flex-wrap gap-2">
          <select value={repoId} onChange={(e) => { setRepoId(e.target.value); setPage(0) }} className={select}>
            <option value="">All repositories</option>
            {repos.map((r) => <option key={r.id} value={r.id}>{r.fullName}</option>)}
          </select>
          <select value={risk} onChange={(e) => { setRisk(e.target.value); setPage(0) }} className={select}>
            <option value="">All risk levels</option>
            <option value="LOW">Low</option>
            <option value="MEDIUM">Medium</option>
            <option value="HIGH">High</option>
          </select>
          <button onClick={exportCsv} className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm hover:bg-slate-50">
            Export CSV
          </button>
        </div>
      </div>

      {error && <p className="mt-6 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      <div className="mt-6">
        {data === null && !error && <p className="text-sm text-slate-400">Loading…</p>}
        {data?.content.length === 0 && <EmptyState title="No reviews found" text="Try another filter, or open a pull request." />}
        {data?.content.length > 0 && <ReviewTable reviews={data.content} />}
      </div>

      {totalPages > 1 && (
        <div className="mt-4 flex items-center justify-end gap-3 text-sm">
          <button disabled={page === 0} onClick={() => setPage(page - 1)} className="rounded-lg border border-slate-200 px-3 py-1 disabled:opacity-40">
            ← Previous
          </button>
          <span className="text-slate-500">Page {page + 1} of {totalPages}</span>
          <button disabled={page + 1 >= totalPages} onClick={() => setPage(page + 1)} className="rounded-lg border border-slate-200 px-3 py-1 disabled:opacity-40">
            Next →
          </button>
        </div>
      )}
    </div>
  )
}
