import React, { useEffect, useState } from 'react';
import { post } from './Auth';

export default function CasePulse({ item, locale, t, onAdded, readOnly }) {
  const [notes, setNotes] = useState([]), [note, setNote] = useState(''), [busy, setBusy] = useState(false), [error, setError] = useState('');
  const finalized = readOnly || ['APPROVED', 'UNAPPROVED', 'REJECTED', 'Resolved-Completed'].includes(item.status);
  async function load() { const r = await fetch(`/api/cases/${item.id}/pulse`); if (!r.ok) throw new Error(t('Unable to load notes.')); setNotes(await r.json()); }
  useEffect(() => { setNotes([]); setNote(''); setError(''); load().catch(e => setError(e.message)); }, [item.id]);
  async function submit(e) { e.preventDefault(); setBusy(true); setError(''); try {
    const r = await post(`/api/cases/${item.id}/pulse`, JSON.stringify({ note }), 'application/json');
    const data = await r.json(); if (!r.ok) throw new Error(data.error || t('Unable to add note.'));
    setNotes(current => [data, ...current]); setNote(''); await onAdded();
  } catch (e) { setError(e.message); } finally { setBusy(false); } }
  return <section><h3>{t('Pulse')}</h3>{!finalized && <form className="pulse-form" onSubmit={submit}><label htmlFor={`pulse-${item.id}`}>{t('Add a note')}</label><textarea id={`pulse-${item.id}`} value={note} onChange={e => setNote(e.target.value)} maxLength={5000} rows={3} required/><button type="submit" disabled={busy || !note.trim()}>{busy ? t('Saving…') : t('Add note')}</button></form>}
    {error && <p className="notice" role="alert">{error}</p>}{notes.length ? <ol className="pulse-notes">{notes.map(n => <li key={n.id}><div><strong>{n.author}</strong> · <time dateTime={n.created_at}>{new Date(n.created_at).toLocaleString(locale)}</time></div><p>{n.note}</p></li>)}</ol> : <p>{t('No notes yet.')}</p>}
  </section>;
}
