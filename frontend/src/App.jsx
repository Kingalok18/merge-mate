import { createContext, useContext, useEffect, useState } from 'react'
import { Navigate, Outlet, Route, Routes } from 'react-router-dom'
import api, { getToken } from './api'
import Navbar from './components/Navbar'
import Login from './pages/Login'
import AuthCallback from './pages/AuthCallback'
import Dashboard from './pages/Dashboard'
import Repositories from './pages/Repositories'
import AskMergeMate from './pages/AskMergeMate'
import Reviews from './pages/Reviews'
import ReviewDetail from './pages/ReviewDetail'
import BuildErrors from './pages/BuildErrors'

// The logged-in user, available to every page via useUser()
const UserContext = createContext(null)
export const useUser = () => useContext(UserContext)

/**
 * Layout for all logged-in pages. It loads the user once and keeps the navbar;
 * the current page is rendered in <Outlet />, so switching pages doesn't reload anything.
 */
function ProtectedLayout() {
  const [user, setUser] = useState(null)

  useEffect(() => {
    if (getToken()) api.get('/api/auth/me').then((res) => setUser(res.data))
  }, [])

  if (!getToken()) return <Navigate to="/login" replace />
  if (!user) return <p className="p-8 text-slate-400">Loading…</p>

  return (
    <UserContext.Provider value={user}>
      <Navbar />
      <main className="mx-auto max-w-6xl px-4 py-8">
        <Outlet />
      </main>
    </UserContext.Provider>
  )
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/auth/callback" element={<AuthCallback />} />
      <Route element={<ProtectedLayout />}>
        <Route path="/" element={<Dashboard />} />
        <Route path="/repositories" element={<Repositories />} />
        <Route path="/reviews" element={<Reviews />} />
        <Route path="/reviews/:id" element={<ReviewDetail />} />
        <Route path="/build-errors" element={<BuildErrors />} />
        <Route path="/ask" element={<AskMergeMate />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
