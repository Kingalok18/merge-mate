import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import api, { errorMessage } from '../api'
import EmptyState from '../components/EmptyState'
import SourceCard from '../components/SourceCard'

const EXAMPLES = [
  'Where is user login handled?',
  'Who calls calculateTotal?',
  'Which PRs had security alerts?',
  'Why did the last build fail?',
]

function Answer({ item }) {
  return (
    <div className="space-y-3">
      <div className="flex justify-end">
        <p className="max-w-[85%] rounded-2xl rounded-br-sm bg-indigo-600 px-4 py-2 text-sm text-white">{item.question}</p>
      </div>
      <div className="max-w-[95%] rounded-2xl rounded-bl-sm bg-white p-4 shadow-sm ring-1 ring-slate-200">
        <p className="text-sm whitespace-pre-wrap text-slate-800">{item.answer}</p>
        {item.sources.length > 0 && (
          <div className="mt-3 grid gap-2 sm:grid-cols-2">
            {item.sources.map((s) => (
              <SourceCard key={s.number} source={s} />
            ))}
          </div>
        )}
        {item.citationsRemoved > 0 && (
          <p className="mt-2 text-xs text-slate-400">
            {item.citationsRemoved} invalid citation{item.citationsRemoved > 1 ? 's were' : ' was'} removed by the grounding check.
          </p>
        )}
      </div>
    </div>
  )
}

export default function AskMergeMate() {
  const [repos, setRepos] = useState(null)
  const [repoId, setRepoId] = useState('')
  const [history, setHistory] = useState([])
  const [question, setQuestion] = useState('')
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState('')
  const bottom = useRef(null)

  useEffect(() => {
    api.get('/api/repos').then((res) => {
      const ready = res.data.filter((r) => r.indexStatus === 'READY')
      setRepos(ready)
      if (ready.length) setRepoId(String(ready[0].id))
    })
  }, [])

  useEffect(() => {
    if (!repoId) return
    api.get(`/api/rag/${repoId}/history`).then((res) => setHistory(res.data.slice().reverse()))
  }, [repoId])

  useEffect(() => bottom.current?.scrollIntoView({ behavior: 'smooth' }), [history, asking])

  const ask = async (text) => {
    const q = (text ?? question).trim()
    if (!q || asking) return
    setAsking(true)
    setError('')
    setQuestion('')
    try {
      const res = await api.post(`/api/rag/${repoId}/ask`, { question: q })
      setHistory((h) => [...h, res.data])
    } catch (err) {
      setError(errorMessage(err))
      setQuestion(q)
    } finally {
      setAsking(false)
    }
  }

  if (repos === null) return <p className="text-sm text-slate-400">Loading…</p>

  if (repos.length === 0) {
    return (
      <EmptyState title="No knowledge base yet" text="Build the knowledge base of a repository first.">
        <Link to="/repositories" className="text-sm font-medium text-indigo-600 hover:underline">
          Go to Repositories →
        </Link>
      </EmptyState>
    )
  }

  return (
    <div className="flex min-h-[70vh] flex-col">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="text-2xl font-semibold text-slate-900">Ask MergeMate</h1>
          <p className="mt-1 text-slate-500">Questions about the code, reviews and builds — answered with sources.</p>
        </div>
        <select
          value={repoId}
          onChange={(e) => setRepoId(e.target.value)}
          className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-sm"
        >
          {repos.map((r) => (
            <option key={r.id} value={r.id}>{r.fullName}</option>
          ))}
        </select>
      </div>

      <div className="mt-6 flex-1 space-y-6">
        {history.length === 0 && (
          <div className="flex flex-wrap gap-2">
            {EXAMPLES.map((e) => (
              <button
                key={e}
                onClick={() => ask(e)}
                className="rounded-full border border-slate-200 bg-white px-3 py-1.5 text-sm text-slate-600 hover:border-indigo-300 hover:text-indigo-700"
              >
                {e}
              </button>
            ))}
          </div>
        )}
        {history.map((item) => (
          <Answer key={item.id} item={item} />
        ))}
        {asking && <p className="text-sm text-slate-400">Searching the project…</p>}
        <div ref={bottom} />
      </div>

      {error && <p className="mt-4 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

      <form
        onSubmit={(e) => {
          e.preventDefault()
          ask()
        }}
        className="sticky bottom-0 mt-6 flex gap-2 bg-white py-3"
      >
        <input
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          maxLength={500}
          placeholder="Ask about this repository…"
          className="min-w-0 flex-1 rounded-lg border border-slate-200 px-3 py-2 text-sm outline-none focus:border-indigo-400 focus:ring-2 focus:ring-indigo-100"
        />
        <button
          disabled={asking || !question.trim()}
          className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white hover:bg-indigo-500 disabled:opacity-50"
        >
          Ask
        </button>
      </form>
    </div>
  )
}
