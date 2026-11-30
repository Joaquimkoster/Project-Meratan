import { useEffect, useState } from 'react'

type KbDocument = {
  id: number
  base: string
  name: string
  sha256: string
  chunks: number
  createdAt: string
}

const base = 'knowledge'

export default function KnowledgeBase() {
  const [docs, setDocs] = useState<KbDocument[]>([])
  const [busy, setBusy] = useState(false)
  const [status, setStatus] = useState('')

  const load = (b: string) =>
    fetch(`/api/kb/${b}`)
      .then(r => (r.ok ? r.json() : []))
      .then(d => setDocs(Array.isArray(d) ? d : []))
      .catch(() => setDocs([]))

  useEffect(() => { load(base) }, [])

  async function upload(list: FileList | null) {
    if (!list || list.length === 0 || busy) return
    const files = Array.from(list)
    const failed: string[] = []
    setBusy(true)

    for (const [i, file] of files.entries()) {
      setStatus(`Indexing ${file.name} (${i + 1}/${files.length})...`)
      const form = new FormData()
      form.append('file', file)
      try {
        const r = await fetch(`/api/kb/${base}`, { method: 'POST', body: form })
        if (!r.ok) {
          const err = await r.json().catch(() => null)
          failed.push(err?.message ? `${file.name} (${err.message})` : file.name)
        }
      } catch {
        failed.push(file.name)
      }
    }

    setBusy(false)
    setStatus(failed.length ? `Failed: ${failed.join(', ')}` : 'Done.')
    load(base)
  }

  async function remove(doc: KbDocument) {
    if (!confirm(`Remove "${doc.name}" from Knowledge? The AI will stop using it.`)) return
    await fetch(`/api/kb/${base}/${doc.id}`, { method: 'DELETE' })
    load(base)
  }

  async function removeAll() {
    if (!confirm('Remove ALL documents from Knowledge? This cannot be undone.')) return
    await fetch(`/api/kb/${base}`, { method: 'DELETE' })
    load(base)
  }

  const totalChunks = docs.reduce((sum, d) => sum + d.chunks, 0)

  return (
    <div className="kb">
      <div className="kb-header">
        {docs.length > 0 && (
          <button className="kb-clear" onClick={removeAll} disabled={busy}>Remove all</button>
        )}
      </div>

      <label
        className={`kb-drop ${busy ? 'busy' : ''}`}
        onDragOver={e => e.preventDefault()}
        onDrop={e => { e.preventDefault(); upload(e.dataTransfer.files) }}
      >
        <input
          type="file"
          multiple
          hidden
          accept=".pdf,.txt,.md,.csv,.log,.json,.xml"
          onChange={e => { upload(e.target.files); e.target.value = '' }}
        />
        {busy ? status : 'Click or drop files to add to the knowledge base'}
      </label>

      {!busy && status && <div className="kb-status">{status}</div>}

      <div className="kb-summary">
        {docs.length} document{docs.length === 1 ? '' : 's'} · {totalChunks} chunks the AI can search
      </div>

      <div className="kb-list">
        {docs.length === 0 && <div className="kb-empty">Nothing here yet.</div>}
        {docs.map(d => (
          <div key={d.id} className="kb-doc">
            <div className="kb-doc-header">
              <strong>{d.name}</strong>
              <div className="kb-doc-actions">
                <a href={`/api/kb/${base}/${d.id}/file`} target="_blank" rel="noreferrer">view</a>
                <button onClick={() => remove(d)} disabled={busy}>remove</button>
              </div>
            </div>
            <small>
              {d.chunks} chunks · {new Date(d.createdAt).toLocaleString('en-US')}
            </small>
            <code className="kb-hash">SHA-256: {d.sha256}</code>
          </div>
        ))}
      </div>
    </div>
  )
}
