import { NavLink } from 'react-router-dom'
import { logout } from '../api'
import { useUser } from '../App'

const links = [
  { to: '/', label: 'Dashboard' },
  { to: '/repositories', label: 'Repositories' },
  { to: '/reviews', label: 'Reviews' },
  { to: '/build-errors', label: 'Build Errors' },
  { to: '/ask', label: 'Ask MergeMate' },
]

export default function Navbar() {
  const user = useUser()

  return (
    <header className="border-b border-slate-200 bg-white">
      <div className="mx-auto flex max-w-6xl items-center gap-6 px-4 py-3">
        <NavLink to="/" className="flex items-center gap-2 font-semibold text-slate-900">
          <img src="/logo.svg" alt="" className="h-7 w-7" />
          MergeMate
        </NavLink>

        <nav className="flex gap-1 overflow-x-auto">
          {links.map((l) => (
            <NavLink
              key={l.to}
              to={l.to}
              end
              className={({ isActive }) =>
                `rounded-lg px-3 py-1.5 text-sm whitespace-nowrap ${
                  isActive ? 'bg-indigo-50 font-medium text-indigo-700' : 'text-slate-600 hover:bg-slate-50'
                }`
              }
            >
              {l.label}
            </NavLink>
          ))}
        </nav>

        <div className="ml-auto flex items-center gap-3">
          {user.avatarUrl ? (
            <img src={user.avatarUrl} alt="" className="h-8 w-8 rounded-full" />
          ) : (
            <span className="flex h-8 w-8 items-center justify-center rounded-full bg-indigo-100 text-sm font-medium text-indigo-700">
              {user.login[0].toUpperCase()}
            </span>
          )}
          <span className="hidden text-sm text-slate-700 sm:inline">{user.login}</span>
          <button onClick={logout} className="text-sm text-slate-500 hover:text-slate-800">
            Log out
          </button>
        </div>
      </div>
    </header>
  )
}
