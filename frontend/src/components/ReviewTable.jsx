import { useNavigate } from 'react-router-dom'
import RiskBadge from './RiskBadge'

/** Table of reviews; a row opens the review's detail page. */
export default function ReviewTable({ reviews, showRepo = true }) {
  const navigate = useNavigate()
  return (
    <div className="overflow-x-auto rounded-2xl bg-white shadow-sm ring-1 ring-slate-200">
      <table className="w-full min-w-[640px] text-left text-sm">
        <thead className="border-b border-slate-100 text-xs text-slate-500 uppercase">
          <tr>
            {showRepo && <th className="px-4 py-3 font-medium">Repository</th>}
            <th className="px-4 py-3 font-medium">PR</th>
            <th className="px-4 py-3 font-medium">Title</th>
            <th className="px-4 py-3 font-medium">Author</th>
            <th className="px-4 py-3 font-medium">Risk</th>
            <th className="px-4 py-3 font-medium">Score</th>
            <th className="px-4 py-3 font-medium">Date</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-slate-100">
          {reviews.map((r) => (
            <tr key={r.id} onClick={() => navigate(`/reviews/${r.id}`)} className="cursor-pointer hover:bg-slate-50">
              {showRepo && <td className="px-4 py-3 text-slate-600">{r.repoName}</td>}
              <td className="px-4 py-3 text-slate-600">#{r.prNumber}</td>
              <td className="max-w-xs px-4 py-3">
                <span className="line-clamp-1 text-slate-900">{r.prTitle}</span>
                {r.breakingChanges > 0 && (
                  <span className="mt-1 inline-block">
                    <RiskBadge level="BREAKING" />
                  </span>
                )}
              </td>
              <td className="px-4 py-3 text-slate-600">{r.author}</td>
              <td className="px-4 py-3">
                {r.status === 'FAILED' ? <span className="text-xs text-red-600">failed</span> : <RiskBadge level={r.riskLevel} />}
              </td>
              <td className="px-4 py-3 text-slate-600">{r.score != null ? `${r.score}/10` : '–'}</td>
              <td className="px-4 py-3 whitespace-nowrap text-slate-500">{new Date(r.createdAt).toLocaleDateString()}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
