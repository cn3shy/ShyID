import { del, get, post } from './http'
import type { PasskeyInfo } from './types'

export interface PasskeyCredentialInput {
  id: string
  type: string
  rawId: string
  response: {
    clientDataJSON: string
    attestationObject?: string
    authenticatorData?: string
    signature?: string
    userHandle?: string
    transports?: string[]
  }
}

function toBase64Url(buffer: ArrayBuffer): string {
  const bytes = new Uint8Array(buffer)
  let value = ''
  bytes.forEach((byte) => { value += String.fromCharCode(byte) })
  return btoa(value).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '')
}

function fromBase64Url(value: string): ArrayBuffer {
  const normalized = value.replace(/-/g, '+').replace(/_/g, '/')
  const binary = atob(normalized + '='.repeat((4 - normalized.length % 4) % 4))
  const bytes = new Uint8Array(binary.length)
  for (let index = 0; index < binary.length; index += 1) {
    bytes[index] = binary.charCodeAt(index)
  }
  return bytes.buffer
}

function serializeCredential(credential: PublicKeyCredential): PasskeyCredentialInput {
  const registration = credential.response as AuthenticatorAttestationResponse
  const assertion = credential.response as AuthenticatorAssertionResponse
  const transports = typeof registration.getTransports === 'function'
    ? registration.getTransports() : []
  return {
    id: credential.id,
    type: credential.type,
    rawId: toBase64Url(credential.rawId),
    response: {
      clientDataJSON: toBase64Url(credential.response.clientDataJSON),
      attestationObject: registration.attestationObject
        ? toBase64Url(registration.attestationObject) : undefined,
      authenticatorData: assertion.authenticatorData
        ? toBase64Url(assertion.authenticatorData) : undefined,
      signature: assertion.signature ? toBase64Url(assertion.signature) : undefined,
      userHandle: assertion.userHandle ? toBase64Url(assertion.userHandle) : undefined,
      transports: transports ?? undefined,
    },
  }
}

function decodeOptions<T extends { challenge: string; user?: { id: string }; excludeCredentials?: Array<{ id: string }>; allowCredentials?: Array<{ id: string }> }>(options: T): T {
  return {
    ...options,
    challenge: fromBase64Url(options.challenge),
    user: options.user ? { ...options.user, id: fromBase64Url(options.user.id) } : undefined,
    excludeCredentials: options.excludeCredentials?.map((item) => ({
      ...item,
      id: fromBase64Url(item.id),
    })),
    allowCredentials: options.allowCredentials?.map((item) => ({
      ...item,
      id: fromBase64Url(item.id),
    })),
  }
}

function decodeCreationOptions(
  options: PublicKeyCredentialCreationOptions & { challenge: string; user: { id: string } },
): PublicKeyCredentialCreationOptions {
  return {
    ...options,
    challenge: fromBase64Url(options.challenge),
    user: { ...options.user, id: fromBase64Url(options.user.id) },
    excludeCredentials: options.excludeCredentials?.map((item) => ({
      ...item,
      id: fromBase64Url(item.id as unknown as string),
    })),
  }
}

function decodeRequestOptions(
  options: PublicKeyCredentialRequestOptions & { challenge: string },
): PublicKeyCredentialRequestOptions {
  return {
    ...options,
    challenge: fromBase64Url(options.challenge),
    allowCredentials: options.allowCredentials?.map((item) => ({
      ...item,
      id: fromBase64Url(item.id as unknown as string),
    })),
  }
}

export const passkeysApi = {
  list() {
    return get<PasskeyInfo[]>('/api/v1/me/passkeys')
  },

  async register(label: string) {
    const options = await post<PublicKeyCredentialCreationOptions & { challenge: string; user: { id: string } }>(
      '/api/v1/me/passkeys/options',
      {},
    )
    const credential = await navigator.credentials.create({
      publicKey: decodeCreationOptions(options),
    })
    if (!credential || !(credential instanceof PublicKeyCredential)) {
      throw new Error('passkey registration was cancelled')
    }
    return post<PasskeyInfo>('/api/v1/me/passkeys', {
      credential: serializeCredential(credential),
      label,
    })
  },

  remove(credentialId: string) {
    return del<void>(`/api/v1/me/passkeys/${encodeURIComponent(credentialId)}`)
  },

  async login() {
    const options = await post<PublicKeyCredentialRequestOptions & { challenge: string }>(
      '/api/v1/auth/passkey/options',
      {},
    )
    const credential = await navigator.credentials.get({
      publicKey: decodeRequestOptions(options),
    })
    if (!credential || !(credential instanceof PublicKeyCredential)) {
      throw new Error('passkey login was cancelled')
    }
    return post<import('./types').LoginResponse>('/api/v1/auth/passkey/login', {
      credential: serializeCredential(credential),
    })
  },
}
