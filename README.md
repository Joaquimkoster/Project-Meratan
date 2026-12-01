# MERATAN

> Digital Investigation and Cybersecurity Platform

**Meratan** is a platform for digital investigation and forensic analysis, built to support forensic examiners and police teams. It stores investigation data on the backend machine and uses Ollama for document embeddings and local AI inference, with optional Groq cloud inference. Ollama can run on the same machine or on a configured network host.

**Core principle:** AI helps interpret information, but it never replaces evidence, chain of custody, or human validation.

> Undergraduate thesis project, under development. Current API version: **0.0.1**.

## Current features

- **Home:** displays the backend connection status and API version.
- **Forensic Analysis → File Analysis:** provides notes and file uploads in the same workspace. Notes support creation, listing, and deletion. Uploaded files include their original name, size, upload date, and SHA-256 hash, with image previews and links to open or download originals.
- **AI → Knowledge base:** uploads and indexes PDF and UTF-8 text documents, including `.txt`, `.md`, `.csv`, `.log`, `.json`, and `.xml`. Displays document hashes, indexed passage counts, and original files; supports individual and bulk removal.
- **AI → Chat:** retrieves relevant passages from the `knowledge` and `evidence` bases locally, then calls the selected provider: **Local (Ollama)** or **Cloud (Groq)**. Messages with fewer than three words skip retrieval; retrieved passages must score at least `0.50`. The active button and provider choice persist in the browser; each answer identifies its provider and model. Providers are never switched automatically on failure. The prompt requests English answers, source citations such as `[K1]` and `[E1]`, and a distinction between facts and hypotheses when analyzing evidence. Simple conversations and general questions use a normal response format. Returned sources include the document name, location, hash, and similarity score. Chat history is stored in the browser's local storage.
- **Clear analysis:** after confirmation, **Delete all** removes notes, uploaded files, and the indexed `evidence` base. The `knowledge` base and browser chat history are retained.
- **Persistence:** an embedded H2 database stores metadata, notes, document passages, and embeddings. Original files are stored separately on disk. Flyway applies database migrations on startup.

Files uploaded in **Forensic Analysis** are stored through `/api/files`; this does not automatically index them for AI retrieval. The `evidence` base currently accepts indexed uploads through the API. The knowledge base interface manages the `knowledge` base.

## Current limitations and roadmap

The current version has no authentication or separation by case. Document indexing supports text extraction from PDFs and UTF-8 files; OCR and image text extraction are not implemented. AI answers depend on the configured models and retrieved passages and require human review.

Planned capabilities include:

- Case management, investigators, scope, authorization, and history.
- Formal chain of custody and read-only evidence preservation.
- Forensic processing of operating system logs, memory, network traffic, browsers, and malware.
- Event timelines and technical and executive reports.
- Installable workstation packages (`.deb`, `.msi`) and a portable **Meratan Collector**.

## Tech stack

| Component | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4.2.0, Spring Data JPA, Bean Validation |
| Database | H2, Flyway |
| Document extraction | Apache PDFBox 3.0.3, UTF-8 text parsing |
| AI | Ollama chat and embedding APIs; optional Groq chat completions API |
| Frontend | React, TypeScript, Vite, Lucide React |
| Build | Maven Wrapper, npm |

## Project structure

```text
meratan/
├── Docs/
│   └── README.md
├── backend/
│   ├── mvnw
│   ├── mvnw.cmd
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/br/com/meratan/
│       │   │   ├── BackendApplication.java
│       │   │   ├── HealthController.java
│       │   │   ├── ai/
│       │   │   ├── files/
│       │   │   ├── forensic/
│       │   │   ├── knowledge/
│       │   │   └── note/
│       │   └── resources/
│       │       ├── application.properties
│       │       └── db/migration/
│       └── test/java/br/com/meratan/
└── frontend/
    ├── index.html
    ├── package.json
    ├── vite.config.ts
    ├── tsconfig.json
    └── src/
        ├── main.tsx
        ├── App.tsx
        ├── components/
        └── pages/
            ├── AI/
            ├── ForensicAnalysis/
            └── Home/
```

## Requirements

| Tool | Requirement | Check |
|---|---|---|
| Java JDK | 25 | `java -version` |
| Maven | Included through Maven Wrapper | `./mvnw -v` from `backend/` |
| Node.js and npm | Node.js `^20.19.0 \|\| >=22.12.0` | `node -v` and `npm -v` |
| Ollama | Reachable server with chat and embedding models installed, for AI features | `ollama list` on the Ollama host |

Initial dependency installation and model downloads require internet access. Notes and file storage can be used without Ollama; document indexing, semantic search, and chat require it.

## Run locally

### 1. Prepare Ollama

Start Ollama on the machine that will serve the models:

```bash
ollama serve
```

If Ollama is already running as a service, use that instance. In another terminal on the Ollama host, download the models configured in the project:

```bash
ollama pull huihui_ai/qwen3.5-abliterated:4b
ollama pull bge-m3
```

Configure `backend/src/main/resources/application.properties` to match that server. For Ollama on the same machine as the backend, use:

```properties
ollama.url=http://127.0.0.1:11434
ollama.model=huihui_ai/qwen3.5-abliterated:4b
ollama.embed-model=bge-m3
```

The checked-in Ollama URL points to a LAN host. Set it to the address of your own Ollama server, or override it with the `OLLAMA_URL` environment variable. After changing the embedding model, delete and upload indexed documents again so their embeddings match the new model.

To enable cloud answers, copy `backend/.env.example` to `backend/.env` and set `GROQ_API_KEY` to your Groq API key. The backend automatically imports this file when started from `backend/`; use unquoted `KEY=value` entries. `.env` is ignored by Git. Never put the key in frontend code or a `VITE_` variable. Restart the backend after changing this file.

`AI_MODE=hybrid` enables both provider buttons, with Local selected initially. The browser remembers the user's explicit selection across reloads. `AI_MODE=local` or `AI_MODE=cloud` restricts the available provider. `GROQ_MODEL` overrides the configured cloud model (`qwen/qwen3.8-27b`); see [Groq's available models](https://console.groq.com/docs/models). `GROQ_MAX_COMPLETION_TOKENS` sets the output token budget (default `400`); keep it within your account's model limits. Without a key, the Groq button is disabled and local answers still work.

When Cloud is selected, the question, recent conversation, and any retrieved document passages are sent to Groq. Original uploads and embeddings remain on the configured local backend/Ollama infrastructure. **Use documents** is off initially, so Groq can answer even when Ollama is unavailable. Enable it to consult indexed documents; this requires Ollama in both modes and a search failure stops the request. The browser remembers this choice, and the interface and prompt make the absence of document retrieval explicit. API requests that omit `useDocuments` retain document retrieval for compatibility. The provider controls automatically reconnect if the backend is unavailable; a missing configuration route indicates that the backend needs restarting after an update.

### 2. Start the backend

From the repository root:

```bash
cd backend
./mvnw spring-boot:run
```

On Windows, use `mvnw.cmd spring-boot:run` instead.

The backend listens at **http://127.0.0.1:8080**. Check it with:

```bash
curl http://127.0.0.1:8080/api/health
```

Expected response:

```json
{"status":"ok","version":"0.0.1"}
```

Always start the backend from `backend/` so the relative database and file paths stay consistent.

### 3. Start the frontend

In a separate terminal, from the repository root:

```bash
cd frontend
npm ci
npm run dev
```

Open **http://localhost:5173** and select a page in the sidebar. During development, Vite forwards `/api` requests to `http://127.0.0.1:8080`.

Press `Ctrl+C` in each foreground process terminal to stop it.

## Data storage

| Location | Contents |
|---|---|
| `backend/data/meratan.mv.db` | H2 database: notes, file metadata, indexed documents, passages, and embeddings |
| `backend/uploads/` | Original files uploaded through Forensic Analysis |
| `backend/kb-files/` | Originals uploaded to the knowledge or evidence base |
| Browser local storage, key `meratan-ai-chat` | Chat history |

Uploads are limited to **500 MB per file and per multipart request**. The database and `kb-files/` directory are excluded from Git; `uploads/` currently has no dedicated ignore rule.

## Build and verification

From `frontend/`:

```bash
npm run build
npx tsc --noEmit
```

The frontend build is written to `frontend/dist/`.

From `backend/`:

```bash
./mvnw test
./mvnw verify
```

The backend package is written to `backend/target/`. The frontend and backend are built separately; the development proxy is configured in Vite.

See the [development guide](Docs/README.md) for API endpoints, request examples, configuration, and database migrations.

## Author

**Joaquim Köster**
