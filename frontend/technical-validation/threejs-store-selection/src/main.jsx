import React from 'react'
import { createRoot } from 'react-dom/client'
import { StoreSelectionDemo } from './store-selection/StoreSelectionDemo.jsx'
import './styles.css'

const appStartMs = performance.now()
window.__validation = { startedAt: performance.timeOrigin, appStartMs, firstSelectableMs: null, events: [], lifecycle: [], fps: [] }

createRoot(document.getElementById('root')).render(
  <React.StrictMode>
    <StoreSelectionDemo />
  </React.StrictMode>,
)
