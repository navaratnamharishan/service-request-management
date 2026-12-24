import React, { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api, formData } from '../api';

export function CustomerList({ user }) {
  const [customers, setCustomers] = useState([]);
  const [q, setQ] = useState('');
  const [error, setError] = useState('');
  const [duplicate, setDuplicate] = useState(null);
  const navigate = useNavigate();

  useEffect(() => {
    let current = true;
    api(`/customers?q=${encodeURIComponent(q)}`).then((d) => current && setCustomers(d))
      .catch((e) => current && setError(e.message));
    return () => { current = false; };
  }, [q]);

  async function create(body) {
    setError('');
    try {
      const saved = await api('/customers', { method: 'POST', body });
      navigate(`/customers/${saved.id}`);
    } catch (e) {
      if (e.code === 'POSSIBLE_DUPLICATE') setDuplicate({ body, matches: e.details });
      else setError(e.message);
    }
  }

  return (
    <>
      <h1>Customers</h1>
      <input className="search" placeholder="Search name, reference, email, phone" aria-label="Search customers"
        value={q} onChange={(e) => setQ(e.target.value)} />
      <div className="scroll">
        <table>
          <thead><tr><th>Reference</th><th>Name</th><th>Phone</th><th>Email</th><th>Status</th></tr></thead>
          <tbody>
            {customers.map((c) => (
              <tr key={c.id}>
                <td><Link to={`/customers/${c.id}`}>{c.reference}</Link></td>
                <td>{c.name}</td><td>{c.phone}</td><td>{c.email}</td><td>{c.status}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      {user.role === 'INTAKE' && (
        <form className="card" onChange={() => setDuplicate(null)}
          onSubmit={(e) => { e.preventDefault(); create(formData(e.target)); }}>
          <h2>New customer</h2>
          <label>Name<input name="name" required maxLength="100" /></label>
          <label>Phone<input name="phone" required maxLength="30" /></label>
          <label>Email<input name="email" type="email" required maxLength="150" /></label>
          {duplicate && (
            <div className="warning" role="alert">
              <b>Possible duplicate. Nothing has been saved.</b>
              <ul>{duplicate.matches.map((m) => (
                <li key={m.id}><Link to={`/customers/${m.id}`}>{m.reference} {m.name}</Link> ({m.phone}, {m.email})</li>
              ))}</ul>
              <button type="button" onClick={() => create({ ...duplicate.body, confirmDuplicate: true })}>Save anyway</button>
            </div>
          )}
          <button>Create customer</button>
        </form>
      )}
    </>
  );
}

export function CustomerDetail({ user }) {
  const { id } = useParams();
  const [customer, setCustomer] = useState(null);
  const [error, setError] = useState('');
  const navigate = useNavigate();

  const load = useCallback(() => api(`/customers/${id}`).then(setCustomer).catch((e) => setError(e.message)), [id]);
  useEffect(() => { load(); }, [load]);

  async function run(action) {
    setError('');
    try { await action(); return true; } catch (e) { setError(e.message); return false; }
  }

  if (!customer) return error ? <p className="error">{error}</p> : <p>Loading…</p>;

  return (
    <>
      <h1>{customer.name}</h1>
      <p>{customer.reference} · {customer.phone} · {customer.email} · <b>{customer.status}</b></p>
      {customer.possibleDuplicates.length > 0 && (
        <div className="warning">Possible duplicates: {customer.possibleDuplicates.map((d) => (
          <Link key={d.id} to={`/customers/${d.id}`}> {d.reference} {d.name}</Link>
        ))}</div>
      )}
      {error && <p className="error" role="alert">{error}</p>}
      {user.role === 'INTAKE' && (
        <p>
          <button onClick={() => run(async () => {
            const status = customer.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE';
            await api(`/customers/${id}/status`, { method: 'PATCH', body: { status } });
            await load();
          })}>{customer.status === 'ACTIVE' ? 'Set inactive' : 'Set active'}</button>
          <button onClick={() => window.confirm('Delete this customer?') && run(async () => {
            await api(`/customers/${id}`, { method: 'DELETE' });
            navigate('/customers');
          })}>Delete</button>
        </p>
      )}
      <h2>Service locations</h2>
      {customer.locations.map((l) => (
        <div className="card wide" key={l.id}>
          <b>{l.label}</b> - {l.address}
          {l.contacts.map((c) => <div key={c.id}><small>{c.name}: {c.phone} {c.email}</small></div>)}
        </div>
      ))}
      {user.role === 'INTAKE' && (
        <form className="card" onSubmit={async (e) => {
          e.preventDefault();
          const form = e.target;
          const ok = await run(async () => {
            setCustomer(await api(`/customers/${id}/locations`, { method: 'POST', body: formData(form) }));
          });
          if (ok) form.reset();
        }}>
          <h2>Add location</h2>
          <label>Label<input name="label" required maxLength="60" /></label>
          <label>Address<input name="address" required maxLength="250" /></label>
          <label>Contact name<input name="contactName" required maxLength="100" /></label>
          <label>Contact phone<input name="contactPhone" maxLength="30" /></label>
          <label>Contact email<input name="contactEmail" type="email" maxLength="150" /></label>
          <button>Add location</button>
        </form>
      )}
    </>
  );
}
