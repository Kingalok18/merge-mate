import { useEffect, useRef } from 'react'
import {
  ArcElement,
  BarController,
  BarElement,
  CategoryScale,
  Chart,
  DoughnutController,
  Legend,
  LinearScale,
  Tooltip,
} from 'chart.js'

Chart.register(DoughnutController, BarController, ArcElement, BarElement, CategoryScale, LinearScale, Tooltip, Legend)
Chart.defaults.font.family = 'Inter, ui-sans-serif, system-ui, sans-serif'
Chart.defaults.color = '#64748b'

/** A Chart.js chart in a <canvas>; re-created when the config changes. */
export default function ChartCanvas({ config, height = 240 }) {
  const canvas = useRef(null)

  useEffect(() => {
    const chart = new Chart(canvas.current, config)
    return () => chart.destroy()
  }, [config])

  return (
    <div style={{ height }} className="relative">
      <canvas ref={canvas} />
    </div>
  )
}
