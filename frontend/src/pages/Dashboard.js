import { useState, useEffect, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { useDropzone } from 'react-dropzone';
import { documentAPI } from '../services/api';
import { useAuth } from '../services/AuthContext';
import styles from './Dashboard.module.css';

export default function Dashboard() {
  const [documents, setDocuments] = useState([]);
  const [uploading, setUploading] = useState(false);
  const [uploadProgress, setUploadProgress] = useState('');
  const [error, setError] = useState('');
  const { user, logout } = useAuth();
  const navigate = useNavigate();

  const fetchDocs = async () => {
    try {
      const res = await documentAPI.list();
      setDocuments(res.data);
    } catch { }
  };

  useEffect(() => { fetchDocs(); }, []);

  const onDrop = useCallback(async (accepted) => {
    const file = accepted[0];
    if (!file) return;
    setError('');
    setUploading(true);
    setUploadProgress('Uploading and indexing your PDF...');
    try {
      await documentAPI.upload(file);
      setUploadProgress('Done! Document indexed successfully.');
      await fetchDocs();
      setTimeout(() => setUploadProgress(''), 3000);
    } catch (err) {
      setError(err.response?.data?.error || 'Upload failed');
    } finally {
      setUploading(false);
    }
  }, []);

  const { getRootProps, getInputProps, isDragActive } = useDropzone({
    onDrop,
    accept: { 'application/pdf': ['.pdf'] },
    maxFiles: 1,
    disabled: uploading
  });

  const handleDelete = async (e, id) => {
    e.stopPropagation();
    if (!window.confirm('Delete this document and its chat history?')) return;
    await documentAPI.delete(id);
    setDocuments(docs => docs.filter(d => d.id !== id));
  };

  const statusBadge = (status) => {
    const map = { READY: styles.badgeReady, PROCESSING: styles.badgeProcessing, ERROR: styles.badgeError };
    return <span className={`${styles.badge} ${map[status] || ''}`}>{status}</span>;
  };

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div className={styles.brand}>📄 <span>DocQA</span></div>
        <div className={styles.userInfo}>
          <span>👋 {user?.fullName}</span>
          <button className={styles.logoutBtn} onClick={logout}>Logout</button>
        </div>
      </header>

      <main className={styles.main}>
        <div className={styles.uploadSection}>
          <h2>Upload a PDF Document</h2>
          <p>Upload any PDF and ask questions about its content using AI</p>

          <div {...getRootProps()} className={`${styles.dropzone} ${isDragActive ? styles.active : ''} ${uploading ? styles.disabled : ''}`}>
            <input {...getInputProps()} />
            {uploading ? (
              <div className={styles.uploadingState}>
                <div className={styles.spinner} />
                <p>{uploadProgress}</p>
              </div>
            ) : isDragActive ? (
              <p>Drop your PDF here...</p>
            ) : (
              <>
                <div className={styles.uploadIcon}>📤</div>
                <p><strong>Drag & drop a PDF</strong> or click to browse</p>
                <span>Max 50MB</span>
              </>
            )}
          </div>

          {error && <div className={styles.error}>{error}</div>}
        </div>

        <div className={styles.docsSection}>
          <h2>Your Documents <span className={styles.count}>{documents.length}</span></h2>
          {documents.length === 0 ? (
            <div className={styles.empty}>
              <p>📂</p>
              <p>No documents yet. Upload a PDF to get started.</p>
            </div>
          ) : (
            <div className={styles.docGrid}>
              {documents.map(doc => (
                <div key={doc.id} className={styles.docCard}
                     onClick={() => doc.status === 'READY' && navigate(`/chat/${doc.id}`)}>
                  <div className={styles.docIcon}>📄</div>
                  <div className={styles.docInfo}>
                    <h3 title={doc.fileName}>{doc.fileName}</h3>
                    <div className={styles.docMeta}>
                      {statusBadge(doc.status)}
                      {doc.pageCount && <span>{doc.pageCount} pages</span>}
                      {doc.chunkCount && <span>{doc.chunkCount} chunks</span>}
                    </div>
                    <p className={styles.docDate}>{new Date(doc.uploadedAt).toLocaleDateString()}</p>
                  </div>
                  <button className={styles.deleteBtn} onClick={(e) => handleDelete(e, doc.id)}>🗑️</button>
                </div>
              ))}
            </div>
          )}
        </div>
      </main>
    </div>
  );
}
