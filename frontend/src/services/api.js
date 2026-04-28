import axios from 'axios';

const API = axios.create({ baseURL: process.env.REACT_APP_API_URL || 'http://localhost:8080' });

API.interceptors.request.use(config => {
  const token = localStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

API.interceptors.response.use(
  res => res,
  err => {
    if (err.response?.status === 401) {
      localStorage.clear();
      window.location.href = '/login';
    }
    return Promise.reject(err);
  }
);

export const authAPI = {
  register: (data) => API.post('/api/auth/register', data),
  login: (data) => API.post('/api/auth/login', data),
};

export const documentAPI = {
  upload: (file) => {
    const form = new FormData();
    form.append('file', file);
    return API.post('/api/documents/upload', form, {
      headers: { 'Content-Type': 'multipart/form-data' }
    });
  },
  list: () => API.get('/api/documents'),
  get: (id) => API.get(`/api/documents/${id}`),
  delete: (id) => API.delete(`/api/documents/${id}`),
};

export const chatAPI = {
  ask: (docId, question) => API.post(`/api/chat/${docId}`, { question }),
  history: (docId) => API.get(`/api/chat/${docId}/history`),
};

export default API;
