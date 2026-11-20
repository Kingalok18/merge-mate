import { useEffect, useState } from 'react'
import { Navigate, useNavigate, useSearchParams } from 'react-router-dom'
import api, { errorMessage, getToken, setToken } from '../api'

const GitHubIcon = () => (
  <svg viewBox="0 0 16 16" className="h-5 w-5" fill="currentColor" aria-hidden="true">
    <path d="M8 0C3.58 0 0 3.58 0 8c0 3.54 2.29 6.53 5.47 7.59.4.07.55-.17.55-.38 0-.19-.01-.82-.01-1.49-2.01.37-2.53-.49-2.69-.94-.09-.23-.48-.94-.82-1.13-.28-.15-.68-.52-.01-.53.63-.01 1.08.58 1.23.82.72 1.21 1.87.87 2.33.66.07-.52.28-.87.51-1.07-1.78-.2-3.64-.89-3.64-3.95 0-.87.31-1.59.82-2.15-.08-.2-.36-1.02.08-2.12 0 0 .67-.21 2.2.82.64-.18 1.32-.27 2-.27.68 0 1.36.09 2 .27 1.53-1.04 2.2-.82 2.2-.82.44 1.1.16 1.92.08 2.12.51.56.82 1.27.82 2.15 0 3.07-1.87 3.75-3.65 3.95.29.25.54.73.54 1.48 0 1.07-.01 1.93-.01 2.2 0 .21.15.46.55.38A8.013 8.013 0 0016 8c0-4.42-3.58-8-8-8z" />
  </svg>
)

export default function Login() {
  const [config, setConfig] = useState(null)
  const [error, setError] = useState('')
  const [params] = useSearchParams()
  const navigate = useNavigate()

  useEffect(() => {
    api.get('/api/auth/config').then((res) => setConfig(res.data)).catch((err) => setError(errorMessage(err)))
    if (params.get('error')) setError('GitHub sign-in was cancelled or failed. Please try again.')
  }, [params])

  if (getToken()) return <Navigate to="/" replace />

  const demoLogin = async () => {
    try {
      const res = await api.post('/api/auth/demo-login')
      setToken(res.data.token)
      navigate('/')
    } catch (err) {
      setError(errorMessage(err))
    }
  }

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-50 px-4">
      <div className="w-full max-w-sm rounded-2xl bg-white p-8 shadow-sm ring-1 ring-slate-200">
        <img src="/logo.svg" alt="" className="mx-auto h-12 w-12" />
        <h1 className="mt-4 text-center text-2xl font-semibold text-slate-900">MergeMate</h1>
        <p className="mt-1 text-center text-sm text-slate-500">Context-aware AI code reviews for your pull requests</p>

        {error && <p className="mt-6 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}

        <a
          href={config && import.meta.env.VITE_API_URL + config.githubLoginPath}
          aria-disabled={!config}
          className={`mt-8 flex w-full items-center justify-center gap-2 rounded-lg bg-slate-900 px-4 py-2.5 text-sm font-medium text-white hover:bg-slate-800 ${
            config ? '' : 'pointer-events-none opacity-50'
          }`}
        >
          <GitHubIcon /> Sign in with GitHub
        </a>

        {config?.demoLogin && (
          <button
            onClick={demoLogin}
            className="mt-3 w-full rounded-lg border border-slate-200 px-4 py-2.5 text-sm text-slate-600 hover:bg-slate-50"
          >
            Continue as demo user (offline mode)
          </button>
        )}

        <p className="mt-6 text-center text-xs text-slate-400">
          MergeMate only posts comments and suggestions. It never approves, merges or pushes code.
        </p>
      </div>
    </div>
  )
}
