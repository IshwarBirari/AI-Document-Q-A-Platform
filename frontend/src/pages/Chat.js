import { useState, useEffect, useRef } from 'react';
import { useParams, useNavigate } from 'react-router-dom';
import { documentAPI, chatAPI } from '../services/api';
import styles from './Chat.module.css';

export default function Chat() {
  const { docId } = useParams();
  const navigate = useNavigate();
  const [doc, setDoc] = useState(null);
  const [messages, setMessages] = useState([]);
  const [question, setQuestion] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const bottomRef = useRef(null);
  const inputRef = useRef(null);

  useEffect(() => {
    const load = async () => {
      try {
        const [docRes, histRes] = await Promise.all([
          documentAPI.get(docId),
          chatAPI.history(docId)
        ]);
        setDoc(docRes.data);
        setMessages(histRes.data.map(m => ([
          { role: 'user', text: m.question, id: m.id + '_q' },
          { role: 'assistant', text: m.answer, id: m.id + '_a' }
        ])).flat());
      } catch {
        navigate('/');
      }
    };
    load();
  }, [docId, navigate]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, loading]);

  const handleAsk = async (e) => {
    e.preventDefault();
    if (!question.trim() || loading) return;
    const q = question.trim();
    setQuestion('');
    setError('');
    setMessages(prev => [...prev, { role: 'user', text: q, id: Date.now() }]);
    setLoading(true);

    try {
      const res = await chatAPI.ask(docId, q);
      setMessages(prev => [...prev, { role: 'assistant', text: res.data.answer, id: Date.now() + 1 }]);
    } catch (err) {
      setError(err.response?.data?.error || 'Failed to get answer');
    } finally {
      setLoading(false);
      inputRef.current?.focus();
    }
  };

  const suggestions = [
    "What is the main topic of this document?",
    "Summarize the key points",
    "What are the conclusions?",
    "List the most important facts"
  ];

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <button className={styles.backBtn} onClick={() => navigate('/')}>← Back</button>
        <div className={styles.docTitle}>
          <span className={styles.docIcon}>📄</span>
          <div>
            <h1>{doc?.fileName || 'Loading...'}</h1>
            {doc && <span>{doc.pageCount} pages · {doc.chunkCount} chunks indexed</span>}
          </div>
        </div>
      </header>

      <div className={styles.chatArea}>
        {messages.length === 0 && !loading && (
          <div className={styles.emptyState}>
            <div className={styles.emptyIcon}>💬</div>
            <h2>Ask anything about this document</h2>
            <p>The AI will answer based strictly on the document content.</p>
            <div className={styles.suggestions}>
              {suggestions.map((s, i) => (
                <button key={i} className={styles.suggestion} onClick={() => setQuestion(s)}>
                  {s}
                </button>
              ))}
            </div>
          </div>
        )}

        {messages.map(msg => (
          <div key={msg.id} className={`${styles.message} ${msg.role === 'user' ? styles.userMsg : styles.aiMsg}`}>
            <div className={styles.avatar}>
              {msg.role === 'user' ? '👤' : '🤖'}
            </div>
            <div className={styles.bubble}>
              {msg.text}
            </div>
          </div>
        ))}

        {loading && (
          <div className={`${styles.message} ${styles.aiMsg}`}>
            <div className={styles.avatar}>🤖</div>
            <div className={`${styles.bubble} ${styles.thinking}`}>
              <span />
              <span />
              <span />
            </div>
          </div>
        )}

        {error && (
          <div className={styles.errorMsg}>{error}</div>
        )}

        <div ref={bottomRef} />
      </div>

      <form className={styles.inputArea} onSubmit={handleAsk}>
        <input
          ref={inputRef}
          type="text"
          value={question}
          onChange={e => setQuestion(e.target.value)}
          placeholder="Ask a question about this document..."
          disabled={loading}
          autoFocus
        />
        <button type="submit" disabled={loading || !question.trim()}>
          {loading ? '...' : '➤'}
        </button>
      </form>
    </div>
  );
}
