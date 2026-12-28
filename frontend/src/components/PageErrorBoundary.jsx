import React, { Component } from 'react';
import { useLocation } from 'react-router-dom';
import { Button } from './ui';

// React only offers error boundaries as class components.
class ErrorBoundary extends Component {
  state = { failed: false };

  static getDerivedStateFromError() {
    return { failed: true };
  }

  componentDidUpdate(prevProps, prevState) {
    // Another route gets a fresh chance; `prevState` keeps the route that just failed from retrying forever.
    if (prevState.failed && prevProps.resetKey !== this.props.resetKey) {
      // oxlint-disable-next-line react/no-did-update-set-state -- guarded, runs once per route change
      this.setState({ failed: false });
    }
  }

  render() {
    if (!this.state.failed) {
      return this.props.children;
    }
    return (
      <div role="alert" className="m-4 rounded-3xl border border-line bg-card py-20 px-4 flex flex-col items-center gap-4 text-center">
        <p className="text-sm font-bold text-ink">No pudimos cargar esta pantalla.</p>
        <Button variant="brand" onClick={() => window.location.reload()}>Recargar</Button>
      </div>
    );
  }
}

/** Keeps a failed page (a chunk that no longer exists, a render error) from unmounting the whole app. */
export default function PageErrorBoundary({ children }) {
  const { pathname } = useLocation();
  return <ErrorBoundary resetKey={pathname}>{children}</ErrorBoundary>;
}
