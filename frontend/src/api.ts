export type Role = 'CUSTOMER' | 'AGENT';

export type TicketStatus = 'OPEN' | 'IN_PROGRESS' | 'RESOLVED' | 'CLOSED';

export type TicketCategory = 'TECHNICAL' | 'BILLING' | 'ACCOUNT' | 'FEATURE_REQUEST' | 'OTHER';

export type TicketPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT';

export type Sentiment = 'POSITIVE' | 'NEUTRAL' | 'NEGATIVE';

export interface AuthResponse {
  id: string;
  email: string;
  fullName: string;
  role: Role;
}

export interface TicketSummary {
  id: string;
  customerId: string;
  customerName: string;
  subject: string;
  status: TicketStatus;
  createdAt: string;
  updatedAt: string;
}

export interface Ticket {
  id: string;
  customerId: string;
  customerName: string;
  subject: string;
  description: string;
  status: TicketStatus;
  category: TicketCategory | null;
  priority: TicketPriority | null;
  sentiment: Sentiment | null;
  createdAt: string;
  updatedAt: string;
}

export interface Comment {
  id: string;
  authorId: string;
  authorName: string;
  body: string;
  createdAt: string;
}

export type ReplyDraftStatus = 'PENDING' | 'APPROVED';

/** AI-suggested reply draft. Only agents can see it until they approve it. */
export interface ReplyDraft {
  id: string;
  ticketId: string;
  body: string;
  status: ReplyDraftStatus;
  createdAt: string;
}

export interface TicketDetail extends Ticket {
  comments: Comment[];
}

export interface ApiErrorBody {
  timestamp?: string;
  status: number;
  error?: string;
  message?: string;
  path?: string;
  fieldErrors?: Record<string, string>;
}

export class ApiError extends Error {
  status: number;
  fieldErrors: Record<string, string>;

  constructor(status: number, message: string, fieldErrors: Record<string, string> = {}) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch(path, {
    credentials: 'same-origin',
    ...init,
    headers: {
      ...(init.body ? { 'Content-Type': 'application/json' } : {}),
      ...init.headers,
    },
  });

  if (response.status === 204) {
    return undefined as T;
  }

  let body: unknown = null;
  const text = await response.text();
  if (text) {
    try {
      body = JSON.parse(text);
    } catch {
      body = null;
    }
  }

  if (!response.ok) {
    const error = (body ?? {}) as ApiErrorBody;
    throw new ApiError(
      response.status,
      error.message ?? `Request failed (${response.status})`,
      error.fieldErrors ?? {},
    );
  }

  return body as T;
}

export const api = {
  me: () => request<AuthResponse>('/api/auth/me'),

  login: (email: string, password: string) =>
    request<AuthResponse>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    }),

  logout: () => request<void>('/api/auth/logout', { method: 'POST' }),

  listTickets: (status?: TicketStatus) =>
    request<TicketSummary[]>(status ? `/api/tickets?status=${status}` : '/api/tickets'),

  getTicket: (id: string) => request<TicketDetail>(`/api/tickets/${id}`),

  createTicket: (subject: string, description: string) =>
    request<Ticket>('/api/tickets', {
      method: 'POST',
      body: JSON.stringify({ subject, description }),
    }),

  updateStatus: (id: string, status: TicketStatus) =>
    request<Ticket>(`/api/tickets/${id}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status }),
    }),

  addReply: (id: string, body: string) =>
    request<Comment>(`/api/tickets/${id}/comments`, {
      method: 'POST',
      body: JSON.stringify({ body }),
    }),

  generateReplyDraft: (id: string) =>
    request<ReplyDraft>(`/api/tickets/${id}/reply-drafts`, { method: 'POST' }),

  listReplyDrafts: (id: string) => request<ReplyDraft[]>(`/api/tickets/${id}/reply-drafts`),

  approveReplyDraft: (id: string, draftId: string, body: string) =>
    request<Comment>(`/api/tickets/${id}/reply-drafts/${draftId}/approve`, {
      method: 'POST',
      body: JSON.stringify({ body }),
    }),
};
