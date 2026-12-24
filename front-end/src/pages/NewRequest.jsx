import React, { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { api, formData } from '../api';

export default function NewRequest() {
  const [customers, setCustomers] = useState([]);
  const [customerId, setCustomerId] = useState('');
  const [locations, setLocations] = useState([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  // One ID per form. A retry after a failure re-sends the same ID, so no second case is made.
  const clientRequestId = useRef(crypto.randomUUID());
  const navigate = useNavigate();

  useEffect(() => {
    api('/customers').then((list) => setCustomers(list.filter((c) => c.status === 'ACTIVE')))
      .catch((e) => setError(e.message));
  }, []);

  useEffect(() => {
    setLocations([]);
    if (!customerId) return;
    let current = true;
    api(`/customers/${customerId}`).then((c) => current && setLocations(c.locations))
      .catch((e) => current && setError(e.message));
    return () => { current = false; };
  }, [customerId]);

  async function submit(e) {
    e.preventDefault();
    setBusy(true);
    setError('');
    const f = formData(e.target);
    try {
      const saved = await api('/requests', {
        method: 'POST',
        body: { ...f, customerId: Number(customerId), locationId: Number(f.locationId),
          clientRequestId: clientRequestId.current },
      });
      // Confirmation is shown only after the server has saved the request.
      navigate(`/requests/${saved.id}`, { state: { message: `Request ${saved.reference} saved.` } });
    } catch (err) {
      if (err.code === 'CLIENT_REQUEST_ID_REUSED') {
        setError('An earlier attempt was already saved with different details. Check the queue before submitting again.');
      } else {
        setError(err.message);
      }
      setBusy(false);
    }
  }

  return (
    <form className="card" onSubmit={submit}>
      <h1>New service request</h1>
      <label>Customer
        <select required value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
          <option value="">Choose…</option>
          {customers.map((c) => <option key={c.id} value={c.id}>{c.name} ({c.reference})</option>)}
        </select>
      </label>
      <label>Service location
        <select name="locationId" required key={customerId}>
          <option value="">Choose…</option>
          {locations.map((l) => <option key={l.id} value={l.id}>{l.label} - {l.address}</option>)}
        </select>
      </label>
      <label>Category
        <select name="category">
          {['ELECTRICAL', 'PLUMBING', 'HVAC', 'NETWORK', 'GENERAL'].map((c) => <option key={c}>{c}</option>)}
        </select>
      </label>
      <label>Priority
        <select name="priority" defaultValue="NORMAL">
          <option value="URGENT">URGENT (due in 4 hours)</option>
          <option value="NORMAL">NORMAL (due in 24 hours)</option>
          <option value="LOW">LOW (due in 72 hours)</option>
        </select>
      </label>
      <label>Title<input name="title" required maxLength="120" /></label>
      <label>Description<textarea name="description" required maxLength="2000" rows="4" /></label>
      {error && <p className="error" role="alert">{error}</p>}
      <button disabled={busy}>{busy ? 'Saving…' : 'Create request'}</button>
    </form>
  );
}
