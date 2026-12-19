# SPEC - Green Dolphin connector for use with Supabase (Mule 4, by Green Dolphin Software)

Tested against a local mock server and, in the manual GitHub Actions workflow, against Supabase's official local stack (CLI 2.58.5). Not yet tested against a hosted project.

## Scope (v0.1)
Plain Java 17 client plus a Mule 4.6 SDK module for a project's Data API: select, insert, upsert, update and delete rows, and call a database function. Update and delete refuse to run without a filter.

## API facts (supabase.com/docs, read 2026-12-16)
- Base: `https://<project_ref>.supabase.co/rest/v1/<table>`, functions at `/rest/v1/rpc/<name>` (PostgREST).
- Secret keys (`sb_secret_...`) are sent on the `apikey` header only. Legacy `service_role` keys (deprecated in early 2027) are JWTs and are also sent as `Authorization: Bearer`.

## Terms (read 2026-12-16)
- Free plan: $0, 2 active projects, paused after a week of inactivity.
- Acceptable Use Policy 4.2 prohibits creating accounts by automated means or in bulk without permission. Tests must use an existing project and must not create accounts or projects.
- Terms of Service 2(c)(ii) restricts distributing the Services or Documentation; this project distributes neither.
- Exchange: no connector found by name (searched 2026-12-16).

## Unverified until a real project exists
Behavior of the hosted gateway (key checking, pausing of free projects) and hosted-only limits.
