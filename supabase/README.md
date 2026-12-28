# Supabase local database

This directory contains the versioned database schema and RLS tests for JIANGU.

## Reproducible local verification

Requirements: Docker Engine (or Docker-compatible runtime), Supabase CLI v2.

The repository already includes `supabase/config.toml` and three ordered migrations. The test file enables pgTAP in the local database before running the transaction-scoped assertions.

```bash
supabase start -x studio,inbucket,storage-api,imgproxy,edge-runtime,logflare,vector
supabase test db
supabase stop --no-backup
```

The `Supabase Database CI` workflow runs the same fresh local migration and pgTAP test path on pull requests and pushes that touch `supabase/**` or its workflow. It uses an ephemeral local stack only; it does not link to or modify a hosted Supabase project.

No production project credentials, service-role keys, or database passwords belong in this repository or the Android application. Local Supabase credentials are development-only.
