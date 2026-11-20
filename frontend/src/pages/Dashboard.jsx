import { useEffect, useMemo, useState } from 'react'
import { Link } from 'react-router-dom'
import api, { errorMessage } from '../api'
import { useUser } from '../App'
import ChartCanvas from '../components/ChartCanvas'
import EmptyState from '../components/EmptyState'
import ReviewTable from '../components/ReviewTable'
import StatCard from '../components/StatCard'

export default function Dashboard() {
  const user = useUser()
  const [stats, setStats] = useState(null)
  const [error, setError] = useState('')

  useEffect(() => {
    api.get('/api/dashboard/stats').then((res) => setStats(res.data)).catch((err) => setError(errorMessage(err)))
  }, [])

  const riskChart = useMemo(
    () =>
      stats && {
        type: 'doughnut',
        data: {
          labels: ['Low', 'Medium', 'High'],
          datasets: [{
            data: [stats.riskCounts.LOW, stats.riskCounts.MEDIUM, stats.riskCounts.HIGH],
            backgroundColor: ['#22c55e', '#f59e0b', '#ef4444'],
            borderWidth: 0,
          }],
        },
        options: { maintainAspectRatio: false, cutout: '65%', plugins: { legend: { position: 'bottom' } } },
      },
    [stats],
  )

  const weekChart = useMemo(
    () =>
      stats && {
        type: 'bar',
        data: {
          labels: stats.reviewsPerWeek.map((w) => w.week),
          datasets: [{ label: 'Reviews', data: stats.reviewsPerWeek.map((w) => w.count), backgroundColor: '#6366f1', borderRadius: 6 }],
        },
        options: {
          maintainAspectRatio: false,
          plugins: { legend: { display: false } },
          scales: { y: { beginAtZero: true, ticks: { precision: 0 } }, x: { grid: { display: false } } },
        },
      },
    [stats],
  )

  return (
    <div>
      <h1 className="text-2xl font-semibold text-slate-900">Welcome, {user.name || user.login}</h1>
      <p className="mt-1 text-slate-500">What MergeMate has found in your pull requests.</p>

      {error && <p className="mt-6 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
      {!stats && !error && <p className="mt-8 text-sm text-slate-400">Loading…</p>}

      {stats && stats.prsReviewed === 0 && (
        <div className="mt-8">
          <EmptyState title="No reviews yet" text="Add a repository and open a pull request to get your first MergeMate review.">
            <Link to="/repositories" className="text-sm font-medium text-indigo-600 hover:underline">Add a repository →</Link>
          </EmptyState>
        </div>
      )}

      {stats && stats.prsReviewed > 0 && (
        <>
          <div className="mt-8 grid grid-cols-2 gap-4 lg:grid-cols-4">
            <StatCard label="PRs reviewed" value={stats.prsReviewed} hint={`${stats.suggestionsPosted} one-click fixes posted`} />
            <StatCard label="Breaking changes caught" value={stats.breakingChanges} accent="text-purple-700" hint="via the call map" />
            <StatCard label="Security alerts" value={stats.securityAlerts} accent="text-red-600" hint="secrets masked before AI" />
            <StatCard label="AI comments blocked" value={stats.findingsBlocked} accent="text-indigo-700" hint="by the grounding check" />
          </div>

          <div className="mt-6 grid gap-4 lg:grid-cols-3">
            <div className="rounded-2xl bg-white p-5 shadow-sm ring-1 ring-slate-200">
              <h2 className="text-sm font-medium text-slate-700">Risk levels</h2>
              <div className="mt-4"><ChartCanvas config={riskChart} /></div>
            </div>
            <div className="rounded-2xl bg-white p-5 shadow-sm ring-1 ring-slate-200 lg:col-span-2">
              <h2 className="text-sm font-medium text-slate-700">Reviews per week</h2>
              <div className="mt-4"><ChartCanvas config={weekChart} /></div>
            </div>
          </div>

          <div className="mt-8 flex items-center justify-between">
            <h2 className="font-medium text-slate-900">Latest reviews</h2>
            <Link to="/reviews" className="text-sm text-indigo-600 hover:underline">All reviews →</Link>
          </div>
          <div className="mt-3"><ReviewTable reviews={stats.recent} /></div>
        </>
      )}
    </div>
  )
}
