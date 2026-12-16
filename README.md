# Supabase for Mule 4

<img src="assets/icon.svg" alt="" width="96">

A free Mule 4 connector for the Supabase Data API: read and write rows and call database functions, by Green Dolphin Software.

Status: **tested against Supabase's official local stack, not yet against a hosted project.** For Mule 4.6 or later (Java 17). Not affiliated with or endorsed by Supabase or MuleSoft.

## Operations

| Operation | Data API call |
|---|---|
| `supabase:select-rows` | `GET /rest/v1/{table}` (columns, filters, order, limit up to 1000, offset) |
| `supabase:insert-rows` | `POST /rest/v1/{table}` (one row or an array) |
| `supabase:upsert-rows` | `POST /rest/v1/{table}` with `resolution=merge-duplicates` |
| `supabase:update-rows` | `PATCH /rest/v1/{table}` (at least one filter required) |
| `supabase:delete-rows` | `DELETE /rest/v1/{table}` (at least one filter required) |
| `supabase:call-function` | `POST /rest/v1/rpc/{function}` |

Filters are a JSON object of column to PostgREST condition, for example `{"status": "eq.open", "total": "gt.100"}`. All filters must match. A column named `apikey` cannot be used as a filter, because Supabase gateways can read the API key from a query parameter of that name.

## Before you use it

- **`select-rows` returns 100 rows unless you set `limit`, and `limit` is capped at 1000.** Page with `offset` to read more.
- **A filter alone does not limit how many rows `update-rows` or `delete-rows` change.** `{"id": "gte.0"}` or `{"id": "not.is.null"}` matches the whole table. Set `maxRows` and Supabase refuses the whole update or delete if more rows match (needs PostgREST 12.2 or later). The connector also refuses some conditions that an empty variable produces, such as `neq.`, `gt.`, `like.*`, `not.in.()` and `cs.{}`, but it cannot catch every broad filter.
- **Do not build `in.(...)` or `like` filters from user input**: a value such as `1,2,3` or `%` widens the match. `eq.` with user input is safe.
- **Each call is limited to 60 seconds, including reading the reply,** and then fails with `SUPABASE:CONNECTIVITY`. If an insert, upsert, update, delete or function call times out, the change may still have been made.
- **Test connection does not check the key.** It succeeds with a wrong key; the first real call is what finds out.

Connection `supabase:api-key-connection`: your project URL (https), a secret key for server-side use, and optionally a schema. A secret key bypasses row level security, so keep it in secure properties, never log it and never commit it. Typed errors: `SUPABASE:AUTH`, `RATE_LIMIT`, `NOT_FOUND`, `CLIENT`, `SERVER`, `CONNECTIVITY`. Error messages never contain the key, table names or Supabase's message text. Writes are never retried.

```xml
<supabase:config name="Supabase_Config">
  <supabase:api-key-connection projectUrl="${supabase.url}" apiKey="${supabase.key}"/>
</supabase:config>

<flow name="openOrders">
  <supabase:select-rows config-ref="Supabase_Config" table="orders" limit="20"
      filters='#[write({status: "eq.open"}, "application/json")]'/>
</flow>
```

## Install

Download `mule-supabase-connector-0.1.0-mule-plugin.jar` and `mule-supabase-connector-0.1.0.pom` from the release (the client code is packed inside the jar):

```
mvn install:install-file -Dfile=mule-supabase-connector-0.1.0-mule-plugin.jar -DpomFile=mule-supabase-connector-0.1.0.pom -Dclassifier=mule-plugin -Dpackaging=jar
```

```xml
<dependency>
  <groupId>ai.greendolphin.connectors</groupId>
  <artifactId>mule-supabase-connector</artifactId>
  <version>0.1.0</version>
  <classifier>mule-plugin</classifier>
</dependency>
```

The connector's parent is not in Maven Central: add `https://repository.mulesoft.org/releases/` as a repository and as a plugin repository in your Maven `settings.xml`.

## How it was tested

- 16 unit tests on a local mock server (key headers, query building, schemas, refused unfiltered updates and deletes, unsafe input, error mapping without leaks, network errors).
- All 6 operations run in a Mule 4.6 runtime against a local mock server, from an empty Maven folder with only the two release files installed.
- The manual workflow `Supabase local stack` starts Supabase with its official CLI and runs 19 tests of the client and 11 Mule 4.6 tests (with the jar and pom installed into an empty Maven folder) against it: read, paging, insert, update, delete, upsert, functions, another schema, error types, a wrong key and a legacy `service_role` key.

On the Supabase CLI's local stack (tested with 2.58.5), the gateway does not check the key: a request with a wrong key runs as the `anon` role. With row level security on, a wrong key can look like an empty table: reads, updates and deletes succeed and return `[]`. Revoke `anon` access if you want a wrong key to fail.

License: MIT, Copyright (c) 2026 Green Dolphin Software.

---
**Built by [Green Dolphin Software](https://greendolphin.ai)** - we build integrations and plugins for Salesforce, MuleSoft and the tools around them.
Need a custom plugin or an integration built? [Tell us about your project](https://greendolphin.ai/intake?utm_source=mulesoft&utm_medium=plugin&utm_campaign=mule-supabase-connector)
