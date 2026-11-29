import React, { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router';
import { api, player } from '../api.js';
import { useSession } from '../auth.js';
import CategoryBackdrop from '../backgrounds/CategoryBackdrop.jsx';
import { SignInRequired } from '../maker/errors.jsx';
import { formatDateTime } from './format.js';

export default function AttemptResult() {
  const { attemptId } = useParams();
  const session = useSession();
  if (!session) return <SignInRequired message="Sign in to see your results." hint="Results are saved to your account." />;
  return <SavedResult key={`${session.user.id}/${attemptId}`} attemptId={attemptId} />;
}

function Retake({ quizId }) {
  const [status, setStatus] = useState('loading');
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    const request = new AbortController();
    setStatus('loading');
    api(`/api/quizzes/${quizId}`, { signal: request.signal })
      .then(() => setStatus('available'))
      .catch((error) => {
        if (!request.signal.aborted) setStatus(error.status === 404 ? 'removed' : 'error');
      });
    return () => request.abort();
  }, [quizId, retry]);

  if (status === 'loading') return null;
  if (status === 'removed') return <span className="tag">Quiz removed</span>;
  if (status === 'error') return <button type="button" className="secondary" onClick={() => setRetry((n) => n + 1)}>Recheck quiz availability</button>;
  return <Link className="button-link" to={`/quizzes/${quizId}/play`}>Retake</Link>;
}

function SavedResult({ attemptId }) {
  const [load, setLoad] = useState({ result: null, error: null });

  useEffect(() => {
    const request = new AbortController();
    player.getAttempt(attemptId, request.signal)
      .then((result) => setLoad({ result, error: null }))
      .catch((error) => {
        if (!request.signal.aborted) setLoad({ result: null, error });
      });
    return () => request.abort();
  }, [attemptId]);
  if (load.error) {
    const message = load.error.status === 403
      ? 'This result belongs to another player.'
      : load.error.status === 404 ? 'This result does not exist.' : 'Could not load this result. Try again.';
    return (
      <div role="alert" className="notice">
        <p>{message}</p>
        <Link to="/me/attempts">Go to my history</Link>
      </div>
    );
  }
  if (!load.result) return <p role="status">Loading result…</p>;

  const result = load.result;
  const choiceText = (choiceId) => result.choices?.[String(choiceId)] ?? `Choice ${choiceId}`;

  return (
    <section className="result" aria-labelledby="result-title">
      <CategoryBackdrop quizId={result.quizId} />
      <div className="page-heading">
        <h1 id="result-title">{result.title}</h1>
        <p className="score" aria-label={`Score ${result.score} out of ${result.maxScore}`}>
          Score {result.score}/{result.maxScore}
        </p>
      </div>
      <p className="hint-text">Submitted {formatDateTime(result.submittedAt)} · Attempt {result.attemptId}</p>

      <ol className="feedback">
        {result.questions.map((question, index) => (
          <li key={question.questionId} className={question.correct ? 'is-correct' : 'is-wrong'}>
            <span className="mark" aria-hidden="true">{question.correct ? '✓' : '✗'}</span>
            <div>
              <p className="feedback-question">
                <span className="visually-hidden">{question.correct ? 'Correct. ' : 'Incorrect. '}</span>
                Q{index + 1}. {question.text}
              </p>
              <p className="feedback-detail">
                {question.chosenChoiceId == null ? 'Your answer: blank' : `Your answer: ${choiceText(question.chosenChoiceId)}`}
                {!question.correct && ` · Correct answer: ${choiceText(question.correctChoiceId)}`}
                {` · ${question.points} ${question.points === 1 ? 'point' : 'points'}`}
              </p>
            </div>
          </li>
        ))}
      </ol>

      <div className="editor-actions">
        <Retake quizId={result.quizId} />
        <Link className="button-link secondary" to="/me/attempts">My history</Link>
      </div>
    </section>
  );
}
