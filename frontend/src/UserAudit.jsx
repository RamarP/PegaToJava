import React, { useEffect, useState } from 'react';

const labels = { username: 'Username', role: 'Role', email: 'Email', locale: 'Language', manager_username: 'Reporting manager', mfr_code: 'MFR Code', mfr_adviser_type: 'Financial representative type', mfr_regions: 'Regions', mfr_transit: 'Transit', assistants: 'Admin Assistants', manager_type: 'Manager type', manager_coverage: 'Coverage', representatives: 'Financial Planners', fpc_reviewer: 'Is FPC Reviewer', reviewer_type: 'Reviewer Type', bco_work_pool: 'BCO Work Pool', administrative_work_pool: 'Administrative Work Pool', password_changed: 'Password' };
const roles = { ADMIN: 'Administrator', USER: 'User', REGIONAL_DIRECTOR: 'Regional Manager/Branch Manager', MUTUAL_FUND_REPRESENTATIVE: 'Mutual Fund Representative', ADMIN_ASSISTANT: 'Admin Assistant', COMPLIANCE_OFFICER: 'Compliance Officer', COMPLIANCE_OFFICER_MANAGER: 'Compliance Officer Manager', HEAD_OFFICE_USER: 'Head Office User', FINANCIAL_PLANNER: 'Financial Planner', FINANCIAL_ADVISER: 'Financial Adviser', SEM: 'SEM' };
const isEmpty = value => value == null || value === '' || (Array.isArray(value) && value.length === 0);
function formatValue(value, t, key) {
  if (isEmpty(value)) return t('Not provided');
  if (key === 'role') return t(roles[value] || value);
  if (key === 'locale') return value === 'en-CA' ? t('English') : value === 'fr-CA' ? t('French') : value;
  if (typeof value === 'boolean') return t(value ? 'Yes' : 'No');
  if (Array.isArray(value)) return value.map(item => formatValue(item, t)).join(', ');
  if (typeof value === 'object') return Object.entries(value).map(([name, item]) => `${name.replaceAll('_', ' ')}: ${formatValue(item, t)}`).join('; ');
  return String(value);
}
function Details({ details, t }) {
  const snapshot = details.added || details.removed;
  const row = (key, value) => <div key={key}><dt>{t(labels[key] || key.replaceAll('_', ' '))}</dt><dd>{formatValue(value, t, key)}</dd></div>;
  if (snapshot) {
    const account = ['username', 'role', 'email', 'locale'];
    const relevant = { MUTUAL_FUND_REPRESENTATIVE: ['mfr_adviser_type', 'mfr_code', ...(snapshot.mfr_adviser_type === 'FP' ? ['mfr_regions'] : snapshot.mfr_adviser_type === 'FA' ? ['mfr_transit'] : []), 'assistants'], REGIONAL_DIRECTOR: ['manager_type', 'manager_coverage'], SEM: ['manager_coverage'], ADMIN_ASSISTANT: ['mfr_code', 'manager_coverage', 'representatives'], COMPLIANCE_OFFICER: ['fpc_reviewer', 'reviewer_type', 'bco_work_pool', 'administrative_work_pool'] };
    const fields = relevant[snapshot.role] || [];
    const extras = Object.keys(snapshot).filter(key => !account.includes(key) && !fields.includes(key) && !isEmpty(snapshot[key]) && !(key === 'fpc_reviewer' && snapshot[key] === false));
    return <><h4>{t('Account')}</h4><dl className="audit-details">{account.filter(key => key in snapshot).map(key => row(key, snapshot[key]))}</dl>{(fields.length > 0 || extras.length > 0) && <><h4>{t('Additional details')}</h4><dl className="audit-details">{[...fields, ...extras].filter(key => key in snapshot).map(key => row(key, snapshot[key]))}</dl></>}</>;
  }
  const changes = Object.entries(details);
  if (!changes.length) return <p>{t('No details changed.')}</p>;
  return <dl className="audit-details">{changes.map(([key, value]) => <div key={key}><dt>{t(labels[key] || key.replaceAll('_', ' '))}</dt><dd>{key === 'password_changed' ? t('Password changed') : `${formatValue(value.before, t, key)} → ${formatValue(value.after, t, key)}`}</dd></div>)}</dl>;
}
export default function UserAudit({ t, locale }) {
  const [page, setPage] = useState(0), [data, setData] = useState(null), [error, setError] = useState(''), [loading, setLoading] = useState(true);
  useEffect(() => { let active = true; setLoading(true); setError(''); fetch(`/api/users/audit?page=${page}&size=50`).then(r => { if (!r.ok) throw new Error(t('Unable to load user audit.')); return r.json(); }).then(result => { if (active) setData(result); }).catch(e => { if (active) { setData(null); setError(e.message); } }).finally(() => { if (active) setLoading(false); }); return () => { active = false; }; }, [page, locale]);
  return <section className="user-audit"><div className="section-head"><h2>{t('User administration audit')}</h2><span>{(data?.totalElements || 0).toLocaleString(locale)} {t('total')}</span></div><p className="audit-intro">{t('History of user onboarding and administration changes.')}</p>{error && <p className="notice" role="alert">{error}</p>}<div className="table-wrap"><table><thead><tr><th scope="col">{t('Performed at')}</th><th scope="col">{t('Performed by')}</th><th scope="col">{t('User')}</th><th scope="col">{t('Action')}</th><th scope="col">{t('What changed')}</th></tr></thead><tbody>{data?.content.map(entry => <tr key={entry.id}><td>{new Date(entry.performedAt).toLocaleString(locale)}</td><td>{entry.actor}</td><td>{entry.targetUsername}</td><td>{t(({ CREATE: 'User added', UPDATE: 'User updated', DELETE: 'User deleted' })[entry.action] || entry.action)}</td><td className="audit-changes"><details><summary>{t('View details')}</summary><Details details={entry.details} t={t}/></details></td></tr>)}</tbody></table>{loading ? <p className="empty">{t('Loading audit history…')}</p> : data && !data.content.length && <p className="empty">{t('No user changes recorded yet.')}</p>}</div><div className="pagination"><button className="secondary" disabled={loading || page === 0} onClick={() => setPage(page - 1)}>{t('Previous')}</button><span>{t('Page')} {data?.totalPages ? page + 1 : 0} {t('of')} {data?.totalPages || 0}</span><button className="secondary" disabled={loading || !data || page + 1 >= data.totalPages} onClick={() => setPage(page + 1)}>{t('Next')}</button></div></section>;
}
