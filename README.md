# Green Dolphin connector for use with Supabase

<img src="assets/icon.svg" alt="" width="96">

A free Mule 4 connector for the Supabase Data API: read and write rows and call database functions, by Green Dolphin Software.

Page: [greendolphin.ai/plugins/mule-supabase](https://greendolphin.ai/plugins/mule-supabase)

Status: **tested against Supabase's official local stack, not yet against a hosted project.** This connector is independent of Supabase and MuleSoft and is not endorsed by either; Supabase is a trademark of Supabase Inc..

## Overview

- **What it does:** six operations on a Supabase project's Data API (PostgREST): select, insert, upsert, update and delete rows, and call a database function. Each returns Supabase's JSON text.
- **Who it is for:** Mule 4.6 or later (Java 17) developers who need to read or write Supabase tables from a flow.
- **What it needs:** a Supabase project URL (https) and a secret key for server-side use. Tables and functions must be exposed by the Data API.
- **What it does NOT do:** no sign-in or user management, no Storage, Realtime or Edge Functions, no schema changes, no retries and no paging for you (use `offset`). Update and delete refuse to run without a filter.

## Install

Download `mule-supabase-connector-0.1.2-mule-plugin.jar` and `mule-supabase-connector-0.1.2.pom` from [the latest release](https://github.com/green-dolphin-software/mule-supabase-connector/releases/latest) (the client code is packed inside the jar):

```
mvn install:install-file -Dfile=mule-supabase-connector-0.1.2-mule-plugin.jar -DpomFile=mule-supabase-connector-0.1.2.pom -Dclassifier=mule-plugin -Dpackaging=jar
```

```xml
<dependency>
  <groupId>ai.greendolphin.connectors</groupId>
  <artifactId>mule-supabase-connector</artifactId>
  <version>0.1.2</version>
  <classifier>mule-plugin</classifier>
</dependency>
```

The connector's parent is not in Maven Central: add `https://repository.mulesoft.org/releases/` as a repository and as a plugin repository in your Maven `settings.xml`.

## Setup

Add a `supabase:config` with a `supabase:api-key-connection`:

| Field | Required | Meaning |
|---|---|---|
| `projectUrl` | yes | Your project URL, for example `https://abcdefgh.supabase.co`. Must be https (http only for `localhost` or `127.0.0.1`), with no path, query or user info. |
| `apiKey` | yes | Use a secret key (`sb_secret_...`). Supabase is deprecating the `anon` and `service_role` keys in early 2027, so a legacy `service_role` key works only until then. Printable ASCII only. Sent on the `apikey` header; a legacy key (a JWT) is also sent as the bearer token. |
| `schema` | no | A schema exposed by the Data API. Empty means the project's default schema. Letters, digits and underscore, up to 63 characters. |

- **Where to get them:** the project URL and keys are in your Supabase project dashboard: open Settings, then API Keys.
- **Permissions:** a secret key always runs as `service_role`, with full access to the project's data, and it cannot be narrowed by row level security policies. It can read and write every exposed table. Keep the key in secure properties, never log it and never commit it.
- **Test connection does not check the key.** It succeeds with a wrong key; the first real call finds out.

```xml
<supabase:config name="Supabase_Config">
  <supabase:api-key-connection projectUrl="${supabase.url}" apiKey="${secure::supabase.key}"/>
</supabase:config>
```

## Operations

Table, function, schema and column names must match `[A-Za-z_][A-Za-z0-9_]{0,62}`. All operations return a JSON string (`application/json`). An empty reply body is returned as `null`.

**Filters** (select, update, delete) are a JSON object of column to PostgREST condition, for example `{"status": "eq.open", "total": "gt.100"}`. All filters must match. Each value must be text starting with `eq`, `neq`, `gt`, `gte`, `lt`, `lte`, `like`, `ilike`, `match`, `imatch`, `is`, `in`, `cs` or `cd`, then a dot, optionally prefixed with `not.`. These column names cannot be used as filters: `select`, `order`, `limit`, `offset`, `columns`, `on_conflict`, `and`, `or`, `not`, `apikey`.

### `supabase:select-rows`

`GET /rest/v1/{table}`

| Input | Type | Required | Notes |
|---|---|---|---|
| `table` | string | yes | |
| `columns` | string | no | Default `*`. |
| `filters` | JSON string | no | See above. |
| `order` | string | no | PostgREST order, for example `created_at.desc`. |
| `limit` | integer | no | Default 100, minimum 1, capped at 1000. |
| `offset` | integer | no | Default 0. Use it to page. |

Output: a JSON array of rows (shortened example: `[{"id":1,"status":"open","total":120}]`).

### `supabase:insert-rows`

`POST /rest/v1/{table}`

| Input | Type | Required | Notes |
|---|---|---|---|
| `table` | string | yes | |
| `rows` | JSON string | yes | One object or an array of objects. |

Output: the inserted rows as a JSON array.

### `supabase:upsert-rows`

`POST /rest/v1/{table}` with `resolution=merge-duplicates`.

| Input | Type | Required | Notes |
|---|---|---|---|
| `table` | string | yes | |
| `rows` | JSON string | yes | One object or an array of objects. |
| `onConflict` | string | no | Comma-separated columns. Default: the primary key. |

Output: the written rows as a JSON array.

### `supabase:update-rows`

`PATCH /rest/v1/{table}`

| Input | Type | Required | Notes |
|---|---|---|---|
| `table` | string | yes | |
| `filters` | JSON string | yes | At least one filter. |
| `changes` | JSON string | yes | A JSON object with at least one column. |
| `maxRows` | integer | no | Minimum 1. Supabase refuses the whole update if more rows match (needs PostgREST 12.2 or later). |

Output: the updated rows as a JSON array.

### `supabase:delete-rows`

`DELETE /rest/v1/{table}`

| Input | Type | Required | Notes |
|---|---|---|---|
| `table` | string | yes | |
| `filters` | JSON string | yes | At least one filter. |
| `maxRows` | integer | no | Minimum 1. Supabase refuses the whole delete if more rows match (needs PostgREST 12.2 or later). |

Output: the deleted rows as a JSON array.

### `supabase:call-function`

`POST /rest/v1/rpc/{function}`

| Input | Type | Required | Notes |
|---|---|---|---|
| `function` | string | yes | A database function exposed by the Data API. |
| `arguments` | JSON string | no | A JSON object of named arguments. Default `{}`. |

Output: whatever the function returns, as JSON.

## Example

A flow that reads up to 20 open orders, closes the cheap ones (at most 5 rows), and returns the result:

```xml
<supabase:config name="Supabase_Config">
  <supabase:api-key-connection projectUrl="${supabase.url}" apiKey="${secure::supabase.key}"/>
</supabase:config>

<flow name="openOrders">
  <supabase:select-rows config-ref="Supabase_Config" table="orders" limit="20"
      order="id.asc" filters='#[write({status: "eq.open"}, "application/json")]'/>
  <logger level="INFO" message="#[sizeOf(read(payload, 'application/json')) ++ ' open orders']"/>

  <supabase:update-rows config-ref="Supabase_Config" table="orders" maxRows="5"
      filters='#[write({status: "eq.open", total: "lt.10"}, "application/json")]'
      changes='#[write({status: "closed"}, "application/json")]'/>
</flow>
```

Shortened example of the update output (a JSON array of the changed rows):

```json
[{"id": 7, "status": "closed", "total": 8}]
```

## Errors and fixes

Typed errors are in the `SUPABASE` namespace. Error messages never contain the key, table names or Supabase's message text; they look like `Supabase select returned HTTP 400`.

| Error | Cause | What to do |
|---|---|---|
| `SUPABASE:AUTH` | HTTP 401 or 403: wrong or revoked key, or the role is not allowed. | Check the key and its permissions. |
| `SUPABASE:NOT_FOUND` | HTTP 404: table or function does not exist or is not exposed to the Data API (or the wrong schema). | Check the name, `schema` and exposed schemas. |
| `SUPABASE:RATE_LIMIT` | HTTP 429. | Slow down and try again later. |
| `SUPABASE:CLIENT` | Other HTTP 4xx (for example a bad column or value), or input refused before sending: bad name, invalid JSON, missing filter on update/delete, empty-value or match-all filter, `limit` or `maxRows` below 1, or `maxRows` exceeded. | Fix the input. For `maxRows`, narrow the filter. |
| `SUPABASE:SERVER` | HTTP 5xx from Supabase. | Try again later; check the project is not paused. |
| `SUPABASE:CONNECTIVITY` | Network failure, or the call took longer than 60 seconds. | Check the URL and network. After a timeout on a write or function call, check whether the change was made before repeating it. |

An invalid project URL or key in the connection fails when the connection is created.

## Limits and privacy

- **Before you use it, read these:**
  - `select-rows` returns 100 rows unless you set `limit`, and `limit` is capped at 1000. Page with `offset`.
  - A filter alone does not limit how many rows `update-rows` or `delete-rows` change. `{"id": "gte.0"}` or `{"id": "not.is.null"}` matches the whole table. Set `maxRows`. The connector also refuses some conditions that an empty variable produces, such as `neq.`, `gt.`, `like.*`, `not.in.()` and `cs.{}`, but it cannot catch every broad filter.
  - Do not build `in.(...)` or `like` filters from user input: a value such as `1,2,3` or `%` widens the match. `eq.` with user input is safe.
- **Time limit:** each call is limited to 60 seconds, including reading the reply; connecting is limited to 10 seconds.
- **Retries:** none. Writes are never retried, and neither are reads.
- **Rate and size limits:** the connector sets none of its own beyond the row limit above. Supabase's own limits apply; hosted-project limits were not tested.
- **Privacy:** requests go only to the project URL you configure, with your key in the request headers. The connector stores nothing and has no telemetry.

## Versions and changes

- 0.1.2: current release (see Install). Display name is now "Green Dolphin connector for use with Supabase", as Supabase's trademark rules ask. Nothing else changes: same Maven coordinates, same `supabase:` prefix, same operations and error codes.
- 0.1.1: Our own icon now shows inside the connector file (Studio and the Mule tools), and the connector file carries full project details (description, MIT licence, authors, source link). No change to what the operations do.
- 0.1.0: first release (the six operations above).

## Support

https://greendolphin.ai/contact

## How it was tested

- 16 unit tests on a local mock server (key headers, query building, schemas, refused unfiltered updates and deletes, unsafe input, error mapping without leaks, network errors).
- All 6 operations run in a Mule 4.6 runtime against a local mock server, from an empty Maven folder with only the two release files installed.
- The manual workflow `Supabase local stack` starts Supabase with its official CLI and runs 19 tests of the client and 11 Mule 4.6 tests (with the jar and pom installed into an empty Maven folder) against it: read, paging, insert, update, delete, upsert, functions, another schema, error types, a wrong key and a legacy `service_role` key.

On the Supabase CLI's local stack (tested with 2.58.5), the gateway does not check the key: a request with a wrong key runs as the `anon` role. With row level security on, a wrong key can look like an empty table: reads, updates and deletes succeed and return `[]`. Revoke `anon` access if you want a wrong key to fail.

License: MIT, Copyright (c) 2026 Green Dolphin Software.

---
**Built by [Green Dolphin Software](https://greendolphin.ai)** - we build integrations and plugins for Salesforce, MuleSoft and the tools around them.
Need a custom plugin or an integration built? [Tell us about your project](https://greendolphin.ai/intake?utm_source=mulesoft&utm_medium=plugin&utm_campaign=mule-supabase-connector)
