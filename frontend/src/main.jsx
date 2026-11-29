import React from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter, NavLink, Route, Routes } from 'react-router';
import AccountMenu from './account/AccountMenu.jsx';
import Register from './account/Register.jsx';
import SignIn from './account/SignIn.jsx';
import AdminQuizzes from './admin/AdminQuizzes.jsx';
import { useSession } from './auth.js';
import Catalog from './catalog/Catalog.jsx';
import MyQuizzes from './maker/MyQuizzes.jsx';
import QuizEditor from './maker/QuizEditor.jsx';
import AttemptResult from './player/AttemptResult.jsx';
import MyHistory from './player/MyHistory.jsx';
import PlayQuiz from './player/PlayQuiz.jsx';
import './styles.css';

function CatalogPage() {
  return (
    <>
      <h1>Quiz catalog</h1>
      <Catalog />
    </>
  );
}

function NotFound() {
  return <p role="alert">This page does not exist.</p>;
}

function AdminLink() {
  const session = useSession();
  return session?.user.role === 'ADMIN' ? <NavLink to="/admin/quizzes">Admin</NavLink> : null;
}

createRoot(document.getElementById('root')).render(
  <BrowserRouter>
    <header className="top-bar">
      <span className="brand">QuizzCraft</span>
      <nav aria-label="Main">
        <NavLink to="/" end>Catalog</NavLink>
        <NavLink to="/my/quizzes">My quizzes</NavLink>
        <NavLink to="/me/attempts">My history</NavLink>
        <AdminLink />
      </nav>
      <AccountMenu />
    </header>
    <main>
      <Routes>
        <Route path="/" element={<CatalogPage />} />
        <Route path="/signin" element={<SignIn />} />
        <Route path="/register" element={<Register />} />
        <Route path="/my/quizzes" element={<MyQuizzes />} />
        <Route path="/my/quizzes/:quizId/edit" element={<QuizEditor />} />
        <Route path="/quizzes/:quizId/play" element={<PlayQuiz />} />
        <Route path="/attempts/:attemptId" element={<AttemptResult />} />
        <Route path="/me/attempts" element={<MyHistory />} />
        <Route path="/admin/quizzes" element={<AdminQuizzes />} />
        <Route path="*" element={<NotFound />} />
      </Routes>
    </main>
  </BrowserRouter>,
);
