import { useEffect, useState } from 'react';
import StatusPanel from '../components/StatusPanel';
import { fetchHealth, type HealthStatus } from '../lib/api/health';

export default function App() {
  const [attempt, setAttempt] = useState(0);
  const [status, setStatus] = useState<HealthStatus | 'CHECKING'>('CHECKING');
  useEffect(() => {
    const controller = new AbortController();
    let active = true;
    const timer = window.setTimeout(() => controller.abort(), 5000);
    fetchHealth(controller.signal).then(value => { if (active) setStatus(value); })
      .catch(() => { if (active) setStatus('UNAVAILABLE'); })
      .finally(() => window.clearTimeout(timer));
    return () => { active = false; window.clearTimeout(timer); controller.abort(); };
  }, [attempt]);

  return <div className="shell">
    <aside className="sidebar" aria-label="Workspace identity">
      <div className="wordmark">RecruitFlow<span>C2C / OPERATIONS</span></div>
      <div className="sidebar-note">Development workspace<br/><span>Foundation milestone · M4</span></div>
    </aside>
    <main className="workspace">
      <header><p className="eyebrow">Recruitment operations</p><h1>Workspace foundation</h1>
        <p className="muted">A secure starting point for discovery, review and accountable outreach.</p></header>
      <div className="mode">DEVELOPMENT ONLY <span>No live recruiter data or email delivery</span></div>
      <StatusPanel status={status} onRefresh={() => { setStatus('CHECKING'); setAttempt(n => n + 1); }}/>
      <section className="panel" aria-labelledby="scope"><h2 id="scope">Implementation scope</h2>
        <p className="muted">The M3 design system is applied to this foundation. Production screens and authenticated workflows follow in subsequent milestones.</p>
      </section>
    </main>
  </div>;
}
