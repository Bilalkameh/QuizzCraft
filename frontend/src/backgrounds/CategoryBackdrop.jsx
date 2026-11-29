import React, { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import { api } from '../api.js';
import entertainment from './entertainment.svg';
import geography from './geography.svg';
import mathematics from './mathematics.svg';
import people from './people.svg';
import science from './science.svg';

// One original picture per category, matched by category name (case-insensitive). A category without a
// picture, such as one an admin adds later, simply shows no background.
const PICTURES = { entertainment, geography, mathematics, people, science };

export function pictureForCategory(name) {
  return PICTURES[name?.trim().toLowerCase()] ?? null;
}

/**
 * Full-page background behind a quiz, chosen by the quiz's category. The category comes from the public
 * quiz detail (GET /api/quizzes/{id}). A removed or unknown quiz returns 404, so it shows no background.
 * The picture is rendered into <body> so it covers the whole page behind the content, and a body class
 * lets the quiz panel turn into a readable card on top of it.
 */
export default function CategoryBackdrop({ quizId }) {
  const [picture, setPicture] = useState(null);

  useEffect(() => {
    if (quizId == null) return undefined;
    const request = new AbortController();
    api(`/api/quizzes/${quizId}`, { signal: request.signal })
      .then((quiz) => setPicture(pictureForCategory(quiz?.category?.name)))
      .catch(() => {
        if (!request.signal.aborted) setPicture(null);
      });
    return () => request.abort();
  }, [quizId]);

  useEffect(() => {
    if (!picture) return undefined;
    document.body.classList.add('has-category-backdrop');
    return () => document.body.classList.remove('has-category-backdrop');
  }, [picture]);

  if (!picture) return null;
  return createPortal(
    <div className="category-backdrop" style={{ backgroundImage: `url("${picture}")` }} aria-hidden="true" />,
    document.body,
  );
}
