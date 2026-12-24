import React, { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api, when } from '../api';

export const Sla = ({ state }) => <span className={`badge ${state}`}>{state.replace('_', ' ')}</span>;

export default function Queue() {
  // Filters live in the address bar, so "back" keeps them.
  const [params, setParams] = useSearchParams();
  const [data, setData] = useState(null);
  const [error, setError] = useState('');
  const query = params.toString();

  useEffect(() => {
    let current = true; // ignore a slow answer to an old filter
    setError('');
    api(`/requests?${query}`)
      .then((d) => current && setData(d))
      .catch((e) => current && setError(e.message));
    return () => { current = false; };
  }, [query]);

  function filter(name, value) {
    const next = new URLSearchParams(params);
    if (value) next.set(name, value); else next.delete(name);
    if (name !== 'page') next.delete('page');
    setParams(next, { replace: true });
  }

  const select = (name, label, options) => (
    <label>{label}
      <select value={params.get(name) || ''} onChange={(e) => filter(name, e.target.value)}>
        <option value="">All</option>
        {options.map(([value, text]) => <option key={value} value={value}>{text}</option>)}
      </select>
    </label>
  );
  const same = (list) => list.map((v) => [v, v]);

  return (
    <>
      <h1>Service queue</h1>
      <div className="filters">
        <label>Search
          <input value={params.get('q') || ''} placeholder="Reference, title, customer, location"
            onChange={(e) => filter('q', e.target.value)} />
        </label>
        {select('priority', 'Priority', same(['URGENT', 'NORMAL', 'LOW']))}
        {select('status', 'Status', same(['NEW', 'TRIAGED', 'ASSIGNED', 'RESOLVED', 'CLOSED']))}
        {select('overdue', 'Overdue', [['true', 'Overdue only'], ['false', 'Not overdue']])}
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      {!data ? !error && <p>Loading…</p> : (
        <>
          <p className="counts">
            {Object.entries(data.statusCounts).map(([s, n]) => <span key={s}>{s}: <b>{n}</b></span>)}
          </p>
          <div className="scroll">
            <table>
              <thead>
                <tr>
                  <th>Reference</th><th>Customer</th><th>Location</th><th>Priority</th>
                  <th>Technician</th><th>Due</th><th>Status</th><th>SLA</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((r) => (
                  <tr key={r.id} className={r.overdue ? 'late' : ''}>
                    <td><Link to={`/requests/${r.id}`}>{r.reference}</Link><br /><small>{r.title}</small></td>
                    <td>{r.customerName}</td><td>{r.locationLabel}</td><td>{r.priority}</td>
                    <td>{r.technicianName || '-'}</td><td>{when(r.dueAt)}</td><td>{r.status}</td>
                    <td><Sla state={r.slaState} /></td>
                  </tr>
                ))}
                {data.items.length === 0 && <tr><td colSpan="8">No requests match these filters.</td></tr>}
              </tbody>
            </table>
          </div>
          <p className="pager">
            <button disabled={data.page <= 1} onClick={() => filter('page', String(data.page - 1))}>Previous</button>
            Page {data.page} of {Math.max(data.totalPages, 1)} ({data.total} requests)
            <button disabled={data.page >= data.totalPages} onClick={() => filter('page', String(data.page + 1))}>Next</button>
          </p>
        </>
      )}
    </>
  );
}
