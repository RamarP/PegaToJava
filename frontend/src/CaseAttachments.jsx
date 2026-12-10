import React, { useEffect, useRef, useState } from 'react';
import { post } from './Auth';

export default function CaseAttachments({ item, t, onUploaded, readOnly }) {
  const [files, setFiles] = useState([]), [error, setError] = useState(''), [busy, setBusy] = useState(false), [dragging, setDragging] = useState(false);
  const picker = useRef(null);
  const finalized = readOnly || ['APPROVED', 'UNAPPROVED', 'REJECTED', 'Resolved-Completed'].includes(item.status);
  async function load() { const r = await fetch(`/api/cases/${item.id}/attachments`); if (!r.ok) throw new Error(t('Unable to load attachments.')); setFiles(await r.json()); }
  useEffect(() => { setFiles([]); setError(''); load().catch(e => setError(e.message)); }, [item.id]);
  async function upload(selected) {
    if (finalized || busy || !selected.length) return;
    setBusy(true); setError('');
    try {
      for (const file of selected) {
        const body = new FormData(); body.append('file', file);
        const r = await post(`/api/cases/${item.id}/attachments`, body);
        if (!r.ok) { let data; try { data = await r.json(); } catch {} throw new Error(data?.error || t('Unable to upload attachment.')); }
      }
      await load(); await onUploaded();
    } catch (e) { setError(e.message); await load().catch(() => {}); }
    finally { setBusy(false); if (picker.current) picker.current.value = ''; }
  }
  return <section><h3>{t('Attachments')}</h3>
    {!finalized && <div className={`attachment-drop ${dragging ? 'dragging' : ''}`} onDragOver={e => { e.preventDefault(); setDragging(true); }} onDragLeave={() => setDragging(false)} onDrop={e => { e.preventDefault(); setDragging(false); upload(Array.from(e.dataTransfer.files)); }}><p>{t('Drag and drop files here, or choose files.')}</p><input ref={picker} type="file" multiple hidden id={`attachment-${item.id}`} onChange={e => upload(Array.from(e.target.files))}/><button type="button" className="secondary" disabled={busy} aria-describedby={`attachment-help-${item.id}`} onClick={() => picker.current?.click()}>{busy ? t('Uploading…') : t('Choose files')}</button><p id={`attachment-help-${item.id}`}>{t('Maximum 10 MB per file.')}</p></div>}
    {files.length ? <ul className="attachment-list">{files.map(file => <li key={file.id}><a href={`/api/cases/${item.id}/attachments/${file.id}`}>{file.filename}</a><span>{file.uploaded_by}</span></li>)}</ul> : <p>{t('No attachments yet.')}</p>}{error && <p className="notice" role="alert">{error}</p>}
  </section>;
}
