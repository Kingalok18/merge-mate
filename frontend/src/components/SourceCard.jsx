const foundByStyle = {
  both: 'bg-indigo-50 text-indigo-700',
  keyword: 'bg-sky-50 text-sky-700',
  meaning: 'bg-emerald-50 text-emerald-700',
  'call map': 'bg-purple-50 text-purple-700',
}

/** One source under an answer: [n] title, type, and how hybrid search found it. Opens GitHub. */
export default function SourceCard({ source }) {
  const body = (
    <>
      <div className="flex items-start gap-2">
        <span className="shrink-0 rounded bg-slate-100 px-1.5 text-xs font-medium text-slate-600">[{source.number}]</span>
        <span className="min-w-0 text-sm break-words text-slate-800">{source.title}</span>
      </div>
      <div className="mt-2 flex flex-wrap gap-1.5 text-xs">
        <span className="rounded bg-slate-100 px-1.5 py-0.5 text-slate-500">{source.type.toLowerCase().replace('_', ' ')}</span>
        <span className={`rounded px-1.5 py-0.5 ${foundByStyle[source.foundBy]}`}>
          {source.foundBy === 'both' ? 'keyword + meaning' : source.foundBy}
        </span>
      </div>
    </>
  )
  const style = 'block rounded-xl border border-slate-200 bg-white p-3'
  return source.url ? (
    <a href={source.url} target="_blank" rel="noreferrer" className={`${style} hover:border-indigo-300`}>
      {body}
    </a>
  ) : (
    <div className={style}>{body}</div>
  )
}
