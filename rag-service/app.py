import os
import json
import logging
from flask import Flask, request, jsonify, Response, stream_with_context
from flask_cors import CORS
from langchain_community.document_loaders import PyPDFLoader
from langchain.text_splitter import RecursiveCharacterTextSplitter
from langchain_community.vectorstores import FAISS
from langchain_huggingface import HuggingFaceEmbeddings
from langchain_groq import ChatGroq
from langchain.chains import RetrievalQA
from langchain.prompts import PromptTemplate

logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

app = Flask(__name__)
CORS(app)

UPLOAD_DIR = os.environ.get("UPLOAD_DIR", "/app/uploads")
os.makedirs(UPLOAD_DIR, exist_ok=True)

# Free local embeddings — no API key needed for this part
logger.info("Loading embedding model (first run may take ~1 minute to download)...")
embeddings = HuggingFaceEmbeddings(
    model_name="all-MiniLM-L6-v2",
    model_kwargs={"device": "cpu"},
    encode_kwargs={"normalize_embeddings": True}
)
logger.info("Embedding model loaded.")

vector_stores = {}

PROMPT_TEMPLATE = """You are a helpful assistant that answers questions based strictly on the provided document context.
If the answer is not found in the context, say "I couldn't find that information in this document."
Always be concise and accurate.

Context:
{context}

Question: {question}

Answer:"""

QA_PROMPT = PromptTemplate(template=PROMPT_TEMPLATE, input_variables=["context", "question"])


def get_llm():
    return ChatGroq(
        model="llama-3.1-8b-instant",
        temperature=0,
        groq_api_key=os.environ.get("GROQ_API_KEY")
    )


@app.route("/health", methods=["GET"])
def health():
    return jsonify({"status": "ok"})


@app.route("/ingest", methods=["POST"])
def ingest():
    try:
        data = request.json
        doc_id = data.get("doc_id")
        pdf_path = data.get("pdf_path")

        if not doc_id or not pdf_path:
            return jsonify({"error": "doc_id and pdf_path are required"}), 400

        if not os.path.exists(pdf_path):
            return jsonify({"error": f"PDF not found at {pdf_path}"}), 404

        logger.info(f"Ingesting document {doc_id} from {pdf_path}")

        loader = PyPDFLoader(pdf_path)
        docs = loader.load()

        splitter = RecursiveCharacterTextSplitter(
            chunk_size=500,
            chunk_overlap=50,
            separators=["\n\n", "\n", ". ", " ", ""]
        )
        chunks = splitter.split_documents(docs)

        if not chunks:
            return jsonify({"error": "Could not extract text from PDF"}), 400

        vector_stores[doc_id] = FAISS.from_documents(chunks, embeddings)
        logger.info(f"Indexed {len(chunks)} chunks for doc {doc_id}")

        return jsonify({"status": "indexed", "doc_id": doc_id, "chunks": len(chunks), "pages": len(docs)})

    except Exception as e:
        logger.error(f"Ingest error: {e}")
        return jsonify({"error": str(e)}), 500


@app.route("/query", methods=["POST"])
def query():
    try:
        data = request.json
        doc_id = data.get("doc_id")
        question = data.get("question")

        if not doc_id or not question:
            return jsonify({"error": "doc_id and question are required"}), 400

        store = vector_stores.get(doc_id)
        if not store:
            return jsonify({"error": "Document not indexed. Please re-upload."}), 404

        qa_chain = RetrievalQA.from_chain_type(
            llm=get_llm(),
            chain_type="stuff",
            retriever=store.as_retriever(search_kwargs={"k": 4}),
            chain_type_kwargs={"prompt": QA_PROMPT}
        )

        result = qa_chain.invoke({"query": question})
        answer = result.get("result", "No answer generated.")

        return jsonify({"answer": answer, "doc_id": doc_id})

    except Exception as e:
        logger.error(f"Query error: {e}")
        return jsonify({"error": str(e)}), 500


@app.route("/query/stream", methods=["POST"])
def query_stream():
    try:
        data = request.json
        doc_id = data.get("doc_id")
        question = data.get("question")

        store = vector_stores.get(doc_id)
        if not store:
            return jsonify({"error": "Document not indexed"}), 404

        retriever = store.as_retriever(search_kwargs={"k": 4})
        relevant_docs = retriever.get_relevant_documents(question)
        context = "\n\n".join([d.page_content for d in relevant_docs])

        from groq import Groq
        client = Groq(api_key=os.environ.get("GROQ_API_KEY"))

        def generate():
            prompt = PROMPT_TEMPLATE.replace("{context}", context).replace("{question}", question)
            stream = client.chat.completions.create(
                model="llama-3.1-8b-instant",
                messages=[{"role": "user", "content": prompt}],
                stream=True
            )
            for chunk in stream:
                delta = chunk.choices[0].delta.content
                if delta:
                    yield f"data: {json.dumps({'token': delta})}\n\n"
            yield "data: [DONE]\n\n"

        return Response(stream_with_context(generate()), mimetype="text/event-stream",
                        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"})

    except Exception as e:
        logger.error(f"Stream query error: {e}")
        return jsonify({"error": str(e)}), 500


@app.route("/delete/<doc_id>", methods=["DELETE"])
def delete_index(doc_id):
    if doc_id in vector_stores:
        del vector_stores[doc_id]
        return jsonify({"status": "deleted", "doc_id": doc_id})
    return jsonify({"error": "Not found"}), 404


if __name__ == "__main__":
    app.run(host="0.0.0.0", port=8000, debug=False)
