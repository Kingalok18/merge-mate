import axios from 'axios'

const TOKEN_KEY = 'mergemate_token'

export const getToken = () => localStorage.getItem(TOKEN_KEY)
export const setToken = (token) => localStorage.setItem(TOKEN_KEY, token)

export function logout() {
  localStorage.removeItem(TOKEN_KEY)
  window.location.href = '/login'
}

const api = axios.create({ baseURL: import.meta.env.VITE_API_URL })

// Send the JWT with every request
api.interceptors.request.use((config) => {
  const token = getToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

// Token missing or expired -> back to the login page
api.interceptors.response.use(
  (res) => res,
  (err) => {
    if (err.response?.status === 401 && getToken()) logout()
    return Promise.reject(err)
  },
)

/** Readable message from an API error. */
export const errorMessage = (err) =>
  err.response?.data?.message || 'Could not reach the server. Is the backend running?'

export default api
