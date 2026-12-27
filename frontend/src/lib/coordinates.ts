/** 0,0 is how AGAP stores "no location", so it must never be plotted or measured from. */
export function hasUsableCoordinates(latitude?: number | null, longitude?: number | null): boolean {
  return Number.isFinite(latitude) && Number.isFinite(longitude)
    && Math.abs(latitude!) <= 90 && Math.abs(longitude!) <= 180
    && !(latitude === 0 && longitude === 0);
}

/** Reports sent without a location have null coordinates. */
export function formatCoordinates(latitude?: number | null, longitude?: number | null, digits = 6): string {
  return hasUsableCoordinates(latitude, longitude)
    ? `${latitude!.toFixed(digits)}, ${longitude!.toFixed(digits)}`
    : 'Location unavailable';
}

export function haversineMeters(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const radians = Math.PI / 180;
  const a = Math.sin(((lat2 - lat1) * radians) / 2) ** 2
    + Math.cos(lat1 * radians) * Math.cos(lat2 * radians) * Math.sin(((lon2 - lon1) * radians) / 2) ** 2;
  return 6371e3 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

/** The servers store an unknown accuracy as 0. */
export function formatGpsAccuracy(meters?: number | null): string {
  return meters && meters > 0 ? `Within ${Math.ceil(meters)} m` : 'Not reported';
}
