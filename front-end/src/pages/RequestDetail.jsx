import React, { useCallback, useEffect, useState } from 'react';
import { useLocation, useParams } from 'react-router-dom';
import { api, formData, when } from '../api';
import { Sla } from './Queue';

export default function RequestDetail({ user }) {
  const { id } = useParams();
  const [req, setReq] = useState(null);
  const [events, setEvents] = useState([]);
  const [technicians, setTechnicians] = useState([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const message = useLocation().state?.message;

  const load = useCallback(async () => {
    try {
      const [r, history] = await Promise.all([api(`/requests/${id}`), api(`/requests/${id}/events`)]);
      setReq(r);
      setEvents(history);
      if (user.role === 'COORDINATOR') setTechnicians(await api(`/technicians?category=${r.category}`));
    } catch (e) {
      setError(e.message);
    }
  }, [id, user.role]);

  useEffect(() => { load(); }, [load]);

  async function send(path, method, body) {
    setBusy(true);
    setError('');
    try {
      await api(`/requests/${id}${path}`, { method, body });
      await load();
      return true;
    } catch (e) {
      setError(e.message);
      if (e.code === 'STALE_VERSION') await load();
      return false;
    } finally {
      setBusy(false);
    }
  }

  const move = (status, extra = {}) => send('/status', 'PATCH', { status, version: req.version, ...extra });

  if (!req) return error ? <p className="error" role="alert">{error}</p> : <p>Loading…</p>;

  const isIntake = user.role === 'INTAKE';
  const isCoordinator = user.role === 'COORDINATOR';
  const isAssignee = user.role === 'TECHNICIAN' && req.technicianId === user.id;

  return (
    <>
      {message && <p className="ok" role="status">{message}</p>}
      <h1>{req.reference} <Sla state={req.slaState} /></h1>
      <div className="card wide">
        <h2>{req.title}</h2>
        <p>{req.description}</p>
        <dl>
          <dt>Status</dt><dd>{req.status}</dd>
          <dt>Priority</dt><dd>{req.priority}</dd>
          <dt>Category</dt><dd>{req.category}</dd>
          <dt>Customer</dt><dd>{req.customerName}</dd>
          <dt>Location</dt><dd>{req.locationLabel}, {req.locationAddress}</dd>
          <dt>Technician</dt><dd>{req.technicianName || '-'}</dd>
          <dt>Created</dt><dd>{when(req.createdAt)}</dd>
          <dt>Due</dt><dd>{when(req.dueAt)}</dd>
          <dt>Resolved</dt><dd>{when(req.resolvedAt)}</dd>
          <dt>Resolution notes</dt><dd>{req.resolutionNotes || '-'}</dd>
          <dt>Closed</dt><dd>{when(req.closedAt)}</dd>
        </dl>
      </div>
      {error && <p className="error" role="alert">{error}</p>}

      {isIntake && (req.status === 'NEW' || req.status === 'TRIAGED') && (
        <form className="card wide" key={req.version} onSubmit={(e) => {
          e.preventDefault();
          send('', 'PATCH', { version: req.version, ...formData(e.target) });
        }}>
          <h2>Correct details</h2>
          <label>Title<input name="title" defaultValue={req.title} required maxLength="120" /></label>
          <label>Description<textarea name="description" defaultValue={req.description} required maxLength="2000" /></label>
          <label>Priority
            <select name="priority" defaultValue={req.priority}><option>URGENT</option><option>NORMAL</option><option>LOW</option></select>
          </label>
          <button disabled={busy}>Save corrections</button>
          {req.status === 'NEW' && <button type="button" disabled={busy} onClick={() => move('TRIAGED')}>Mark as triaged</button>}
        </form>
      )}

      {isCoordinator && (req.status === 'TRIAGED' || req.status === 'ASSIGNED') && (
        <form className="card wide" onSubmit={(e) => {
          e.preventDefault();
          move('ASSIGNED', { technicianId: Number(formData(e.target).technicianId) });
        }}>
          <h2>{req.technicianId ? 'Reassign' : 'Assign'} technician</h2>
          <select name="technicianId" required aria-label="Technician">
            <option value="">Choose…</option>
            {technicians.filter((t) => t.id !== req.technicianId).map((t) => <option key={t.id} value={t.id}>{t.fullName}</option>)}
          </select>
          <button disabled={busy}>{req.technicianId ? 'Reassign' : 'Assign'}</button>
        </form>
      )}

      {isAssignee && req.status === 'ASSIGNED' && (
        <>
          <form className="card wide" onSubmit={async (e) => {
            e.preventDefault();
            const form = e.target;
            if (await send('/progress', 'POST', formData(form))) form.reset();
          }}>
            <h2>Record progress</h2>
            <textarea name="note" required maxLength="2000" aria-label="Progress note" />
            <button disabled={busy}>Add progress</button>
          </form>
          <form className="card wide" onSubmit={(e) => {
            e.preventDefault();
            const f = formData(e.target);
            move('RESOLVED', {
              resolutionNotes: f.resolutionNotes,
              resolvedAt: f.resolvedAt ? new Date(f.resolvedAt).toISOString() : null,
            });
          }}>
            <h2>Resolve</h2>
            <label>Resolution notes<textarea name="resolutionNotes" maxLength="2000" /></label>
            <label>Resolution time (leave empty for now)<input type="datetime-local" name="resolvedAt" /></label>
            <button disabled={busy}>Mark resolved</button>
          </form>
        </>
      )}

      {isCoordinator && req.status === 'RESOLVED' && (
        <button disabled={busy} onClick={() => move('CLOSED')}>Close request</button>
      )}

      <h2>History</h2>
      <ol className="history">
        {events.map((ev) => (
          <li key={ev.id}>
            <small>{when(ev.occurredAt)} · {ev.actorName}</small><br />
            <b>{ev.type.replace('_', ' ')}</b>
            {ev.fromStatus && ev.fromStatus !== ev.toStatus && ` ${ev.fromStatus} → ${ev.toStatus}`}
            {ev.detail && `: ${ev.detail}`}
          </li>
        ))}
      </ol>
    </>
  );
}
