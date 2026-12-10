import React, { useEffect, useState } from 'react';
import { post } from './Auth';

export default function ComplianceDecision({ item, user, t, onUpdated, readOnly }) {
  const [decision, setDecision] = useState(''), [comments, setComments] = useState(''), [record, setRecord] = useState(null), [error, setError] = useState(''), [busy, setBusy] = useState(false);
  async function load() { const r = await fetch(`/api/cases/${item.id}/compliance-decision`); if (r.status === 204) { setRecord(null); return; } if (!r.ok) throw new Error(t('Unable to load compliance decision.')); setRecord(await r.json()); }
  useEffect(() => { setRecord(null); setDecision(''); setComments(''); setError(''); load().catch(e => setError(e.message)); }, [item.id]);
  async function submit(e) { e.preventDefault(); setBusy(true); setError(''); try {
    const r = await post(`/api/cases/${item.id}/compliance-decision`, JSON.stringify({ decision, comments }), 'application/json');
    const data = await r.json(); if (!r.ok) throw new Error(data.error || t('Unable to submit compliance decision.'));
    await load(); await onUpdated(data);
  } catch (e) { setError(e.message); } finally { setBusy(false); } }
  if (!item.clientId) return null;
  return <section className="review-record">{record && <><h3>{t('Compliance decision')}</h3><p><strong>{t('Decision')}:</strong> {t(record.decision)}</p><p><strong>{t('Comments')}:</strong> {record.comments || t('None')}</p><p><strong>{t('Reviewed by')}:</strong> {record.decided_by}</p></>}
    {item.status === 'Pending-Deficiency' && !readOnly && item.assignedUsername === user.username && user.role === 'COMPLIANCE_OFFICER' && <form className="review-form" onSubmit={submit}><h3>{t('Compliance approval decision')}</h3><label htmlFor="compliance-decision">{t('Decision')}</label><select id="compliance-decision" value={decision} onChange={e => setDecision(e.target.value)} required><option value="">{t('Select decision')}</option><option value="APPROVED">{t('Approve')}</option><option value="REJECTED">{t('Reject')}</option></select><label htmlFor="compliance-comments">{t('Comments')}</label><textarea id="compliance-comments" value={comments} onChange={e => setComments(e.target.value)} maxLength={5000} rows={4}/><button disabled={busy || !decision}>{busy ? t('Saving…') : t('Submit decision')}</button></form>}{error && <p role="alert" className="notice">{error}</p>}</section>;
}
