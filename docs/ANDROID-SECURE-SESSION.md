# Android encrypted session storage

## Scope
The app-side encrypted storage primitive is implemented independently of the Supabase SDK adapter. It accepts opaque serialized session bytes; the domain layer never receives access or refresh tokens.

## Storage contract
- AES-256-GCM with a fresh 96-bit IV for every save.
- The encryption key is generated and retained by Android Keystore; key bytes are never exported.
- Ciphertext is stored under Context.noBackupFilesDir, outside Android Auto Backup.
- The envelope contains a fixed version marker, IV and ciphertext lengths, IV bytes, and ciphertext bytes.
- Writes use a synced temporary file and atomic replacement where supported.
- Corrupt/truncated/unknown-version data, GCM authentication failure, missing keys, and invalidated keys fail closed: the session blob and unusable key alias are erased and load returns no session.
- Explicit delete removes both the encrypted blob and Keystore alias.
- No token logging or plaintext disk fallback is permitted.

## Validation
AndroidEncryptedSessionStorageTest covers ciphertext-at-rest and round-trip restoration, absent sessions, authenticated-ciphertext tampering and cleanup, missing/invalidated Keystore key cleanup, and explicit deletion. Tests execute on the Android API 35 emulator through the existing instrumentation CI workflow.

## Remaining work
- Pin the Supabase Kotlin SDK stable release after validating Kotlin, AGP, Gradle and Ktor compatibility.
- Implement the SDK SessionManager using serialization with encodeDefaults=true and connect it to this storage primitive.
- Implement the SDK-backed email OTP repository and PKCE/deep-link handling only when project URL and redirect configuration are supplied.
- Exercise SDK refresh, restore, sign-out and account mismatch with fake/mock Auth when no live Supabase project is configured.
- Keep automatic cloud sync disabled until the complete auth/session lifecycle is accepted.
