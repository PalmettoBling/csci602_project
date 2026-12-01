import { apiFetch } from './client'

/**
 * A profile as the API returns it -- UserResponse, which is the same four
 * fields POST /auth/register answers with. There is deliberately no password
 * field: the server builds this from the saved row rather than serializing the
 * entity, so a hash has no path into it.
 */
export type Profile = {
  readonly id: number
  readonly name: string
  readonly username: string
  readonly email: string
}

/** The body PUT /users/{userId} accepts. No id: the path decides whose row it is. */
export type ProfilePayload = {
  readonly name: string
  readonly username: string
  readonly email: string
}

/** What the form holds while the user is typing. */
export type ProfileDraft = ProfilePayload

/*
 * These mirror the server's Bean Validation rules in UserProfileRequest.
 * Client-side checks are a convenience that saves a round trip and gives
 * immediate feedback; the server re-validates everything regardless, so these
 * constants being out of date would be a UX bug, never a security hole.
 */
export const NAME_MAX_LENGTH = 100
export const USERNAME_MAX_LENGTH = 50
export const EMAIL_MAX_LENGTH = 255

export function draftFrom(profile: Profile): ProfileDraft {
  return { name: profile.name, username: profile.username, email: profile.email }
}

/**
 * Validates a draft the same way the server does, keyed by field name so the
 * messages render in the same places as the server's `fields` map. An empty
 * result means the draft is submittable.
 */
export function validateDraft(draft: ProfileDraft): Record<string, string> {
  const errors: Record<string, string> = {}

  const name = draft.name.trim()
  if (name.length === 0) {
    errors.name = 'name is required'
  } else if (name.length > NAME_MAX_LENGTH) {
    errors.name = `name must be at most ${NAME_MAX_LENGTH} characters`
  }

  const username = draft.username.trim()
  if (username.length === 0) {
    errors.username = 'username is required'
  } else if (username.length > USERNAME_MAX_LENGTH) {
    errors.username = `username must be at most ${USERNAME_MAX_LENGTH} characters`
  }

  const email = draft.email.trim()
  if (email.length === 0) {
    errors.email = 'email is required'
  } else if (email.length > EMAIL_MAX_LENGTH) {
    errors.email = `email must be at most ${EMAIL_MAX_LENGTH} characters`
  } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    // Deliberately loose. The server's @Email is the authority; this only
    // catches the obvious typo without rejecting an address it would accept.
    errors.email = 'email must be a valid address'
  }

  return errors
}

/** Converts a validated draft into the request body, trimmed as the server will. */
export function toPayload(draft: ProfileDraft): ProfilePayload {
  return {
    name: draft.name.trim(),
    username: draft.username.trim(),
    email: draft.email.trim(),
  }
}

/*
 * The three calls below are the only places this app names a profile route.
 * Each is scoped to /users/{userId}, which the server checks against the token
 * subject, so another account's id answers 403 rather than data.
 */

export function getProfile(userId: number): Promise<Profile> {
  return apiFetch<Profile>(`/users/${userId}`)
}

export function updateProfile(userId: number, payload: ProfilePayload): Promise<Profile> {
  return apiFetch<Profile>(`/users/${userId}`, { method: 'PUT', body: payload })
}

/**
 * Deletes the account, its credentials and all of its activities -- the server
 * does that in one statement, through the foreign key cascade.
 *
 * <p>The token is not revoked server-side and cannot be: it is a stateless JWT.
 * It stays validly signed until it expires, and requests made with it afterwards
 * answer 404 rather than 401, so the caller must discard it itself.
 */
export function deleteProfile(userId: number): Promise<void> {
  return apiFetch<void>(`/users/${userId}`, { method: 'DELETE' })
}
