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

type Provider = 'local' | 'cloud'
type AIConfig = { defaultProvider: Provider; providers: Provider[]; cloudConfigured: boolean }
type Msg = {
    role: 'user' | 'assistant'
    content: string
    sources?: Source[]
    provider?: Provider
    model?: string
}

const STORAGE_KEY = 'meratan-ai-chat'
const PROVIDER_KEY = 'meratan-ai-provider'
const DOCUMENTS_KEY = 'meratan-ai-use-documents'

function loadUseDocuments(): boolean {
    try {
        return localStorage.getItem(DOCUMENTS_KEY) === 'true'
    } catch {
        return false
    }
}

function loadProvider(): Provider {
    try {
        return localStorage.getItem(PROVIDER_KEY) === 'cloud' ? 'cloud' : 'local'
    } catch {
        return 'local'
    }
}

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
    const [provider, setProvider] = useState<Provider>(loadProvider)
    const [config, setConfig] = useState<AIConfig | null>(null)
    const [settingsError, setSettingsError] = useState('')
    const [settingsLoading, setSettingsLoading] = useState(true)
    const [settingsVersion, setSettingsVersion] = useState(0)
    const [useDocuments, setUseDocuments] = useState(loadUseDocuments)
    const [error, setError] = useState('')
    const [tab, setTab] = useState('chat')
    const endRef = useRef<HTMLDivElement>(null)

    useEffect(() => {
        const controller = new AbortController()
        let retry: ReturnType<typeof setTimeout> | undefined
        async function loadConfig() {
            setSettingsLoading(true)
            try {
                const response = await fetch('/api/chat/config', { signal: controller.signal })
                if (response.status === 404) throw new Error('Restart the backend to load the updated AI providers. Reconnecting automatically…')
                if (!response.ok) throw new Error()
                const data: AIConfig = await response.json()
                if (!Array.isArray(data.providers) || typeof data.cloudConfigured !== 'boolean') throw new Error()
                const selected = loadProvider()
                setProvider(data.providers.includes(selected) ? selected : data.defaultProvider)
                setConfig(data)
                setSettingsError('')
            } catch (failure) {
                if (!controller.signal.aborted) {
                    setSettingsError(failure instanceof Error && failure.message
                        ? failure.message : 'Could not connect to the backend. Reconnecting automatically…')
                    retry = setTimeout(loadConfig, 3000)
                }
            } finally {
                if (!controller.signal.aborted) setSettingsLoading(false)
            }
        }
        loadConfig()
        return () => {
            controller.abort()
            clearTimeout(retry)
        }
    }, [settingsVersion])

    useEffect(() => {
        endRef.current?.scrollIntoView({ behavior: 'smooth' })
    }, [msgs, loading])

    function selectProvider(selected: Provider) {
        setProvider(selected)
        setError('')
        try {
            localStorage.setItem(PROVIDER_KEY, selected)
        } catch { }
    }

    function selectDocuments(enabled: boolean) {
        setUseDocuments(enabled)
        setError('')
        try {
            localStorage.setItem(DOCUMENTS_KEY, String(enabled))
        } catch { }
    }

    const providerAvailable = config !== null && config.providers.includes(provider)
        && (provider === 'local' || config.cloudConfigured)

    async function send() {
        if (!text.trim() || loading || !providerAvailable) return
        const next: Msg[] = [...msgs, { role: 'user', content: text.trim() }]
        setMsgs(next)
        saveMsgs(next)
        setText('')
        setLoading(true)
        setError('')
        try {
            const r = await fetch('/api/chat', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    messages: next.map(({ role, content }) => ({ role, content })),
                    provider,
                    useDocuments,
                }),
            })
            if (!r.ok) {
                const failure = await r.json().catch(() => null)
                throw new Error(failure?.message || failure?.detail || 'The selected AI could not answer. Try again.')
            }
            const final = [...next, await r.json()]
            setMsgs(final)
            saveMsgs(final)
        } catch (failure) {
            setError(failure instanceof Error ? failure.message : 'Could not reach the selected AI.')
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
                    <div className="ai-provider-bar">
                        <div className="ai-provider-buttons" role="group" aria-label="AI provider">
                            <button
                                type="button"
                                className={provider === 'local' ? 'active' : ''}
                                aria-pressed={provider === 'local'}
                                disabled={loading || !config?.providers.includes('local')}
                                onClick={() => selectProvider('local')}
                            >Local (Ollama)</button>
                            <button
                                type="button"
                                className={provider === 'cloud' ? 'active' : ''}
                                aria-pressed={provider === 'cloud'}
                                disabled={loading || !config?.providers.includes('cloud') || !config.cloudConfigured}
                                onClick={() => selectProvider('cloud')}
                            >Cloud (Groq)</button>
                        </div>
                        <p className="ai-provider-note">
                            {!config ? settingsError ? 'AI connection unavailable.' : 'Loading AI settings…' : provider === 'cloud'
                                ? useDocuments
                                    ? 'Groq is active. Your question, recent conversation and retrieved passages are sent to Groq.'
                                    : 'Groq is active. Your question and recent conversation are sent to Groq. Documents are not searched.'
                                : 'Ollama is active. Messages are processed by your configured Ollama server.'}
                            {config && !config.cloudConfigured && config.providers.includes('cloud')
                                && ' Groq is unavailable until its API key is configured.'}
                        </p>
                        {settingsError && (
                            <div className="ai-settings-error" role="alert">
                                <span>{settingsError}</span>
                                <button type="button" disabled={settingsLoading}
                                    onClick={() => setSettingsVersion(value => value + 1)}>Try again</button>
                            </div>
                        )}
                        <label className="ai-documents-option">
                            <input type="checkbox" checked={useDocuments} disabled={loading}
                                onChange={event => selectDocuments(event.target.checked)} />
                            Use documents
                            <span>{useDocuments
                                ? 'Document search is on and requires Ollama.'
                                : 'Document search is off. Your indexed documents will not be consulted.'}</span>
                        </label>
                    </div>
                    <div className="ai-msgs">
                        {msgs.length === 0 && (
                            <div className="ai-empty">Asking</div>
                        )}
                        {msgs.map((m, i) => (
                            <div key={i} className={`ai-msg ${m.role}`}>
                                {m.content}
                                {m.role === 'assistant' && m.provider && (
                                    <div className="ai-reply-provider">
                                        {m.provider === 'cloud' ? 'Groq' : 'Ollama'}{m.model ? ` · ${m.model}` : ''}
                                    </div>
                                )}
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
                        {loading && <div className="ai-msg assistant">{provider === 'cloud' ? 'Groq' : 'Ollama'} is thinking...</div>}
                        <div ref={endRef} />
                    </div>

                    {error && <div className="ai-error" role="alert">{error}</div>}
                    <div className="ai-input">
                        <textarea
                            value={text}
                            placeholder="Type your question..."
                            onChange={e => setText(e.target.value)}
                            onKeyDown={e => {
                                if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); send() }
                            }}
                        />
                        <button onClick={send} disabled={loading || !providerAvailable || !text.trim()}>Send</button>
                    </div>
                </>
            )}

            {tab === 'knowledge' && <KnowledgeBase />}
        </div>
    </div>
)
}
