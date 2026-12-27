import React from 'react';
import { Footprints } from 'lucide-react';
import type { Incident } from '@/types/api';
import { useMovementLabel } from '@/hooks/useMovement';
import { hasUsableCoordinates } from '@/lib/coordinates';
import { isIncidentDispatchable } from '@/lib/dispatchEligibility';

/** Not a live region: the age changes every minute and would interrupt screen readers. */
export const MovementLabel: React.FC<{ incident: Incident }> = ({ incident }) => {
  const label = useMovementLabel(incident.id);
  if (!label || !isIncidentDispatchable(incident) || !hasUsableCoordinates(incident.latitude, incident.longitude)) return null;
  return (
    <p className="mt-1.5 flex items-center gap-1.5 text-xs font-semibold text-foreground">
      <Footprints className="size-3.5 shrink-0" aria-hidden="true" />
      {label}
    </p>
  );
};
