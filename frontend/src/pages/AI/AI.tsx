import { useEffect, useRef, useState } from 'react'
import Tabs, { type Tab } from '../../components/Tabs/Tabs'
import './AI.css'
import { MessageSquare, Library } from 'lucide-react'
import KnowledgeBase from './KnowledgeBase'

type Source = {
    id: string
    base: 'knowledge' | 'evidence'
    document: string
    sha256: string
    location: string
    score: number
}

type Msg = { role: 'user' | 'assistant'; content: string; sources?: Source[] }

const STORAGE_KEY = 'meratan-ai-chat'

const tabs: Tab[] = [
    { id: 'chat', label: 'Chat', icon: MessageSquare },
    { id: 'knowledge', label: 'Knowledge base', icon: Library },
]

function loadMsgs(): Msg[] {
    try {
        return JSON.parse(localStorage.getItem(STORAGE_KEY) || '[]')
    } catch {
        return []
    }
}

function saveMsgs(msgs: Msg[]) {
    try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(msgs))
    } catch { }
}

export default function AI() {
    const [msgs, setMsgs] = useState<Msg[]>(loadMsgs)
    const [text, setText] = useState('')
    const [loading, setLoading] = useState(false)
    const [tab, setTab] = useState('chat')
    const endRef = useRef<HTMLDivElement>(null)

    useEffect(() => {
        endRef.current?.scrollIntoView({ behavior: 'smooth' })
    }, [msgs, loading])

    async function send() {
        if (!text.trim() || loading) return
        const next: Msg[] = [...msgs, { role: 'user', content: text.trim() }]
        setMsgs(next)
        saveMsgs(next)
        setText('')
        setLoading(true)
        try {
            const r = await fetch('/api/chat', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ messages: next }),
            })
            if (!r.ok) throw new Error()
            const final = [...next, await r.json()]
            setMsgs(final)
            saveMsgs(final)
        } catch {
            const final: Msg[] = [...next, { role: 'assistant', content: 'Error: could not reach the AI.' }]
            setMsgs(final)
            saveMsgs(final)
        } finally {
            setLoading(false)
        }
    }

    return (
    <div className="workspace-page">

        <div className="ai">
            <div className="ai-top">
                <Tabs tabs={tabs} currentTab={tab} onReplace={setTab} />
            </div>

            {tab === 'chat' && (
                <>
                    <div className="ai-msgs">
                        {msgs.length === 0 && (
                            <div className="ai-empty">Asking</div>
                        )}
                        {msgs.map((m, i) => (
                            <div key={i} className={`ai-msg ${m.role}`}>
                                {m.content}
                                {m.sources && m.sources.length > 0 && (
                                    <div className="ai-sources">
                                        {m.sources.map(s => (
                                            <div key={s.id} className={`ai-source ${s.base}`} title={`SHA-256: ${s.sha256}`}>
                                                [{s.id}] {s.document} · {s.location}
                                            </div>
                                        ))}
                                    </div>
                                )}
                            </div>
                        ))}
                        {loading && <div className="ai-msg assistant">Thinking...</div>}
                        <div ref={endRef} />
                    </div>

                    <div className="ai-input">
                        <textarea
                            value={text}
                            placeholder="Type your question..."
                            onChange={e => setText(e.target.value)}
                            onKeyDown={e => {
                                if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send() }
                            }}
                        />
                        <button onClick={send} disabled={loading}>Send</button>
                    </div>
                </>
            )}

            {tab === 'knowledge' && <KnowledgeBase />}
        </div>
    </div>
)
}
