# Version 0.0.1

- Environment: Java 25, Spring Boot 4.2.0, React, TypeScript, Vite, and Lucide React. Node.js `^20.19.0 || >=22.12.0`; Maven is included through the wrapper.
- Backend: run `./mvnw spring-boot:run` from `backend/`. Local address: `http://127.0.0.1:8080`.
- Frontend: run `npm ci` and `npm run dev` from `frontend/`. Default address: `http://localhost:5173`.
- Navigation: the sidebar includes `Home` and `Forensic Analysis`. Select `Home` to check the backend connection status; `Forensic Analysis` provides the `File Analysis` and `Notes` tabs.
- Notes: create, list, and delete notes with a title, content, and creation date in `Notes`. Notes are listed newest first and persist in H2.
- Health endpoint: `GET /api/health` returns `{"status":"ok","version":"0.0.1"}`.
- Note endpoints: `GET /api/notes` lists notes; `POST /api/notes` accepts `{"title":"Title","content":"Content"}` and returns the created note with status `201`; `DELETE /api/notes/{id}` deletes a note and returns `204`.
- Validation: title and content are required and cannot contain only whitespace (`@NotBlank`); the database allows up to 200 characters for the title and 10000 for the content.
- Clear analysis: `DELETE /api/forensic` deletes all notes from the database and returns `204`. The `Delete all` button asks for confirmation before calling the endpoint; data is not separated by case or analysis.
- Database: H2 at `backend/data/meratan.mv.db`, username `sa`, empty password. Always start from `backend/` to use the same file; database files are excluded from Git.
- Migration: Flyway runs `backend/src/main/resources/db/migration/V1__create_note.sql` on startup and creates the `notes` table with `id`, `title`, `content`, and `created_at`.
- Configuration: `backend/src/main/resources/application.properties`; the `/api` proxy is configured in `frontend/vite.config.ts`.
- Build: run `npm run build` from `frontend/`; run `./mvnw verify` from `backend/` to test and package the backend.
- Status: the initial interface and notes are available, without authentication. `File Analysis` is still empty; case management, evidence handling, forensic processing, timeline, AI, and reports have not been implemented yet.

## Knowledge base API

The knowledge base endpoints use the English identifiers `knowledge` and `evidence`:

- `POST /api/kb/{base}` uploads and indexes a file using the multipart field `file`.
- `GET /api/kb/{base}` lists indexed documents.
- `GET /api/kb/{base}/search?q=...&k=4` searches the indexed passages.
- `DELETE /api/kb/{base}/{id}` deletes an indexed document.
- `DELETE /api/kb/{base}` clears the selected base.
