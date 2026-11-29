import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { apiFetchText } from '../api/client'
import { useSession } from '../auth/session'

type LoadState =
    | { readonly status: 'loading' }
    | { readonly status: 'ready'; readonly code: string }
    | { readonly status: 'error'; readonly message: string }

export default function Home() {
    const session = useSession()
    const [state, setState] = useState<LoadState>({ status: 'loading' })

    useEffect(() => {
        let active = true

        // The verification endpoint is public: it has to answer before anyone has
        // logged in, so it is on the allowlist in SecurityConfig.
        apiFetchText('/verification', { authenticated: false })
            .then((code) => {
                if (active) {
                    setState({ status: 'ready', code })
                }
            })
            .catch(() => {
                if (active) {
                    setState({ status: 'error', message: 'Could not connect to backend' })
                }
            })

        return () => {
            active = false
        }
    }, [])

    return (
        <div className="home-page">
            <section className="home-hero">
                <h1>Exercise Tracker</h1>

                <p>
                    Track your workouts, review your exercise history,
                    and discover the weather conditions during your activities.
                </p>

                <div className="home-actions">
                    {session === null ? (
                        <>
                            <Link className="button" to="/register">
                                Get started
                            </Link>

                            <Link className="button button-secondary" to="/login">
                                Log in
                            </Link>
                        </>
                    ) : (
                        <Link className="button" to="/activities">
                            View your activities
                        </Link>
                    )}
                </div>
            </section>

            {/* Main features of the application. */}
            <section className="feature-grid">
                <div className="feature-card">
                    <h2>Track Workouts</h2>
                    <p>
                        Record your exercise type, duration, and date
                        in one convenient place.
                    </p>
                </div>

                <div className="feature-card">
                    <h2>Activity History</h2>
                    <p>
                        Review, edit, and manage your previously
                        recorded activities.
                    </p>
                </div>

                <div className="feature-card">
                    <h2>Historical Weather</h2>
                    <p>
                        View temperature, precipitation, and wind
                        conditions from Open-Meteo.
                    </p>
                </div>
            </section>

            <section className="connection-status">
                <h2>Backend Connection</h2>

                {state.status === 'loading' && (
                    <p className="muted">Checking connection...</p>
                )}

                {state.status === 'error' && (
                    <p className="banner banner-error" role="alert">
                        {state.message}
                    </p>
                )}

                {state.status === 'ready' && (
                    <>
                        <p className="connection-success">
                            Connected to backend
                        </p>
                        <p className="small">
                            Verification Code: <code>{state.code}</code>
                        </p>
                    </>
                )}
            </section>
        </div>
    )
}