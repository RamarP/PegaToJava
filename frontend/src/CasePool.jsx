import React, { useEffect, useState } from 'react';

export default function CasePool({ locale, t, onOpen }) {
  const [page, setPage] = useState(0), [data, setData] = useState(null), [error, setError] = useState(''), [loading, setLoading] = useState(true), [reload, setReload] = useState(0);
  useEffect(() => { let active = true; setLoading(true); setError('');
    fetch(`/api/compliance-workbasket?page=${page}&size=50`).then(r => { if (!r.ok) throw new Error(t('Unable to load case pool.')); return r.json(); }).then(value => { if (active) setData(value); }).catch(e => { if (active) { setData(null); setError(e.message); } }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [page, reload, locale]);
  return <section><header><div><p className="eyebrow">{t('CASE MANAGEMENT')}</p><h1>{t('Pool of Cases')}</h1><p>{t('Cases in the Compliance Approval workbasket.')}</p></div><button className="secondary" onClick={() => setReload(n => n + 1)}>{t('Refresh')}</button></header>
    {error && <p className="notice" role="alert">{error}</p>}
    <div className="section-head"><h2>{t('Pool of Cases')}</h2><span>{(data?.totalElements || 0).toLocaleString(locale)} {t('total')}</span></div>
    <div className="table-wrap"><table><thead><tr><th scope="col">{t('Case number')}</th><th scope="col">{t('First name')}</th><th scope="col">{t('Last name')}</th><th scope="col">{t('Status')}</th><th scope="col">{t('Assigned to')}</th><th scope="col">{t('Created')}</th><th scope="col">{t('Action')}</th></tr></thead><tbody>{data?.content.map(c => <tr key={c.id}><td>{c.caseNumber}</td><td>{c.firstName}</td><td>{c.lastName}</td><td>{t(c.status)}</td><td>{t(c.workbasket)}</td><td>{new Date(c.createdAt).toLocaleString(locale)}</td><td><button type="button" className="open-case" aria-label={`${t('Open case')} ${c.caseNumber}`} onClick={() => onOpen(c.id)}>{t('Open')}</button></td></tr>)}</tbody></table>{loading ? <p className="empty">{t('Loading cases…')}</p> : !error && !data?.content.length && <p className="empty">{t('No cases in the Compliance Approval workbasket.')}</p>}</div>
    <div className="pagination"><button className="secondary" disabled={loading || page === 0} onClick={() => setPage(page - 1)}>{t('Previous')}</button><span aria-live="polite">{t('Page')} {data?.totalPages ? page + 1 : 0} {t('of')} {(data?.totalPages || 0).toLocaleString(locale)}</span><button className="secondary" disabled={loading || page + 1 >= (data?.totalPages || 0)} onClick={() => setPage(page + 1)}>{t('Next')}</button></div>
  </section>;
}
