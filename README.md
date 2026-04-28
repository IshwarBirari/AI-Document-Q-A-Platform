# DocQA — AI Document Q&A Platform

A full-stack RAG-based platform where users upload PDFs and ask questions using AI.
Uses **Groq (free)** for LLM and **HuggingFace sentence-transformers (free/local)** for embeddings.

## Tech Stack

- **Frontend**: React 18, React Router, Axios, React Dropzone
- **Backend**: Spring Boot 3, Spring Security, JWT, Spring Data JPA
- **RAG Service**: Python, Flask, LangChain, FAISS, Groq (llama-3.1-8b-instant), HuggingFace Embeddings
- **Database**: PostgreSQL 16
- **Infrastructure**: Docker, Docker Compose

---

## Quick Start (3 steps)

### Step 1 — Get your FREE Groq API key

1. Go to https://console.groq.com
2. Sign up (free, no credit card)
3. Click "API Keys" → "Create API Key"
4. Copy the key (starts with `gsk_...`)

### Step 2 — Paste it in `.env`

Open the `.env` file and replace the placeholder:

```
GROQ_API_KEY=gsk_your-actual-key-here
```

### Step 3 — Run everything

```bash
docker-compose up --build
```

First build takes ~5 minutes. Open the app at: **http://localhost:3000**

> Note: The RAG service downloads the embedding model (~90MB) on first startup.
> You'll see "Loading embedding model..." in the logs — wait for "Embedding model loaded." before uploading PDFs.

---

## How to Use

1. Register at http://localhost:3000/register
2. Upload any PDF from the dashboard
3. Wait for "READY" status (10-20 seconds)
4. Click the document → start asking questions

---

## Project Structure

```
doc-qa-platform/
├── frontend/              React app (Login, Register, Dashboard, Chat)
├── backend/               Spring Boot API (Auth, Upload, Chat history)
├── rag-service/           Python Flask + LangChain + FAISS + Groq
├── docker-compose.yml
└── .env                   ← Put your Groq API key here
```

---

## Stopping the app

```bash
docker-compose down
```

Delete database + uploads too:
```bash
docker-compose down -v
```

---

## Troubleshooting

**RAG service fails**: Double-check your `GROQ_API_KEY` in `.env`

**Backend can't connect to DB**: Wait 15 seconds, then:
```bash
docker-compose restart backend
```

**Port conflict**: Change ports in `docker-compose.yml` (e.g. `"3001:3000"`)
