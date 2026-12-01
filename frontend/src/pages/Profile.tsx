import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { ApiError } from '../api/client'
import {
  deleteProfile,
  draftFrom,
  getProfile,
  toPayload,
  updateProfile,
  validateDraft,
  EMAIL_MAX_LENGTH,
  NAME_MAX_LENGTH,
  USERNAME_MAX_LENGTH,
} from '../api/users'
import type { Profile as ProfileData, ProfileDraft } from '../api/users'
import { clearSession, saveSession, useSession } from '../auth/session'

type LoadState =
  | { readonly status: 'loading' }
  | { readonly status: 'ready'; readonly profile: ProfileData }
  | { readonly status: 'error'; readonly message: string }

export default function Profile() {
  const session = useSession()
  const [state, setState] = useState<LoadState>({ status: 'loading' })

  const [draft, setDraft] = useState<ProfileDraft | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})

  /** True once Delete has been pressed once and the confirmation is showing. */
  const [confirmingDelete, setConfirmingDelete] = useState(false)
  const [deleting, setDeleting] = useState(false)
  const [deleteError, setDeleteError] = useState<string | null>(null)

  // RequireAuth guarantees a session before this renders, but the effect below
  // depends on the id, so read it defensively rather than asserting.
  const userId = session?.userId
  const token = session?.token

  useEffect(() => {
    if (userId === undefined) {
      return
    }

    let active = true

    /*
     * GET /users/{userId}. The server rejects a token whose subject is a
     * different id with a 403 before the handler runs, so there is nothing to
     * check here -- and nothing that could be trusted if there were.
     */
    getProfile(userId)
      .then((profile) => {
        if (!active) {
          return
        }
        setState({ status: 'ready', profile })
        setDraft(draftFrom(profile))
      })
      .catch((caught: unknown) => {
        if (!active) {
          return
        }
        // A 401 has already cleared the session inside the fetch helper, which
        // sends RequireAuth to /login; there is nothing useful to show here.
        setState({
          status: 'error',
          message:
            caught instanceof ApiError && caught.status === 404
              ? 'This account no longer exists. Log in again to continue.'
              : caught instanceof Error
                ? caught.message
                : 'Could not load your profile.',
        })
      })

    return () => {
      active = false
    }
  }, [userId])

  function updateDraft(field: keyof ProfileDraft, value: string) {
    setDraft((current) => (current === null ? current : { ...current, [field]: value }))
    setSaved(false)
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()

    if (userId === undefined || draft === null) {
      return
    }

    // Same rules the server applies, so an obvious mistake costs no round trip.
    const localErrors = validateDraft(draft)
    if (Object.keys(localErrors).length > 0) {
      setFieldErrors(localErrors)
      setFormError(null)
      setSaved(false)
      return
    }

    setSaving(true)
    setSaved(false)
    setFormError(null)
    setFieldErrors({})

    try {
      const updated = await updateProfile(userId, toPayload(draft))
      setState({ status: 'ready', profile: updated })
      setDraft(draftFrom(updated))
      setSaved(true)

      /*
       * The nav bar greets the user by the username held in the session, so a
       * changed username has to be written back or the greeting goes stale
       * until the next login. The token is unchanged and still valid: its
       * subject is the user id, which an edit never touches.
       */
      if (token !== undefined && updated.username !== session?.username) {
        saveSession({ token, userId, username: updated.username })
      }
    } catch (caught) {
      if (caught instanceof ApiError) {
        // A 401 already cleared the session; RequireAuth is about to redirect.
        if (caught.status === 401) {
          return
        }
        setFormError(caught.message)
        setFieldErrors(caught.fields ?? {})
        return
      }
      setFormError('Could not save your profile. Please try again.')
    } finally {
      setSaving(false)
    }
  }

  async function handleDelete() {
    if (userId === undefined) {
      return
    }

    setDeleting(true)
    setDeleteError(null)

    try {
      await deleteProfile(userId)

      /*
       * The account is gone, and with it every activity it owned. The token is
       * still validly signed -- a stateless JWT cannot be revoked -- so it has
       * to be dropped here or the next request would answer 404 with no
       * explanation. Clearing the session is all that is needed to leave:
       * RequireAuth subscribes to it and redirects this protected route to
       * /login as soon as the state changes, which is the same path a logout
       * takes.
       */
      clearSession()
    } catch (caught) {
      setDeleting(false)
      if (caught instanceof ApiError) {
        if (caught.status === 401) {
          return
        }
        setDeleteError(
          caught.status === 404
            ? 'This account has already been deleted. Log in again to continue.'
            : caught.message,
        )
        return
      }
      setDeleteError('Could not delete your account. Please try again.')
    }
  }

  return (
    <div className="narrow">
      <h1>Your Profile</h1>

      {state.status === 'loading' && <p className="muted">Loading your profile...</p>}

      {state.status === 'error' && (
        <p className="banner banner-error" role="alert">
          {state.message}
        </p>
      )}

      {state.status === 'ready' && draft !== null && (
        <>
          <section className="card" aria-labelledby="profile-form-heading">
            <h2 id="profile-form-heading" className="card-heading">
              Account details
            </h2>

            {formError !== null && (
              <p className="banner banner-error" role="alert">
                {formError}
              </p>
            )}

            {saved && (
              <p className="banner banner-success" role="status">
                Your profile has been saved.
              </p>
            )}

            <form className="form" onSubmit={handleSubmit}>
              <label htmlFor="profile-name">Name</label>
              <input
                id="profile-name"
                name="name"
                autoComplete="name"
                maxLength={NAME_MAX_LENGTH}
                value={draft.name}
                onChange={(event) => updateDraft('name', event.target.value)}
                required
              />
              {fieldErrors.name !== undefined && (
                <span className="field-error">{fieldErrors.name}</span>
              )}

              <label htmlFor="profile-username">Username</label>
              <input
                id="profile-username"
                name="username"
                autoComplete="username"
                maxLength={USERNAME_MAX_LENGTH}
                value={draft.username}
                onChange={(event) => updateDraft('username', event.target.value)}
                required
              />
              {fieldErrors.username !== undefined && (
                <span className="field-error">{fieldErrors.username}</span>
              )}
              <span className="muted small">
                This is the name you log in with. Changing it does not log you out.
              </span>

              <label htmlFor="profile-email">Email</label>
              <input
                id="profile-email"
                name="email"
                type="email"
                autoComplete="email"
                maxLength={EMAIL_MAX_LENGTH}
                value={draft.email}
                onChange={(event) => updateDraft('email', event.target.value)}
                required
              />
              {fieldErrors.email !== undefined && (
                <span className="field-error">{fieldErrors.email}</span>
              )}

              <div className="row-actions">
                <button className="button" type="submit" disabled={saving}>
                  {saving ? 'Saving...' : 'Save changes'}
                </button>
                <button
                  className="button button-secondary"
                  type="button"
                  disabled={saving}
                  onClick={() => {
                    setDraft(draftFrom(state.profile))
                    setFieldErrors({})
                    setFormError(null)
                    setSaved(false)
                  }}
                >
                  Reset
                </button>
              </div>
            </form>

            <p className="muted small spaced">
              Your password cannot be changed here.
            </p>
          </section>

          <section className="card card-danger" aria-labelledby="profile-delete-heading">
            <h2 id="profile-delete-heading" className="card-heading">
              Delete account
            </h2>

            {deleteError !== null && (
              <p className="banner banner-error" role="alert">
                {deleteError}
              </p>
            )}

            <p className="small">
              Deleting your account also deletes every activity you have recorded, including
              any attached weather. This cannot be undone.
            </p>

            {confirmingDelete ? (
              <div className="row-actions">
                <span className="small">
                  <strong>Permanently delete this account?</strong>
                </span>
                <button
                  className="button button-small button-danger"
                  type="button"
                  onClick={() => void handleDelete()}
                  disabled={deleting}
                >
                  {deleting ? 'Deleting...' : 'Yes, delete my account'}
                </button>
                <button
                  className="button button-small button-secondary"
                  type="button"
                  onClick={() => setConfirmingDelete(false)}
                  disabled={deleting}
                >
                  Cancel
                </button>
              </div>
            ) : (
              <button
                className="button button-danger"
                type="button"
                onClick={() => setConfirmingDelete(true)}
              >
                Delete my account
              </button>
            )}
          </section>
        </>
      )}
    </div>
  )
}
