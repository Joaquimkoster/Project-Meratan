## versao 0.0.1

ambiente e comandos

- requisitos: java 25, node.js `^20.19.0 || >=22.12.0`, npm e ollama para a ia. maven incluido pelo wrapper. primeiras instalacoes e downloads de modelos precisam de internet.
- servidor: dentro de `backend/`, execute `./mvnw spring-boot:run`. no windows, use `mvnw.cmd spring-boot:run`.
- interface: dentro de `frontend/`, execute `npm ci` na primeira vez e `npm run dev` para iniciar. mantenha servidor e interface em terminais separados.
- verificacao: dentro de `frontend/`, execute `npm run build` e `npx tsc`. dentro de `backend/`, execute `./mvnw test` ou `./mvnw verify` para testar e empacotar.
- saidas: interface em `frontend/dist/` e pacote java em `backend/target/`. os dois sao compilados separadamente. encerre os processos com `ctrl+c`.

urls e configuracao

| servico | endereco |
|---|---|
| interface | `http://localhost:5173` por padrao |
| servidor | `http://127.0.0.1:8080` |
| verificar conexao | `http://127.0.0.1:8080/api/health` |
| ollama configurado | `http://192.168.0.64:11434` |
| ollama na mesma maquina | `http://127.0.0.1:11434` |

- configuracao do servidor, banco, limite de envio e ia: `backend/src/main/resources/application.properties`.
- proxy da interface: `frontend/vite.config.ts`; encaminha `/api` para `http://127.0.0.1:8080`. ajuste se mudar o endereco do servidor.
- ia: `ollama.url` define o servidor, `ollama.model` define o modelo de conversa e `ollama.embed-model` define o modelo de vetores. ajuste a url para a sua maquina ou servidor de rede.
- no computador do ollama, inicie com `ollama serve` se o servico ainda nao estiver ativo. em outro terminal, baixe os modelos com `ollama pull huihui_ai/qwen3.5-abliterated:4b` e `ollama pull bge-m3`.
- o servidor usa as rotas `/api/chat` e `/api/embed` do ollama. notas e arquivos funcionam sem ele; indexacao, busca e conversa com ia dependem dele. ao trocar o modelo de vetores, exclua e envie novamente os documentos indexados.

rotas da api

adicione as rotas abaixo a `http://127.0.0.1:8080`. `{id}` e o identificador do registro; `{base}` aceita `knowledge` para conhecimento ou `evidence` para evidencias.

| metodo | rota | funcao |
|---|---|---|
| get | `/api/health` | verificar conexao e versao |
| get | `/api/notes` | listar notas da mais recente para a mais antiga |
| post | `/api/notes` | criar nota |
| delete | `/api/notes/{id}` | excluir nota |
| delete | `/api/forensic` | excluir todas as notas |
| get | `/api/files` | listar arquivos do mais recente para o mais antigo |
| post | `/api/files` | armazenar arquivo e calcular sha-256 |
| get | `/api/files/{id}` | abrir imagem ou pdf; baixar outros tipos, incluindo svg |
| delete | `/api/files/{id}` | excluir arquivo e registro |
| delete | `/api/files` | excluir todos os arquivos e registros |
| post | `/api/kb/{base}` | enviar documento e indexar trechos |
| get | `/api/kb/{base}` | listar documentos indexados |
| get | `/api/kb/{base}/search?q=texto&k=4` | buscar trechos por similaridade |
| get | `/api/kb/{base}/{id}/file` | abrir documento original |
| delete | `/api/kb/{base}/{id}` | excluir documento, trechos e original |
| delete | `/api/kb/{base}` | limpar a base selecionada |
| post | `/api/chat` | conversar com a ia usando fontes das duas bases |

- conexao: retorna `{"status":"ok","version":"0.0.1"}`.
- criar nota: envie json `{"title":"titulo","content":"conteudo"}`. ambos obrigatorios e nao podem conter apenas espacos; limites no banco: 200 e 10000 caracteres. criacao retorna `201`; exclusao de nota ou de todas as notas retorna `204`.
- enviar arquivo ou documento: formulario multipart com campo `file`; limite de 500 mb por arquivo e por requisicao. indexacao aceita pdf e texto utf-8, como `.txt`, `.md`, `.csv`, `.log`, `.json` e `.xml`; sem ocr ou extracao de texto de imagens.
- busca: `q` e a pergunta; `k` e a quantidade maxima de trechos, padrao `4`, sempre maior que zero.
- conversa: envie json `{"messages":[{"role":"user","content":"sua pergunta"}]}`. a lista deve terminar com a pergunta do usuario. a resposta inclui `role`, `content` e `sources`, com documento, localizacao, hash e pontuacao. a ia esta configurada para responder em ingles.

caminhos para desenvolver

| caminho | conteudo |
|---|---|
| `backend/src/main/java/br/com/meratan/` | aplicacao e verificacao de conexao |
| subpastas `note/`, `files/` e `forensic/` nesse diretorio | notas, armazenamento de arquivos e limpeza de notas |
| subpastas `knowledge/` e `ai/` nesse diretorio | extracao, indexacao, busca, integracao com ollama e regras da conversa |
| `backend/src/main/resources/db/migration/` | migracoes flyway de notas, arquivos, documentos e trechos |
| `backend/src/test/java/br/com/meratan/` | testes do servidor |
| `backend/pom.xml` | dependencias e versao do java |
| `backend/.mvn/wrapper/maven-wrapper.properties` | versao e download do maven |
| `frontend/src/pages/` | paginas e funcionalidades da interface |
| `frontend/src/components/` | menu lateral e abas |
| `frontend/src/index.css` | estilos globais; estilos das paginas ficam junto delas |
| `frontend/package.json` e `frontend/tsconfig.json` | dependencias, comandos e configuracao typescript |

dados e comportamento importante

- execute o servidor sempre dentro de `backend/`: os caminhos de armazenamento sao relativos a esse diretorio.
- banco: `backend/data/meratan.mv.db`, conexao `jdbc:h2:file:./data/meratan`, usuario `sa`, senha vazia. guarda notas, metadados, trechos e vetores; migracoes executadas automaticamente ao iniciar.
- originais: arquivos comuns em `backend/uploads/`; documentos indexados em `backend/kb-files/`. banco e `kb-files/` ficam fora do git; `uploads/` ainda nao tem regra propria de exclusao.
- conversa: historico no armazenamento local do navegador, chave `meratan-ai-chat`.
- enviar em `/api/files` apenas armazena o arquivo; para a ia consultar evidencias, envie tambem em `/api/kb/evidence`. a tela da base de conhecimento gerencia somente `knowledge`.
- excluir tudo na analise forense pede confirmacao e chama `/api/forensic`, `/api/files` e `/api/kb/evidence`. preserva conhecimento e historico da conversa; as tres chamadas nao formam uma unica transacao.
- estado atual: inicio, notas, arquivos, base de conhecimento e conversa com ia disponiveis. ainda sem autenticacao, separacao por caso, cadeia de custodia formal, processamento forense, linha do tempo ou relatorios. conclusoes da ia exigem revisao humana.
