import type { HealthStatus } from '../lib/api/health';

type Props = { status: HealthStatus | 'CHECKING'; onRefresh: () => void };

export default function StatusPanel({ status, onRefresh }: Props) {
  return <section className="panel" aria-labelledby="connection-heading">
    <p className="eyebrow">Environment check</p>
    <h2 id="connection-heading">Backend connectivity</h2>
    <p className="status" role="status" aria-live="polite">
      <span className="status-mark" aria-hidden="true" />
      {status === 'UP' ? 'API reachable' : status === 'CHECKING' ? 'Checking connection…' : 'API unavailable'}
    </p>
    <p className="muted">Liveness only. Authentication, discovery and outreach are not enabled in this milestone.</p>
    <button onClick={onRefresh} disabled={status === 'CHECKING'}>Check connection</button>
  </section>;
}
