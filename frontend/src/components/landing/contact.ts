import contact from '@/config/contact.json';

export const CONTACT_EMAIL = contact.email;

/** Opens the visitor's mail app with the details we need to arrange a demo or quotation. */
export function requestLink(subject: string) {
  const body = 'Municipality or barangay:\nOffice and name:\nContact number:\nBest day for a demo:\n';
  return `mailto:${CONTACT_EMAIL}?subject=${encodeURIComponent(subject)}&body=${encodeURIComponent(body)}`;
}
