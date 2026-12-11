export type HealthStatus = 'UP' | 'UNAVAILABLE';

export function parseHealth(value: unknown): HealthStatus {
  return typeof value === 'object' && value !== null &&
    'status' in value && value.status === 'UP' ? 'UP' : 'UNAVAILABLE';
}

export async function fetchHealth(signal?: AbortSignal): Promise<HealthStatus> {
  const response = await fetch('/api/v1/health', {
    signal, credentials: 'same-origin', headers: { Accept: 'application/json' },
    cache: 'no-store',
  });
  if (!response.ok) return 'UNAVAILABLE';
  return parseHealth(await response.json());
}
