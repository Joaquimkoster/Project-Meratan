import './ForensicAnalysis.css'
import { useState } from 'react'
import Tabs, { type Tab } from '../../components/Tabs/Tabs'
import { Paperclip, Trash2 } from 'lucide-react'
import Notes from './Cards/Notes/Notes'
import Files from './Cards/Files/Files'

const tabs: Tab[] = [
  { id: 'file-analysis', label: 'File Analysis', icon: Paperclip },
]

export default function ForensicAnalysis() {
  const [tab, setTab] = useState('file-analysis')
  const [version, setVersion] = useState(0)

  function clearAll() {
    const ok = confirm('Delete ALL forensic analysis data? This cannot be undone.')
    if (!ok) return

    Promise.all([
      fetch('/api/forensic', { method: 'DELETE' }),
      fetch('/api/files', { method: 'DELETE' }),
      fetch('/api/kb/evidence', { method: 'DELETE' }),
    ]).then(() => setVersion(v => v + 1))
  }

  return (
    <div className="forensic workspace-page">
      <div className="forensic-top">
        <Tabs tabs={tabs} currentTab={tab} onReplace={setTab} />
        <button className="clear-button" onClick={clearAll}>
          <Trash2 size={14} /> Delete all
        </button>
      </div>

      <div key={version} className="workspace-panel">
        {tab === 'file-analysis' &&
          <div className='right-panel'>
            <Notes /> <Files />
          </div>}

      </div>
    </div>
  )
}
