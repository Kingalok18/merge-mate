const styles = {
  LOW: 'bg-green-50 text-green-700 ring-green-200',
  MEDIUM: 'bg-amber-50 text-amber-700 ring-amber-200',
  HIGH: 'bg-red-50 text-red-700 ring-red-200',
  BREAKING: 'bg-purple-50 text-purple-700 ring-purple-200',
}

/** LOW green, MEDIUM amber, HIGH red, BREAKING CHANGE purple. */
export default function RiskBadge({ level }) {
  if (!level) return <span className="text-xs text-slate-400">–</span>
  return (
    <span className={`inline-block rounded-full px-2 py-0.5 text-xs font-medium ring-1 ${styles[level] ?? 'bg-slate-50 text-slate-600 ring-slate-200'}`}>
      {level === 'BREAKING' ? 'BREAKING CHANGE' : level}
    </span>
  )
}
