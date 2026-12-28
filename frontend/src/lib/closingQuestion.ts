import type { DispatchStatus, IncidentStatus } from '@/types/api';

/** What the button for the next step of a unit's task says: what it does, not the state that follows. */
export const TASK_STEP_LABELS: Record<Exclude<DispatchStatus, 'ASSIGNED'>, string> = {
  ACCEPTED: 'Accept task',
  EN_ROUTE: 'Mark en route',
  ON_SCENE: 'Mark on scene',
  COMPLETED: 'Complete task',
  CANCELLED: 'Cancel task',
};

export interface ClosingQuestion {
  title: string;
  message: string;
  confirm: string;
  dismiss: string;
  destructive: boolean;
}

/**
 * The question before a status that closes an incident for good, or null for one that others can follow.
 * One wrong click must never end an SOS. The app asks the same (ClosingQuestions.kt).
 */
export function incidentClosingQuestion(status: IncidentStatus, incident: string): ClosingQuestion | null {
  const nobodyComes = `${incident} will be closed for everyone, and nobody will respond to it. You can't open it again.`;
  const dismiss = 'Keep it open';
  switch (status) {
    case 'RESOLVED':
      return { title: 'Close as resolved?', message: `${incident} will be closed for everyone. You can't open it again.`, confirm: 'Close incident', dismiss, destructive: false };
    case 'CANCELLED':
      return { title: 'Cancel this incident?', message: nobodyComes, confirm: 'Cancel incident', dismiss, destructive: true };
    case 'FALSE_ALARM':
      return { title: 'Mark as a false alarm?', message: nobodyComes, confirm: 'False alarm', dismiss, destructive: true };
    default:
      return null;
  }
}

/** The same for one unit's task. The server closes the whole incident when the first unit completes its task. */
export function taskClosingQuestion(status: DispatchStatus, unit: string, incidentId: number): ClosingQuestion | null {
  switch (status) {
    case 'COMPLETED':
      return {
        title: 'Complete this task?',
        message: `Incident #${incidentId} will be closed as resolved, also for every other unit. You can't open it again.`,
        confirm: TASK_STEP_LABELS.COMPLETED,
        dismiss: 'Not yet',
        destructive: false,
      };
    case 'CANCELLED':
      return {
        title: 'Cancel this task?',
        message: `${unit} will no longer go to incident #${incidentId}. If no other unit is on it, you must assign one again.`,
        confirm: TASK_STEP_LABELS.CANCELLED,
        dismiss: 'Keep the task',
        destructive: true,
      };
    default:
      return null;
  }
}
