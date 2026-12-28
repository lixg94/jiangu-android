# Supabase local database

This directory contains the versioned database schema and RLS tests for JIANGU.

## Reproducible local verification

Requirements: Docker, Supabase CLI.

```bash
supabase start -x studio,inbucket,storage-api,imgproxy,edge-runtime,logflare,vector
supabase test db
supabase stop --no-backup
```

The database CI workflow runs the same migration and pgTAP test path on pull requests and pushes that touch `supabase/**`.

No production project credentials, service-role keys, or database passwords belong in this repository or the Android application. Local Supabase credentials are development-only.
