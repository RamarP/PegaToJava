import React, { useEffect, useRef, useState } from 'react';
import { post } from './Auth';

export default function KycRecords({ t, locale, onOpen }) {
  const [data, setData] = useState(null), [status, setStatus] = useState('unassigned'), [page, setPage] = useState(0), [people, setPeople] = useState([]), [selected, setSelected] = useState([]), [assignee, setAssignee] = useState(''), [error, setError] = useState(''), [dialogError, setDialogError] = useState(''), [busy, setBusy] = useState(false);
  const dialog = useRef(null), selectAll = useRef(null);
  async function load() {
    const [records, assignees] = await Promise.all([fetch(`/api/kyc-records?status=${status}&page=${page}&size=50`), fetch('/api/kyc-records/assignees')]);
    if (!records.ok || !assignees.ok) throw new Error(t('Unable to load KYC records.'));
    setData(await records.json()); setPeople(await assignees.json());
  }
  useEffect(() => { setData(null); setSelected([]); load().catch(e => setError(e.message)); }, [page, status]);
  const ids = data?.content.map(r => r.id) || [];
  const allSelected = ids.length > 0 && ids.every(id => selected.includes(id));
  useEffect(() => { if (selectAll.current) selectAll.current.indeterminate = selected.length > 0 && !allSelected; }, [selected, allSelected]);
  async function assign(e) {
    e.preventDefault(); setBusy(true); setDialogError('');
    try {
      const response = await post('/api/kyc-records/assign', JSON.stringify({recordIds: selected, username: assignee}), 'application/json');
      if (!response.ok) throw new Error(t(response.status === 409 ? 'One or more records are no longer available. Refresh and select again.' : 'Unable to assign records.'));
      dialog.current.close(); setSelected([]); setAssignee(''); setPage(0); setStatus('assigned');
    } catch (e) { setDialogError(e.message); } finally { setBusy(false); }
  }
  function openDialog() { setAssignee(''); setDialogError(''); dialog.current.showModal(); }
  return <section><div className="section-head"><h2>{t('KYC')}</h2><span>{(data?.totalElements || 0).toLocaleString(locale)} {t('total')}</span></div>
    <div className="case-tabs" aria-label={t('KYC records')}><button type="button" className={status === 'unassigned' ? 'active' : ''} aria-pressed={status === 'unassigned'} onClick={() => { setStatus('unassigned'); setPage(0); setError(''); }}>{t('Unassigned')}</button><button type="button" className={status === 'assigned' ? 'active' : ''} aria-pressed={status === 'assigned'} onClick={() => { setStatus('assigned'); setPage(0); setError(''); }}>{t('Assigned')}</button></div>
    {error && <p role="alert" className="notice">{error}</p>}
    {status === 'unassigned' && <div className="kyc-toolbar"><label><input ref={selectAll} type="checkbox" checked={allSelected} disabled={!ids.length || busy} onChange={e => setSelected(e.target.checked ? ids : [])}/>{t('Select all on this page')}</label><span aria-live="polite">{selected.length} {t('selected')}</span><button type="button" disabled={!selected.length || busy} onClick={openDialog}>{t('Assign')}</button></div>}
    <div className="table-wrap"><table><thead><tr>{status === 'unassigned' ? <th scope="col"><span className="sr-only">{t('Select record')}</span></th> : <th scope="col">{t('Case number')}</th>}<th scope="col">{t('First name')}</th><th scope="col">{t('Last name')}</th><th scope="col">{t('Date of birth')}</th><th scope="col">{t('Imported')}</th>{status === 'assigned' && <th scope="col">{t('Assigned to')}</th>}</tr></thead><tbody>{data?.content.map(r => <tr key={r.id}>{status === 'unassigned' ? <td><input type="checkbox" aria-label={`${t('Select record')} ${r.first_name} ${r.last_name}`} checked={selected.includes(r.id)} onChange={e => setSelected(e.target.checked ? [...selected, r.id] : selected.filter(id => id !== r.id))}/></td> : <td><button type="button" className="case-number-link" onClick={() => onOpen(r.case_id)}>{`KYC-${r.case_id}`}</button></td>}<td>{r.first_name}</td><td>{r.last_name}</td><td>{r.dob}</td><td>{new Date(r.imported_at).toLocaleString(locale)}</td>{status === 'assigned' && <td>{r.assigned_username || t('Unassigned')}</td>}</tr>)}</tbody></table>{data && !data.content.length && <p className="empty">{t(status === 'assigned' ? 'No KYC records have been assigned yet.' : 'No imported KYC records are awaiting assignment.')}</p>}</div>
    <div className="pagination"><button className="secondary" disabled={page === 0 || busy} onClick={() => setPage(page - 1)}>{t('Previous')}</button><span>{t('Page')} {data?.totalPages ? page + 1 : 0} {t('of')} {data?.totalPages || 0}</span><button className="secondary" disabled={!data || page + 1 >= data.totalPages || busy} onClick={() => setPage(page + 1)}>{t('Next')}</button></div>
    <dialog ref={dialog} className="kyc-dialog" aria-labelledby="assign-dialog-title" onCancel={e => { if (busy) e.preventDefault(); }}><form onSubmit={assign}><h2 id="assign-dialog-title">{t('Assign KYC records')}</h2><p>{selected.length} {t('selected')}</p><label htmlFor="kyc-assignee">{t('Assign to')}</label><select id="kyc-assignee" value={assignee} onChange={e => setAssignee(e.target.value)} required disabled={busy} autoFocus><option value="">{t('Select a Mutual Fund Representative')}</option>{people.map(p => <option key={p.username} value={p.username}>{p.username}</option>)}</select>{people.length === 0 && <p>{t('No Mutual Fund Representatives are available.')}</p>}{dialogError && <p role="alert">{dialogError}</p>}<div className="kyc-dialog-actions"><button type="button" className="secondary" disabled={busy} onClick={() => dialog.current.close()}>{t('Cancel')}</button><button type="submit" disabled={!assignee || busy}>{busy ? t('Assigning…') : t('Assign')}</button></div></form></dialog>
  </section>;
}
