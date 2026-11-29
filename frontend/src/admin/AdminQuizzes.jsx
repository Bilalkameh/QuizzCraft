import React, { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router';
import { api } from '../api.js';
import { useSession } from '../auth.js';
import { SignInRequired } from '../maker/errors.jsx';

function RemovalDialog({ quiz, onCancel, onRemoved }) {
  const dialog = useRef(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  useEffect(() => {
    const element = dialog.current;
    element.showModal();
    return () => element.close();
  }, []);

  function cancel() {
    dialog.current.close();
    onCancel();
  }

  async function confirm() {
    setBusy(true);
    setError(null);
    try {
      await api(`/api/admin/quizzes/${quiz.quizId}`, { method: 'DELETE' });
      if (dialog.current) {
        dialog.current.close();
        onRemoved(quiz);
      }
    } catch (failure) {
      setBusy(false);
      setError(failure.status === 403 ? 'Only an admin can remove a quiz.' : 'Could not remove the quiz. Try again.');
    }
  }

  return (
    <dialog ref={dialog} className="removal-dialog" aria-labelledby="remove-title" aria-describedby="remove-description"
      onCancel={(event) => { event.preventDefault(); if (!busy) cancel(); }}>
      <h2 id="remove-title">Remove {quiz.title}?</h2>
      <p id="remove-description">Players will no longer be able to open or play this quiz. They can still see their previous results.</p>
      {error && <p role="alert" className="error-text">{error}</p>}
      <div className="dialog-actions">
        <button type="button" className="secondary" onClick={cancel} disabled={busy}>Cancel</button>
        <button type="button" className="remove-action" onClick={confirm} disabled={busy}>
          {busy ? 'Removing…' : 'Confirm removal'}
        </button>
      </div>
    </dialog>
  );
}

function PublishedQuizzes() {
  const [items, setItems] = useState(null);
  const [failed, setFailed] = useState(false);
  const [reload, setReload] = useState(0);
  const [selected, setSelected] = useState(null);
  const [notice, setNotice] = useState('');
  const heading = useRef(null);

  useEffect(() => {
    const request = new AbortController();
    setFailed(false);
    api('/api/quizzes', { signal: request.signal })
      .then(({ items }) => setItems(items))
      .catch(() => { if (!request.signal.aborted) setFailed(true); });
    return () => request.abort();
  }, [reload]);

  function removed(quiz) {
    setItems((current) => current.filter((item) => item.quizId !== quiz.quizId));
    setSelected(null);
    setNotice(`${quiz.title} was removed.`);
    heading.current.focus();
  }

  return (
    <section aria-labelledby="admin-quizzes-title">
      <h1 ref={heading} tabIndex={-1} id="admin-quizzes-title">Manage published quizzes</h1>
      {notice && <p role="status" className="success-text">{notice}</p>}
      {failed && (
        <div role="alert" className="notice">
          <p>Could not load published quizzes.</p>
          <button type="button" onClick={() => setReload((value) => value + 1)}>Try again</button>
        </div>
      )}
      {!failed && !items && <p role="status">Loading quizzes…</p>}
      {items?.length === 0 && <p>No published quizzes.</p>}
      {items?.length > 0 && (
        <table className="my-quizzes">
          <thead>
            <tr><th scope="col">Quiz</th><th scope="col">Category</th><th scope="col">Action</th></tr>
          </thead>
          <tbody>
            {items.map((quiz) => (
              <tr key={quiz.quizId}>
                <th scope="row">{quiz.title}</th>
                <td>{quiz.category.name}</td>
                <td><button type="button" className="remove-outline" onClick={() => setSelected(quiz)}>Remove</button></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {selected && <RemovalDialog quiz={selected} onCancel={() => setSelected(null)} onRemoved={removed} />}
    </section>
  );
}

export default function AdminQuizzes() {
  const session = useSession();
  if (!session) return <SignInRequired message="Sign in to manage published quizzes." hint={null} />;
  if (session.user.role !== 'ADMIN') {
    return (
      <section>
        <h1>Not allowed</h1>
        <p>Only admins can manage published quizzes.</p>
        <Link to="/">Back to the catalog</Link>
      </section>
    );
  }
  return <PublishedQuizzes />;
}
