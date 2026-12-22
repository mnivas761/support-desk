import { useCallback, useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError, api } from '../api';
import type { TicketDetail, TicketStatus } from '../api';
import { useAuth } from '../auth';
import StatusBadge from '../components/Badge';
import { NEXT_STATUSES, STATUS_LABELS, formatDate } from '../status';

export default function TicketDetailPage() {
  const { id = '' } = useParams();
  const { user } = useAuth();
  const isAgent = user?.role === 'AGENT';

  const [ticket, setTicket] = useState<TicketDetail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const [nextStatus, setNextStatus] = useState<TicketStatus | ''>('');
  const [statusBusy, setStatusBusy] = useState(false);
  const [statusError, setStatusError] = useState('');

  const [reply, setReply] = useState('');
  const [replyBusy, setReplyBusy] = useState(false);
  const [replyError, setReplyError] = useState('');

  const loadTicket = useCallback(async () => {
    setError('');
    try {
      const data = await api.getTicket(id);
      setTicket(data);
      return data;
    } catch (err) {
      if (err instanceof ApiError) {
        setError(
          err.status === 404 || err.status === 403
            ? 'Ticket not found or you do not have access to it.'
            : err.message,
        );
      } else {
        setError('Could not load the ticket.');
      }
      return null;
    }
  }, [id]);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    loadTicket().finally(() => {
      if (!cancelled) setLoading(false);
    });
    return () => {
      cancelled = true;
    };
  }, [loadTicket]);

  async function handleStatusChange(event: FormEvent) {
    event.preventDefault();
    if (!nextStatus || !ticket) return;
    setStatusError('');
    setStatusBusy(true);
    try {
      await api.updateStatus(ticket.id, nextStatus);
      setNextStatus('');
      await loadTicket();
    } catch (err) {
      setStatusError(err instanceof ApiError ? err.message : 'Could not update the status.');
    } finally {
      setStatusBusy(false);
    }
  }

  async function handleReply(event: FormEvent) {
    event.preventDefault();
    if (!ticket) return;
    setReplyError('');
    setReplyBusy(true);
    try {
      await api.addReply(ticket.id, reply);
      setReply('');
      await loadTicket();
    } catch (err) {
      if (err instanceof ApiError && err.fieldErrors.body) {
        setReplyError(err.fieldErrors.body);
      } else {
        setReplyError(err instanceof ApiError ? err.message : 'Could not send the reply.');
      }
    } finally {
      setReplyBusy(false);
    }
  }

  if (loading) {
    return (
      <div className="card empty-state">
        <div className="spinner" aria-label="Loading ticket" />
      </div>
    );
  }

  if (error || !ticket) {
    return (
      <div className="stack stack-narrow">
        <Link to="/tickets" className="back-link">
          ← Back to tickets
        </Link>
        <div className="alert alert-error" role="alert">
          {error || 'Ticket not found.'}
        </div>
      </div>
    );
  }

  const nextOptions = NEXT_STATUSES[ticket.status];

  return (
    <div className="stack stack-narrow">
      <div>
        <Link to="/tickets" className="back-link">
          ← Back to {isAgent ? 'agent queue' : 'my tickets'}
        </Link>
      </div>

      <article className="card ticket-card">
        <header className="ticket-card-head">
          <div>
            <h1>{ticket.subject}</h1>
            <div className="ticket-row-meta">
              <span>Raised by {ticket.customerName}</span>
              <span>Created {formatDate(ticket.createdAt)}</span>
            </div>
          </div>
          <StatusBadge status={ticket.status} />
        </header>

        <div className="ticket-description">{ticket.description}</div>

        <dl className="meta-grid">
          <div>
            <dt>Category</dt>
            <dd>{ticket.category ?? 'Not set yet'}</dd>
          </div>
          <div>
            <dt>Priority</dt>
            <dd>{ticket.priority ?? 'Not set yet'}</dd>
          </div>
          <div>
            <dt>Sentiment</dt>
            <dd>{ticket.sentiment ?? 'Not set yet'}</dd>
          </div>
          <div>
            <dt>Last updated</dt>
            <dd>{formatDate(ticket.updatedAt)}</dd>
          </div>
        </dl>
      </article>

      {isAgent && (
        <section className="card agent-panel">
          <h2>Ticket actions</h2>
          <div className="agent-panel-row">
            <form className="inline-form" onSubmit={handleStatusChange}>
              <label className="field field-inline">
                <span>Change status</span>
                <select
                  value={nextStatus}
                  onChange={(event) => setNextStatus(event.target.value as TicketStatus | '')}
                  disabled={nextOptions.length === 0 || statusBusy}
                >
                  <option value="">
                    {nextOptions.length === 0 ? 'Closed tickets are final' : 'Select next status…'}
                  </option>
                  {nextOptions.map((status) => (
                    <option key={status} value={status}>
                      {STATUS_LABELS[status]}
                    </option>
                  ))}
                </select>
              </label>
              <button
                type="submit"
                className="btn btn-secondary"
                disabled={!nextStatus || statusBusy}
              >
                {statusBusy ? 'Updating…' : 'Update status'}
              </button>
            </form>
          </div>
          {statusError && (
            <div className="alert alert-error" role="alert">
              {statusError}
            </div>
          )}
          <p className="muted small">
            Replying to an <strong>Open</strong> ticket moves it to <strong>In progress</strong>{' '}
            automatically. Closed tickets are final.
          </p>
        </section>
      )}

      <section className="card comments-card">
        <h2>Conversation</h2>
        {ticket.comments.length === 0 ? (
          <p className="muted">No replies yet.</p>
        ) : (
          <ul className="comment-list">
            {ticket.comments.map((comment) => (
              <li key={comment.id} className="comment">
                <div className="comment-head">
                  <span className="comment-author">{comment.authorName}</span>
                  <span className="muted small">{formatDate(comment.createdAt)}</span>
                </div>
                <div className="comment-body">{comment.body}</div>
              </li>
            ))}
          </ul>
        )}

        {isAgent && (
          <form className="form reply-form" onSubmit={handleReply}>
            <label className="field">
              <span>Reply to customer</span>
              <textarea
                rows={4}
                maxLength={5000}
                placeholder="Write your reply…"
                value={reply}
                onChange={(event) => setReply(event.target.value)}
              />
              {replyError && <small className="field-error">{replyError}</small>}
            </label>
            <div className="form-actions">
              <button type="submit" className="btn btn-primary" disabled={replyBusy}>
                {replyBusy ? 'Sending…' : 'Send reply'}
              </button>
            </div>
          </form>
        )}
      </section>
    </div>
  );
}
