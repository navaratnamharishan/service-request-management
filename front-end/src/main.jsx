import React, { useEffect, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, Link, NavLink, Route, Routes, useNavigate } from 'react-router-dom';
import { api, formData, hasToken, setCredentials, when } from './api';
import Queue from './pages/Queue';
import RequestDetail from './pages/RequestDetail';
import NewRequest from './pages/NewRequest';
import { CustomerDetail, CustomerList } from './pages/Customers';
import './styles.css';

function Login({ onLogin }) {
  const [error, setError] = useState('');
  async function submit(e) {
    e.preventDefault();
    const { username, password } = formData(e.target);
    setCredentials(username, password);
    try {
      onLogin(await api('/me'));
    } catch (err) {
      setCredentials(null);
      setError(err.status === 401 ? 'Wrong username or password' : err.message);
    }
  }
  return (
    <form className="card login" onSubmit={submit}>
      <h1>Service Desk</h1>
      <label>Username<input name="username" required autoFocus /></label>
      <label>Password<input name="password" type="password" required /></label>
      {error && <p className="error" role="alert">{error}</p>}
      <button>Sign in</button>
    </form>
  );
}

// Visible only when the backend runs with the demo profile.
function DemoClock({ user }) {
  const [now, setNow] = useState(null);
  useEffect(() => { api('/demo/clock').then((d) => setNow(d.now)).catch(() => {}); }, []);
  if (!now) return null;
  async function shift(ms) {
    await api('/demo/clock', { method: 'PUT', body: { now: new Date(Date.parse(now) + ms).toISOString() } });
    window.location.reload();
  }
  return (
    <div className="clock">
      Demo clock: <strong>{when(now)}</strong>
      {user.role === 'COORDINATOR' && (
        <>
          <button onClick={() => shift(1000)}>+1 sec</button>
          <button onClick={() => shift(60000)}>+1 min</button>
          <button onClick={() => shift(3600000)}>+1 hour</button>
        </>
      )}
    </div>
  );
}

function App() {
  const [user, setUser] = useState(null);
  const [checking, setChecking] = useState(hasToken());
  const navigate = useNavigate();
  useEffect(() => {
    if (!hasToken()) return;
    api('/me').then(setUser).catch(() => setCredentials(null)).finally(() => setChecking(false));
  }, []);
  if (checking) return <p className="page">Loading…</p>;
  if (!user) return <Login onLogin={setUser} />;
  function logout() {
    setCredentials(null);
    setUser(null);
    navigate('/');
  }
  return (
    <>
      <header>
        <Link to="/" className="brand">Service Desk</Link>
        <nav>
          <NavLink to="/" end>Queue</NavLink>
          {user.role !== 'TECHNICIAN' && <NavLink to="/customers">Customers</NavLink>}
          {user.role === 'INTAKE' && <NavLink to="/new">New request</NavLink>}
        </nav>
        <span>{user.fullName} ({user.role.toLowerCase()})</span>
        <button onClick={logout}>Sign out</button>
      </header>
      <DemoClock user={user} />
      <main className="page">
        <Routes>
          <Route path="/" element={<Queue />} />
          <Route path="/requests/:id" element={<RequestDetail user={user} />} />
          <Route path="/new" element={<NewRequest />} />
          <Route path="/customers" element={<CustomerList user={user} />} />
          <Route path="/customers/:id" element={<CustomerDetail user={user} />} />
        </Routes>
      </main>
    </>
  );
}

createRoot(document.getElementById('root')).render(<BrowserRouter><App /></BrowserRouter>);
