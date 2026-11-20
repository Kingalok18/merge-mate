import { useEffect } from 'react'
import { useNavigate } from 'react-router-dom'
import { setToken } from '../api'

/** GitHub login ends here: the backend redirects to /auth/callback#token=<jwt>. */
export default function AuthCallback() {
  const navigate = useNavigate()

  useEffect(() => {
    const token = new URLSearchParams(window.location.hash.slice(1)).get('token')
    if (token) {
      setToken(token)
      navigate('/', { replace: true })
    } else {
      navigate('/login?error=github', { replace: true })
    }
  }, [navigate])

  return <p className="p-8 text-slate-400">Signing you in…</p>
}
