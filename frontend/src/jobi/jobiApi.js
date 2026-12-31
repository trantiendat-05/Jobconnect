import { api } from '../api';

const root = '/ai/conversations';
export const jobiApi = {
  list: (page = 0, options) => api.get(`${root}?page=${page}&size=20`, options),
  create: options => api.post(root, undefined, options),
  remove: (id, options) => api.delete(`${root}/${id}`, options),
  removeAll: options => api.delete(root, options),
  messages: (id, page = 0, options) => api.get(`${root}/${id}/messages?page=${page}&size=20`, options),
  send: (id, body, options) => api.post(`${root}/${id}/messages`, body, options),
  turn: (id, requestId, options) => api.get(`${root}/${id}/turns/${requestId}`, options),
};
