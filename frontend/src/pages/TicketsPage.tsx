import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiError, api } from '../api';
import type { TicketStatus, TicketSummary } from '../api';
import { useAuth } from '../auth';
import StatusBadge from '../components/Badge';
import { formatDate } from '../status';

const STATUS_FILTERS: Array<{ value: TicketStatus | ''; label: string }> = [
  { value: '', label: 'All' },
  { value: 'OPEN', label: 'Open' },
  { value: 'IN_PROGRESS', label: 'In progress' },
  { value: 'RESOLVED', label: 'Resolved' },
  { value: 'CLOSED', label: 'Closed' },
];

export default function TicketsPage() {
  const { user } = useAuth();
  const isAgent = user?.role === 'AGENT';

  const [statusFilter, setStatusFilter] = useState<TicketStatus | ''>('');
  const [tickets, setTickets] = useState<TicketSummary[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setError('');
    api
      .listTickets(statusFilter || undefined)
      .then((data) => {
        if (!cancelled) setTickets(data);
      })
      .catch((err) => {
        if (!cancelled) {
          setError(err instanceof ApiError ? err.message : 'Could not load tickets.');
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [statusFilter]);

  return (
    <div className="stack">
      <div className="page-head">
        <div>
          <h1>{isAgent ? 'Agent queue' : 'My tickets'}</h1>
          <p className="muted">
            {isAgent
              ? 'All customer tickets across the support desk.'
              : 'Support requests you have raised.'}
          </p>
        </div>
        {!isAgent && (
          <Link to="/tickets/new" className="btn btn-primary">
            + New ticket
          </Link>
        )}
      </div>

      <div className="filters" role="tablist" aria-label="Filter tickets by status">
        {STATUS_FILTERS.map((filter) => (
          <button
            key={filter.label}
            type="button"
            role="tab"
            aria-selected={statusFilter === filter.value}
            className={`filter-chip${statusFilter === filter.value ? ' filter-chip-active' : ''}`}
            onClick={() => setStatusFilter(filter.value)}
          >
            {filter.label}
          </button>
        ))}
      </div>

      {error && (
        <div className="alert alert-error" role="alert">
          {error}
        </div>
      )}

      {loading ? (
        <div className="card empty-state">
          <div className="spinner" aria-label="Loading tickets" />
        </div>
      ) : tickets.length === 0 ? (
        <div className="card empty-state">
          <h2>No tickets yet</h2>
          <p className="muted">
            {isAgent
              ? 'When a customer raises a ticket it will show up here.'
              : 'Raise a ticket and the support team will get back to you.'}
          </p>
          {!isAgent && (
            <Link to="/tickets/new" className="btn btn-primary">
              Create your first ticket
            </Link>
          )}
        </div>
      ) : (
        <div className="card ticket-list">
          {tickets.map((ticket) => (
            <Link key={ticket.id} to={`/tickets/${ticket.id}`} className="ticket-row">
              <div className="ticket-row-main">
                <div className="ticket-row-title">
                  <span className="ticket-subject">{ticket.subject}</span>
                  <StatusBadge status={ticket.status} />
                </div>
                <div className="ticket-row-meta">
                  {isAgent && <span>Customer: {ticket.customerName}</span>}
                  <span>Created {formatDate(ticket.createdAt)}</span>
                  {ticket.updatedAt !== ticket.createdAt && (
                    <span>Updated {formatDate(ticket.updatedAt)}</span>
                  )}
                </div>
              </div>
              <span className="ticket-row-chevron" aria-hidden="true">
                ›
              </span>
            </Link>
          ))}
        </div>
      )}
    </div>
  );
}
