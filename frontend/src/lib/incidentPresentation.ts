import type { Incident, IncidentStatus, Notification } from '@/types/api';

export const NEEDS_ASSIGNMENT_STATUSES = new Set<IncidentStatus>(['RECEIVED', 'ACKNOWLEDGED']);
const RESPONSE_STATUSES = new Set<IncidentStatus>(['DISPATCHED', 'EN_ROUTE', 'ON_SCENE']);
const PENDING_STATUSES = new Set<IncidentStatus>(['CREATED', 'QUEUED']);

export function incidentQueueRank(status: IncidentStatus): number {
  if (NEEDS_ASSIGNMENT_STATUSES.has(status)) return 0;
  if (RESPONSE_STATUSES.has(status)) return 1;
  if (PENDING_STATUSES.has(status)) return 2;
  return 3;
}

export function incidentStatusTone(status: IncidentStatus): string {
  if (NEEDS_ASSIGNMENT_STATUSES.has(status)) return 'tone-danger';
  if (RESPONSE_STATUSES.has(status)) return 'tone-info';
  if (PENDING_STATUSES.has(status)) return 'tone-warning';
  if (status === 'RESOLVED') return 'tone-success';
  return '';
}

/** The phone and the servers both start the SOS of a missed check-in timer with these words. */
export function isMissedCheckIn(incident: Pick<Incident, 'description'>): boolean {
  return incident.description?.startsWith('Missed check-in') ?? false;
}

export function incidentStatusLabel(status: string): string {
  const label = status.replaceAll('_', ' ').toLowerCase();
  return label.charAt(0).toUpperCase() + label.slice(1);
}

const NOTIFICATION_LABELS: Record<string, string> = {
  NEW_INCIDENT: 'New distress incident received',
  DISPATCH_ASSIGNED: 'A responder unit was dispatched',
};

/** The server's own text says the most. Only it has the real name of a type that an administrator added. */
export function notificationLabel({ type, payload }: Pick<Notification, 'type' | 'payload'>): string {
  // "Incident status changed to EN_ROUTE" ends with a code, which people read as "en route".
  const text = payload?.trim().replace(/(changed to )([A-Z_]+)$/, (_, start, code) => start + incidentStatusLabel(code).toLowerCase());
  return text || NOTIFICATION_LABELS[type] || incidentStatusLabel(type);
}
