import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import api, { errorMessage } from '../api'
import CodeBox from '../components/CodeBox'
import RiskBadge from '../components/RiskBadge'

const fileName = (path) => path?.split('/').pop()

function Section({ title, children }) {
  return (
    <section className="rounded-2xl bg-white p-5 shadow-sm ring-1 ring-slate-200">
      <h2 className="font-medium text-slate-900">{title}</h2>
      <div className="mt-3">{children}</div>
    </section>
  )
}

export default function ReviewDetail() {
  const { id } = useParams()
  const [d, setD] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    api.get(`/api/reviews/${id}`).then((res) => setD(res.data)).catch((err) => setError(errorMessage(err)))
  }, [id])

  if (error) return <p className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>
  if (!d) return <p className="text-sm text-slate-400">Loading…</p>

  const r = d.review
  const breaking = d.issues.filter((i) => i.type === 'BREAKING_CHANGE')
  const others = d.issues.filter((i) => i.type !== 'BREAKING_CHANGE')

  return (
    <div className="space-y-5">
      <div>
        <Link to="/reviews" className="text-sm text-indigo-600 hover:underline">← Reviews</Link>
        <div className="mt-2 flex flex-wrap items-start justify-between gap-4">
          <div className="min-w-0">
            <h1 className="text-2xl font-semibold break-words text-slate-900">{r.prTitle}</h1>
            <p className="mt-1 text-sm text-slate-500">
              {r.repoName} · PR #{r.prNumber} by {r.author} · commit <span className="font-mono">{d.commitSha.slice(0, 7)}</span>
            </p>
          </div>
          <div className="flex gap-2">
            {d.commentUrl && (
              <a href={d.commentUrl} target="_blank" rel="noreferrer" className="rounded-lg bg-slate-900 px-3 py-2 text-sm text-white hover:bg-slate-800">
                Open on GitHub
              </a>
            )}
          </div>
        </div>
        <div className="mt-4 flex flex-wrap items-center gap-3 text-sm text-slate-600">
          <RiskBadge level={r.riskLevel} />
          <span>Score <b>{r.score ?? '–'}</b>/10</span>
          <span>+{d.linesAdded} / −{d.linesRemoved} in {d.filesChanged} files</span>
          <span>{d.changedMethods} changed methods</span>
          <span>🔎 {r.contextChunksUsed ? `${r.contextChunksUsed} related code pieces used` : 'diff only'}</span>
        </div>
      </div>

      {r.status === 'FAILED' && <p className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">Review failed: {d.errorMessage}</p>}

      {d.summary.length > 0 && (
        <Section title="Summary">
          <ul className="list-disc space-y-1 pl-5 text-sm text-slate-700">
            {d.summary.map((s, i) => <li key={i}>{s}</li>)}
          </ul>
          {!d.aiAvailable && <p className="mt-2 text-xs text-slate-400">AI review was not available — only rule-based checks ran.</p>}
        </Section>
      )}

      {breaking.length > 0 && (
        <section className="rounded-2xl bg-purple-50 p-5 ring-1 ring-purple-200">
          <h2 className="font-medium text-purple-900">💥 Breaking changes</h2>
          <ul className="mt-3 space-y-2 text-sm text-purple-900">
            {breaking.map((i) => (
              <li key={i.id}>
                <span>{i.message.replaceAll('`', '')}</span>
                {i.relatedFile && (
                  <span className="ml-1 rounded bg-white px-1.5 py-0.5 font-mono text-xs">
                    {fileName(i.relatedFile)}:{i.relatedLine}
                  </span>
                )}
                <span className="ml-2 text-xs text-purple-600">{i.source}</span>
              </li>
            ))}
          </ul>
        </section>
      )}

      {d.alerts.length > 0 && (
        <Section title="⚠️ Security alerts">
          <ul className="space-y-1 text-sm text-slate-700">
            {d.alerts.map((a, i) => (
              <li key={i}>
                <b>{a.type.replace('_', ' ')}</b> in <span className="font-mono text-xs">{a.fileName}</span>
                {a.lineNumber && ` (line ${a.lineNumber})`}
              </li>
            ))}
          </ul>
          <p className="mt-2 text-xs text-slate-400">Secrets were masked before anything was sent to the AI.</p>
        </Section>
      )}

      {others.length > 0 && (
        <Section title="Issues">
          <ul className="divide-y divide-slate-100">
            {others.map((i) => (
              <li key={i.id} className="py-3 first:pt-0">
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <span className="rounded bg-slate-100 px-1.5 py-0.5 font-medium text-slate-700">{i.type}</span>
                  <span className={`rounded px-1.5 py-0.5 ${i.source === 'RULE' ? 'bg-sky-50 text-sky-700' : 'bg-indigo-50 text-indigo-700'}`}>{i.source}</span>
                  <span className="font-mono text-slate-500">{fileName(i.fileName)}{i.lineNumber ? `:${i.lineNumber}` : ''}</span>
                  {i.postedInline && <span className="text-green-700">✓ one-click fix posted</span>}
                </div>
                <p className="mt-1 text-sm text-slate-800">{i.message}</p>
                {i.suggestion && <p className="mt-1 text-sm text-slate-500">→ {i.suggestion}</p>}
                {i.suggestedCode && <CodeBox code={i.suggestedCode} />}
              </li>
            ))}
          </ul>
        </Section>
      )}

      {d.contextSources.length > 0 && (
        <Section title="Related code used">
          <ul className="space-y-1 font-mono text-xs text-slate-600">
            {d.contextSources.map((s) => <li key={s}>{s}</li>)}
          </ul>
        </Section>
      )}

      <p className="text-xs text-slate-400">
        {r.findingsBlocked} AI comment{r.findingsBlocked === 1 ? ' was' : 's were'} blocked by the grounding check ·{' '}
        {r.suggestionsPosted} one-click suggestion{r.suggestionsPosted === 1 ? '' : 's'} posted
      </p>
    </div>
  )
}
