import React, { useEffect, useState } from 'react';
import { post } from './Auth';

export default function ReviewAssignment({ item, t, onUpdated, readOnly }) {
  const [decision, setDecision] = useState(''), [reasons, setReasons] = useState(['']), [comments, setComments] = useState(''), [review, setReview] = useState(null), [busy, setBusy] = useState(false), [error, setError] = useState('');
  async function loadReview() { const r = await fetch(`/api/cases/${item.id}/review`); if (r.status === 204) { setReview(null); return; } if (!r.ok) throw new Error(t('Unable to load review details.')); setReview(await r.json()); }
  useEffect(() => { setDecision(''); setReasons(['']); setComments(''); setError(''); setReview(null); loadReview().catch(e => setError(e.message)); }, [item.id]);
  async function submit(e) { e.preventDefault(); setBusy(true); setError(''); try {
    const returnReasons = decision === 'REJECTED' ? reasons.map(r => r.trim()).filter(Boolean) : [];
    if (decision === 'REJECTED' && !returnReasons.length) throw new Error(t('Enter at least one return reason.'));
    const r = await post(`/api/cases/${item.id}/review`, JSON.stringify({decision, returnReasons, comments}), 'application/json');
    const data = await r.json(); if (!r.ok) throw new Error(data.error || t('Unable to submit review.'));
    await loadReview(); await onUpdated(data);
  } catch (e) { setError(e.message); } finally { setBusy(false); } }
  if (item.status !== 'Pending Review' || readOnly) return review ? <section className="review-record"><h3>{t('Review decision')}</h3><p><strong>{t('Decision')}:</strong> {t(review.decision)}</p>{review.returnReasons.length > 0 && <><strong>{t('Return reasons')}</strong><ul>{review.returnReasons.map((reason, i) => <li key={i}>{reason}</li>)}</ul></>}<p><strong>{t('Comments')}:</strong> {review.comments || t('None')}</p><p><strong>{t('Reviewed by')}:</strong> {review.reviewedBy}</p></section> : null;
  return <form className="review-form" onSubmit={submit}><h3>{t('Review assignment')}</h3><label htmlFor="review-decision">{t('Decision')}</label><select id="review-decision" value={decision} onChange={e => setDecision(e.target.value)} required><option value="">{t('Select decision')}</option><option value="APPROVED">{t('Approve')}</option><option value="REJECTED">{t('Reject')}</option></select>
    {decision === 'REJECTED' && <fieldset className="return-reasons"><legend>{t('Return reasons')}</legend>{reasons.map((reason, i) => <div className="reason-row" key={i}><label className="sr-only" htmlFor={`reason-${i}`}>{t('Return reason')} {i + 1}</label><input id={`reason-${i}`} value={reason} maxLength={500} onChange={e => setReasons(reasons.map((r, n) => n === i ? e.target.value : r))} placeholder={t('Enter a return reason')}/>{reasons.length > 1 && <button type="button" className="secondary" onClick={() => setReasons(reasons.filter((_, n) => n !== i))}>{t('Remove')}</button>}</div>)}<button type="button" className="secondary" disabled={reasons.length >= 20} onClick={() => setReasons([...reasons, ''])}>{t('Add reason')}</button></fieldset>}
    <label htmlFor="review-comments">{t('Comments')}</label><textarea id="review-comments" value={comments} onChange={e => setComments(e.target.value)} maxLength={5000} rows={4} placeholder={t('Add comments')}/>{error && <p className="notice" role="alert">{error}</p>}<button type="submit" disabled={busy || !decision}>{busy ? t('Saving…') : t('Submit decision')}</button></form>;
}
