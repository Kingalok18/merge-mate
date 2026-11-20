/** Small grey box for suggested code. */
export default function CodeBox({ code }) {
  return (
    <pre className="mt-2 overflow-x-auto rounded-lg bg-slate-100 p-3 text-xs leading-relaxed text-slate-800">
      <code>{code}</code>
    </pre>
  )
}
