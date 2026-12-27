import { useCallback, useEffect, useSyncExternalStore } from 'react';
import type { Incident } from '@/types/api';
import { movementLabel, trackIncidents, type TrackedPosition } from '@/lib/movement';

const AGE_REFRESH_MS = 15_000;

// Shared by the pages so moving between them keeps the history. A reload clears it.
const histories = new Map<number, readonly TrackedPosition[]>();
const listeners = new Set<() => void>();

export function useTrackMovement(incidents: readonly Incident[]) {
  useEffect(() => {
    if (trackIncidents(histories, incidents, Date.now())) listeners.forEach((listener) => listener());
  }, [incidents]);
}

function subscribe(onChange: () => void) {
  listeners.add(onChange);
  const timer = window.setInterval(onChange, AGE_REFRESH_MS);
  return () => {
    listeners.delete(onChange);
    window.clearInterval(timer);
  };
}

/** Re-renders its component only when the words change. */
export function useMovementLabel(incidentId: number): string | null {
  const getLabel = useCallback(() => movementLabel(histories.get(incidentId) ?? [], Date.now()), [incidentId]);
  return useSyncExternalStore(subscribe, getLabel);
}
