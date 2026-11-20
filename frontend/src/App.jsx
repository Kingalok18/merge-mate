import { createContext, useContext, useEffect, useState } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import api, { getToken } from './api'
import Navbar from './components/Navbar'
import Login from './pages/Login'
import AuthCallback from './pages/AuthCallback'
import Dashboard from './pages/Dashboard'
import Repositories from './pages/Repositories'

// The logged-in user, available to every page via useUser()
const UserContext = createContext(null)
export const useUser = () => useContext(UserContext)

/** Only shows the page when logged in, otherwise goes to /login. */
function ProtectedRoute({ children }) {
  const [user, setUser] = useState(null)

  useEffect(() => {
    if (getToken()) api.get('/api/auth/me').then((res) => setUser(res.data))
  }, [])

  if (!getToken()) return <Navigate to="/login" replace />
  if (!user) return <p className="p-8 text-slate-400">Loading…</p>

  return (
    <UserContext.Provider value={user}>
      <Navbar />
      <main className="mx-auto max-w-6xl px-4 py-8">{children}</main>
    </UserContext.Provider>
  )
}

export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<Login />} />
      <Route path="/auth/callback" element={<AuthCallback />} />
      <Route path="/" element={<ProtectedRoute><Dashboard /></ProtectedRoute>} />
      <Route path="/repositories" element={<ProtectedRoute><Repositories /></ProtectedRoute>} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
