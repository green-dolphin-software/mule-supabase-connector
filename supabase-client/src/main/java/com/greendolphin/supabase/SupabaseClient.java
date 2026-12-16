package com.greendolphin.supabase;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * Small client for the Supabase Data API (PostgREST): select, insert, upsert, update and delete rows, and call a
 * database function. Every method returns the API's JSON text. By Green Dolphin Software.
 */
public class SupabaseClient {
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .setNodeFactory(JsonNodeFactory.withExactBigDecimals(true));
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,62}");
    private static final Pattern CONDITION = Pattern.compile("(?s)(not\\.)?(eq|neq|gt|gte|lt|lte|like|ilike|match|imatch|is|in|cs|cd)\\..*");
    private static final Set<String> RESERVED = Set.of("select", "order", "limit", "offset", "columns", "on_conflict", "and", "or", "not", "apikey");

    private final String baseUrl;
    private final String key;
    private final String schema;
    private final Duration callTimeout;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /**
     * @param baseUrl the project URL, for example https://abcdefgh.supabase.co
     * @param apiKey a secret key (sb_secret_...) or a legacy service_role key
     * @param schema a schema exposed by the Data API, or null for the project's default
     */
    public SupabaseClient(String baseUrl, String apiKey, String schema) {
        this(baseUrl, apiKey, schema, Duration.ofSeconds(60));
    }

    /** @param callTimeout limit for the whole call, including reading the reply body */
    SupabaseClient(String baseUrl, String apiKey, String schema, Duration callTimeout) {
        this.callTimeout = callTimeout;
        String b = baseUrl == null ? "" : baseUrl.strip();
        if (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        checkBaseUrl(b);
        this.baseUrl = b;
        this.key = checkKey(apiKey);
        this.schema = schema == null || schema.isBlank() ? null : name(schema.strip(), "schema");
    }

    static String checkKey(String t) {
        String v = t == null ? "" : t.strip();
        if (v.isEmpty()) throw bad("API key is missing");
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (c < 0x21 || c > 0x7E) throw bad("API key has an invalid character (only printable ASCII is allowed)");
        }
        return v;
    }

    /** Only https is accepted (the key is sent on every call); plain http only for localhost. */
    static void checkBaseUrl(String b) {
        URI u;
        try { u = URI.create(b); } catch (IllegalArgumentException e) { throw bad("Invalid project URL"); }
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
        boolean local = host.equals("localhost") || host.equals("127.0.0.1");
        if (u.getUserInfo() != null || u.getRawQuery() != null || u.getRawFragment() != null || host.isEmpty()
                || !(u.getRawPath() == null || u.getRawPath().isEmpty())
                || !(scheme.equals("https") || (scheme.equals("http") && local))) {
            throw bad("Project URL must be https (http only for localhost), with no path, query or user info");
        }
    }

    private static SupabaseException bad(String m) {
        return new SupabaseException(SupabaseException.Kind.CLIENT, 0, m);
    }

    private static String name(String v, String what) {
        if (v == null || !NAME.matcher(v).matches()) throw bad("Invalid " + what + " name");
        return v;
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static JsonNode json(String text, String message) {
        try {
            JsonNode n = MAPPER.readTree(text == null ? "" : text);
            if (n == null || n.isMissingNode()) throw bad(message);
            return n;
        } catch (JsonProcessingException e) {
            throw bad(message);
        }
    }

    /** {@code filtersJson} such as {"status":"eq.open","age":"gt.30"} as encoded query parameters joined by &amp;. */
    static String filters(String filtersJson, boolean required) {
        StringBuilder q = new StringBuilder();
        if (filtersJson != null && !filtersJson.isBlank()) {
            JsonNode n = json(filtersJson, "Filters must be a JSON object");
            if (!n.isObject()) throw bad("Filters must be a JSON object");
            for (Iterator<Map.Entry<String, JsonNode>> it = n.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> f = it.next();
                String column = name(f.getKey(), "filter column");
                if (RESERVED.contains(column.toLowerCase(Locale.ROOT))) throw bad("Invalid filter column name");
                if (!f.getValue().isTextual() || !CONDITION.matcher(f.getValue().asText()).matches()) throw bad("Each filter must be text such as eq.5 or in.(1,2)");
                if (f.getValue().asText().indexOf(0) >= 0) throw bad("A filter value may not contain the NUL character");
                if (required && matchesAlmostEverything(f.getValue().asText())) throw bad("A filter for update or delete has an empty value or a match-all pattern. Check that its variable is set");
                if (q.length() > 0) q.append('&');
                q.append(column).append('=').append(enc(f.getValue().asText()));
            }
        }
        if (required && q.length() == 0) throw bad("At least one filter is required, so that not every row is changed");
        return q.toString();
    }

    /**
     * True for conditions that an empty variable typically produces and that match every or nearly every row, such as
     * "neq.", "like.*" or "not.in.()". An "eq." with an empty value is a real filter and is not one of them.
     */
    static boolean matchesAlmostEverything(String condition) {
        boolean negated = condition.startsWith("not.");
        String rest = negated ? condition.substring(4) : condition;
        int dot = rest.indexOf('.');
        String op = rest.substring(0, dot);
        String value = rest.substring(dot + 1);
        if (value.isEmpty()) return negated || !op.equals("eq");
        switch (op) {
            case "cs":
                return emptyCollection(value);
            case "cd":
                return negated && emptyCollection(value);
            case "match":
            case "imatch":
                return !negated && value.matches("[.*^$]*");
            case "like":
            case "ilike":
                return !negated && value.matches("[*%]+");
            case "in":
                return negated && value.matches("\\((\\s|,|\"\")*\\)");
            default:
                return false;
        }
    }

    private static boolean emptyCollection(String value) {
        return value.matches("\\s*(\\{\\s*}|\\[\\s*])\\s*");
    }

    public String select(String table, String columns, String filtersJson, String order, Integer limit, Integer offset) {
        if (limit != null && limit < 1) throw bad("Limit must be 1 or more");
        StringBuilder q = new StringBuilder("?select=").append(enc(columns == null || columns.isBlank() ? "*" : columns));
        String f = filters(filtersJson, false);
        if (!f.isEmpty()) q.append('&').append(f);
        if (order != null && !order.isBlank()) q.append("&order=").append(enc(order));
        q.append("&limit=").append(limit == null ? 100 : Math.min(limit, 1000));
        q.append("&offset=").append(offset == null ? 0 : Math.max(0, offset));
        return send("GET", "/" + name(table, "table") + q, null, null, "select");
    }

    /** {@code rowsJson} is one row as a JSON object or several as a JSON array. */
    public String insert(String table, String rowsJson) {
        return send("POST", "/" + name(table, "table"), rows(rowsJson), "return=representation", "insert");
    }

    /** Inserts rows, or updates them where {@code onConflict} (comma-separated columns, default the primary key) matches. */
    public String upsert(String table, String rowsJson, String onConflict) {
        String q = "";
        if (onConflict != null && !onConflict.isBlank()) {
            for (String c : onConflict.split(",", -1)) name(c, "conflict column");
            q = "?on_conflict=" + enc(onConflict);
        }
        return send("POST", "/" + name(table, "table") + q, rows(rowsJson), "resolution=merge-duplicates,return=representation", "upsert");
    }

    public String update(String table, String filtersJson, String changesJson) {
        return update(table, filtersJson, changesJson, null);
    }

    /** @param maxRows if set, Supabase refuses the whole update when more rows than this match (PostgREST 12.2+) */
    public String update(String table, String filtersJson, String changesJson, Integer maxRows) {
        JsonNode changes = json(changesJson, "Changes must be a JSON object");
        if (!changes.isObject() || changes.isEmpty()) throw bad("Changes must be a JSON object with at least one column");
        return send("PATCH", "/" + name(table, "table") + "?" + filters(filtersJson, true), changes.toString(), writePreference(maxRows), "update");
    }

    public String delete(String table, String filtersJson) {
        return delete(table, filtersJson, null);
    }

    /** @param maxRows if set, Supabase refuses the whole delete when more rows than this match (PostgREST 12.2+) */
    public String delete(String table, String filtersJson, Integer maxRows) {
        return send("DELETE", "/" + name(table, "table") + "?" + filters(filtersJson, true), null, writePreference(maxRows), "delete");
    }

    private static String writePreference(Integer maxRows) {
        if (maxRows == null) return "return=representation";
        if (maxRows < 1) throw bad("Max rows must be 1 or more");
        return "handling=strict,max-affected=" + maxRows + ",return=representation";
    }

    public String callFunction(String function, String argumentsJson) {
        JsonNode args = json(argumentsJson == null || argumentsJson.isBlank() ? "{}" : argumentsJson, "Arguments must be a JSON object");
        if (!args.isObject()) throw bad("Arguments must be a JSON object");
        return send("POST", "/rpc/" + name(function, "function"), args.toString(), null, "call function");
    }

    private static String rows(String rowsJson) {
        JsonNode n = json(rowsJson, "Rows must be a JSON object or array");
        if (!n.isObject() && !n.isArray()) throw bad("Rows must be a JSON object or array");
        return n.toString();
    }

    private String send(String method, String path, String body, String prefer, String label) {
        HttpResponse<String> resp;
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(baseUrl + "/rest/v1" + path)).timeout(callTimeout)
                    .header("apikey", key).header("Accept", "application/json");
            // Secret keys go on apikey only; a legacy service_role key is a JWT and is also sent as the bearer token.
            if (key.startsWith("eyJ")) b.header("Authorization", "Bearer " + key);
            if (schema != null) b.header("GET".equals(method) ? "Accept-Profile" : "Content-Profile", schema);
            if (prefer != null) b.header("Prefer", prefer);
            if (body != null) b.header("Content-Type", "application/json");
            b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
            // The request timeout stops counting once headers arrive, so the whole call, body included, is limited here.
            CompletableFuture<HttpResponse<String>> call = http.sendAsync(b.build(), HttpResponse.BodyHandlers.ofString());
            try {
                resp = call.get(callTimeout.toMillis(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException | InterruptedException e) {
                call.cancel(true);
                if (e instanceof InterruptedException) throw (InterruptedException) e;
                throw new SupabaseException(SupabaseException.Kind.IO, -1, "Supabase " + label + " timed out");
            }
        } catch (IllegalArgumentException e) {
            throw bad("Supabase request could not be built");
        } catch (ExecutionException e) {
            throw new SupabaseException(SupabaseException.Kind.IO, -1, "Supabase " + label + " failed: " + e.getCause().getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SupabaseException(SupabaseException.Kind.IO, -1, "Supabase " + label + " interrupted");
        }
        int s = resp.statusCode();
        if (s >= 200 && s < 300) return resp.body() == null || resp.body().isBlank() ? "null" : resp.body();
        SupabaseException.Kind k = s == 401 || s == 403 ? SupabaseException.Kind.AUTH
                : s == 404 ? SupabaseException.Kind.NOT_FOUND
                : s == 429 ? SupabaseException.Kind.RATE_LIMIT
                : s >= 500 ? SupabaseException.Kind.SERVER : SupabaseException.Kind.CLIENT;
        throw new SupabaseException(k, s, "Supabase " + label + " returned HTTP " + s);
    }
}
