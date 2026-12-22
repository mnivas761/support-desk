import { useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError, api } from '../api';

export default function NewTicketPage() {
  const navigate = useNavigate();

  const [subject, setSubject] = useState('');
  const [description, setDescription] = useState('');
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState('');
  const [submitting, setSubmitting] = useState(false);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError('');
    setFieldErrors({});
    setSubmitting(true);
    try {
      const ticket = await api.createTicket(subject, description);
      navigate(`/tickets/${ticket.id}`, { replace: true });
    } catch (err) {
      if (err instanceof ApiError) {
        setFieldErrors(err.fieldErrors);
        setError(err.message);
      } else {
        setError('Could not reach the server. Is the backend running?');
      }
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <div className="stack stack-narrow">
      <div className="page-head">
        <div>
          <Link to="/tickets" className="back-link">
            ← Back to my tickets
          </Link>
          <h1>New support ticket</h1>
          <p className="muted">Describe the problem and our support team will help you.</p>
        </div>
      </div>

      <form className="card form" onSubmit={handleSubmit} noValidate>
        {error && !Object.keys(fieldErrors).length && (
          <div className="alert alert-error" role="alert">
            {error}
          </div>
        )}

        <label className="field">
          <span>Subject</span>
          <input
            type="text"
            name="subject"
            maxLength={200}
            placeholder="Short summary of the issue"
            value={subject}
            onChange={(event) => setSubject(event.target.value)}
            aria-invalid={Boolean(fieldErrors.subject)}
            autoFocus
          />
          {fieldErrors.subject && <small className="field-error">{fieldErrors.subject}</small>}
        </label>

        <label className="field">
          <span>Description</span>
          <textarea
            name="description"
            rows={6}
            maxLength={5000}
            placeholder="What happened? What did you expect to happen?"
            value={description}
            onChange={(event) => setDescription(event.target.value)}
            aria-invalid={Boolean(fieldErrors.description)}
          />
          {fieldErrors.description && (
            <small className="field-error">{fieldErrors.description}</small>
          )}
        </label>

        <div className="form-actions">
          <Link to="/tickets" className="btn btn-ghost">
            Cancel
          </Link>
          <button type="submit" className="btn btn-primary" disabled={submitting}>
            {submitting ? 'Submitting…' : 'Submit ticket'}
          </button>
        </div>
      </form>
    </div>
  );
}
