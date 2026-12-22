import type { TicketStatus } from '../api';
import { STATUS_LABELS } from '../status';

export default function StatusBadge({ status }: { status: TicketStatus }) {
  return <span className={`badge badge-${status.toLowerCase()}`}>{STATUS_LABELS[status]}</span>;
}
