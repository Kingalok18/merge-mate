import { useUser } from '../App'

export default function Dashboard() {
  const user = useUser()

  return (
    <div>
      <h1 className="text-2xl font-semibold text-slate-900">Welcome, {user.name || user.login}</h1>
      <p className="mt-1 text-slate-500">Your review statistics will appear here.</p>

      <div className="mt-8 rounded-2xl border border-dashed border-slate-300 p-12 text-center">
        <p className="font-medium text-slate-700">No reviews yet</p>
        <p className="mt-1 text-sm text-slate-500">
          Add a repository and open a pull request to get your first MergeMate review.
        </p>
      </div>
    </div>
  )
}
