import React from 'react';
import type { Incident } from '@/types/api';
import { isMissedCheckIn } from '@/lib/incidentPresentation';

export const MissedCheckInPill: React.FC<{ incident: Incident }> = ({ incident }) =>
  isMissedCheckIn(incident) ? <span className="status-pill tone-warning">Missed check-in</span> : null;

/** Tells dispatchers what is known, because the person may simply have forgotten. */
export const MissedCheckInDetails: React.FC<{ incident: Incident }> = ({ incident }) =>
  isMissedCheckIn(incident) ? (
    <div className="rounded-lg border border-border bg-muted p-3 text-sm">
      <p className="whitespace-pre-wrap break-words">{incident.description}</p>
      <p className="mt-1.5 text-muted-foreground">Sent by a timer. The person may have forgotten, or may be unable to call for help.</p>
    </div>
  ) : null;
