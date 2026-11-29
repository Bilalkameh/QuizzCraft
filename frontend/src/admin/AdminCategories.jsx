import React, { useEffect, useState } from 'react';
import { Navigate, useLocation } from 'react-router';
import { api, getCategories } from '../api.js';
import { useSession } from '../auth.js';

const categoriesPath = '/api/admin/categories';

export default function AdminCategories() {
  const session = useSession();
  const { pathname } = useLocation();
  if (!session) return <Navigate to="/signin" state={{ from: pathname }} replace />;
  if (session.user.role !== 'ADMIN') return <p role="alert">Access denied.</p>;
  return <CategoryManager />;
}

function CategoryManager() {
  const [categories, setCategories] = useState(null);
  const [loadError, setLoadError] = useState('');

  useEffect(() => {
    const request = new AbortController();
    getCategories(request.signal).then(setCategories).catch((error) => {
      if (!request.signal.aborted) setLoadError(error.message);
    });
    return () => request.abort();
  }, []);

  function updateCategory(category) {
    setCategories((current) => current.some(({ id }) => id === category.id)
      ? current.map((item) => item.id === category.id ? category : item)
      : [...current, category].sort((a, b) => a.id - b.id));
  }

  return (
    <section className="category-admin">
      <h1>Manage categories</h1>
      <p>Retired categories remain available in catalog filters, and their names remain reserved.</p>
      {loadError && <p role="alert">{loadError}</p>}
      {!categories && !loadError && <p role="status">Loading categories…</p>}
      {categories && (
        <>
          <CategoryForm onUpdate={updateCategory} />
          <ul className="category-admin-list">
            {categories.map((category) => (
              <li key={category.id}>
                <CategoryForm category={category} onUpdate={updateCategory} />
              </li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}

function CategoryForm({ category, onUpdate }) {
  const [name, setName] = useState(category?.name ?? '');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [pending, setPending] = useState(false);
  const label = category ? `Name for ${category.name}` : 'New category name';

  async function change(action) {
    setError('');
    setNotice('');
    const trimmed = name.trim();
    if (action !== 'retire' && !trimmed) {
      setError('Enter a category name');
      return;
    }
    setPending(true);
    try {
      const body = { name: trimmed };
      const path = category ? `${categoriesPath}/${category.id}` : categoriesPath;
      const updated = action === 'retire'
        ? await api(`${path}/retire`, { method: 'POST' })
        : await api(path, { method: category ? 'PATCH' : 'POST', body });
      onUpdate(updated);
      setName(category ? updated.name : '');
      setNotice({ create: 'Category created.', rename: 'Category renamed.', retire: 'Category retired.' }[action]);
    } catch (failure) {
      setError([failure.message, ...(failure.fieldErrors ?? []).map((field) => field.message)].join(' '));
    } finally {
      setPending(false);
    }
  }

  return (
    <form onSubmit={(event) => {
      event.preventDefault();
      change(category ? 'rename' : 'create');
    }}>
      {category && <p><strong>{category.name}</strong> · {category.status === 'RETIRED' ? 'Retired' : 'Active'}</p>}
      <div className="category-admin-actions">
        <label className="stacked">
          {label}
          <input value={name} onChange={(event) => setName(event.target.value)} disabled={pending} />
        </label>
        <button disabled={pending}>{category ? 'Rename' : 'Create category'}</button>
        {category?.status === 'ACTIVE' && (
          <button type="button" disabled={pending} onClick={() => change('retire')}>Retire</button>
        )}
      </div>
      {error && <p role="alert">{error}</p>}
      {notice && <p role="status">{notice}</p>}
    </form>
  );
}
