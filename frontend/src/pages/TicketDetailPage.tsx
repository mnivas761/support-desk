import { useCallback, useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError, api } from '../api';
import type { ReplyDraft, TicketDetail, TicketStatus } from '../api';
import { useAuth } from '../auth';
import StatusBadge from '../components/Badge';
import {
  CATEGORY_LABELS,
  NEXT_STATUSES,
  PRIORITY_LABELS,
  SENTIMENT_LABELS,
  STATUS_LABELS,
  formatDate,
} from '../status';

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

  // Agent-only AI reply draft (PENDING suggestion; never sent until approved).
  const [pendingDraft, setPendingDraft] = useState<ReplyDraft | null>(null);
  const [draftBusy, setDraftBusy] = useState(false);
  const [draftError, setDraftError] = useState('');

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

  // Agents: load any pending AI draft so it survives a page reload.
  useEffect(() => {
    if (!isAgent) return;
    let cancelled = false;
    api
      .listReplyDrafts(id)
      .then((drafts) => {
        if (cancelled) return;
        const pending = drafts.find((draft) => draft.status === 'PENDING');
        if (pending) {
          setPendingDraft(pending);
          setReply(pending.body);
        }
      })
      .catch(() => {
        // Draft loading is an agent convenience; ignore so the manual reply form still works.
      });
    return () => {
      cancelled = true;
    };
  }, [id, isAgent]);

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

  async function handleGenerateDraft() {
    if (!ticket) return;
    setDraftError('');
    setReplyError('');
    setDraftBusy(true);
    try {
      const draft = await api.generateReplyDraft(ticket.id);
      setPendingDraft(draft);
      setReply(draft.body);
    } catch (err) {
      // 503 = AI unavailable; the message tells the agent to write the reply manually.
      setDraftError(
        err instanceof ApiError
          ? err.message
          : 'Could not generate an AI draft. Please write the reply manually.',
      );
    } finally {
      setDraftBusy(false);
    }
  }

  async function handleApproveDraft(event: FormEvent) {
    event.preventDefault();
    if (!ticket || !pendingDraft) return;
    setReplyError('');
    setReplyBusy(true);
    try {
      await api.approveReplyDraft(ticket.id, pendingDraft.id, reply);
      setPendingDraft(null);
      setReply('');
      await loadTicket();
    } catch (err) {
      if (err instanceof ApiError && err.fieldErrors.body) {
        setReplyError(err.fieldErrors.body);
      } else if (err instanceof ApiError && err.status === 409) {
        setReplyError('This draft was already approved. Reloaded the ticket with the latest replies.');
        setPendingDraft(null);
        await loadTicket();
      } else {
        setReplyError(
          err instanceof ApiError ? err.message : 'Could not approve and send the reply.',
        );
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
            <dd>{ticket.category ? CATEGORY_LABELS[ticket.category] : 'Not set yet'}</dd>
          </div>
          <div>
            <dt>Priority</dt>
            <dd>{ticket.priority ? PRIORITY_LABELS[ticket.priority] : 'Not set yet'}</dd>
          </div>
          <div>
            <dt>Sentiment</dt>
            <dd>{ticket.sentiment ? SENTIMENT_LABELS[ticket.sentiment] : 'Not set yet'}</dd>
          </div>
          <div>
            <dt>Last updated</dt>
            <dd>{formatDate(ticket.updatedAt)}</dd>
          </div>
        </dl>
        <p className="muted small">
          Category, priority and sentiment are AI-suggested from the ticket text. They stay
          empty when AI is unavailable.
        </p>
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
          <form
            className="form reply-form"
            onSubmit={pendingDraft ? handleApproveDraft : handleReply}
          >
            {pendingDraft && (
              <div className="ai-draft-banner" role="status">
                <strong>AI draft — review before approving.</strong> This is a suggestion only;
                the customer cannot see it yet. Edit the text if needed, then approve and send.
              </div>
            )}

            {draftError && (
              <div className="alert alert-error" role="alert">
                {draftError}
              </div>
            )}

            <label className="field">
              <span>{pendingDraft ? 'AI draft reply (editable)' : 'Reply to customer'}</span>
              <textarea
                rows={pendingDraft ? 6 : 4}
                maxLength={5000}
                placeholder={
                  pendingDraft
                    ? 'Review and edit the AI draft before approving…'
                    : 'Write your reply, or generate an AI draft first…'
                }
                value={reply}
                onChange={(event) => setReply(event.target.value)}
              />
              {replyError && <small className="field-error">{replyError}</small>}
            </label>

            <div
              className={`form-actions${!pendingDraft ? ' form-actions-split' : ''}`}
            >
              {pendingDraft ? (
                <button type="submit" className="btn btn-primary" disabled={replyBusy || draftBusy}>
                  {replyBusy ? 'Sending…' : 'Approve & send reply'}
                </button>
              ) : (
                <>
                  <button
                    type="button"
                    className="btn btn-secondary"
                    onClick={handleGenerateDraft}
                    disabled={draftBusy || replyBusy}
                  >
                    {draftBusy ? 'Generating AI draft…' : 'Generate AI draft'}
                  </button>
                  <button type="submit" className="btn btn-primary" disabled={replyBusy || draftBusy}>
                    {replyBusy ? 'Sending…' : 'Send reply'}
                  </button>
                </>
              )}
            </div>
            <p className="muted small">
              AI drafts are suggestions only. Edit or replace the text freely; nothing reaches
              the customer until you approve it. If AI is unavailable, just write and send your
              reply manually.
            </p>
          </form>
        )}
      </section>
    </div>
  );
}
