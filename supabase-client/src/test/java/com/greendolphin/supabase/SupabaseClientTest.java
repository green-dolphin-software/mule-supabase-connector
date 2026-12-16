package com.greendolphin.supabase;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class SupabaseClientTest {
    HttpServer server;
    String base, last;
    Headers headers;
    int calls;
    int status = 200;
    String reply = "[]";

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            last = ex.getRequestMethod() + " " + ex.getRequestURI().getRawPath() + (ex.getRequestURI().getRawQuery() == null ? "" : "?" + ex.getRequestURI().getRawQuery()) + " " + body;
            headers = ex.getRequestHeaders();
            calls++;
            byte[] out = reply.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void stop() { server.stop(0); }

    SupabaseClient c() { return new SupabaseClient(base, "sb_secret_TEST", null); }

    @Test
    void secretKeyGoesOnApikeyOnlyAndLegacyKeyAlsoAsBearer() {
        c().select("orders", null, null, null, null, null);
        assertEquals("sb_secret_TEST", headers.getFirst("apikey"));
        assertNull(headers.getFirst("Authorization"));
        new SupabaseClient(base, "eyJTEST.a.b", null).select("orders", null, null, null, null, null);
        assertEquals("Bearer eyJTEST.a.b", headers.getFirst("Authorization"));
    }

    @Test
    void selectBuildsAnEncodedQuery() {
        c().select("orders", "id,total", "{\"status\":\"eq.open & new\",\"age\":\"gt.30\"}", "id.desc", 5000, 10);
        assertEquals("GET /rest/v1/orders?select=id%2Ctotal&status=eq.open%20%26%20new&age=gt.30&order=id.desc&limit=1000&offset=10 ", last);
    }

    @Test
    void insertAndUpsert() {
        SupabaseClient c = c();
        c.insert("orders", "[{\"id\":1},{\"id\":2}]");
        assertEquals("POST /rest/v1/orders [{\"id\":1},{\"id\":2}]", last);
        assertEquals("return=representation", headers.getFirst("Prefer"));
        c.upsert("orders", "{\"id\":1}", "id,region");
        assertEquals("POST /rest/v1/orders?on_conflict=id%2Cregion {\"id\":1}", last);
        assertEquals("resolution=merge-duplicates,return=representation", headers.getFirst("Prefer"));
    }

    @Test
    void updateDeleteAndFunction() {
        SupabaseClient c = c();
        c.update("orders", "{\"id\":\"eq.7\"}", "{\"status\":\"paid\"}");
        assertEquals("PATCH /rest/v1/orders?id=eq.7 {\"status\":\"paid\"}", last);
        c.delete("orders", "{\"id\":\"in.(1,2)\"}");
        assertEquals("DELETE /rest/v1/orders?id=in.%281%2C2%29 ", last);
        reply = "42";
        assertEquals("42", c.callFunction("order_total", "{\"order_id\":7}"));
        assertEquals("POST /rest/v1/rpc/order_total {\"order_id\":7}", last);
    }

    @Test
    void schemaUsesTheProfileHeaders() {
        SupabaseClient c = new SupabaseClient(base, "sb_secret_TEST", "billing");
        c.select("orders", null, null, null, null, null);
        assertEquals("billing", headers.getFirst("Accept-Profile"));
        c.insert("orders", "{}");
        assertEquals("billing", headers.getFirst("Content-Profile"));
    }

    @Test
    void updateAndDeleteWithoutAFilterAreRefused() {
        SupabaseClient c = c();
        for (String f : new String[]{null, "", "{}", "  "}) {
            assertThrows(SupabaseException.class, () -> c.delete("orders", f), String.valueOf(f));
            assertThrows(SupabaseException.class, () -> c.update("orders", f, "{\"a\":1}"), String.valueOf(f));
        }
        assertEquals(0, calls);
    }

    @Test
    void unsafeInputIsRefusedBeforeAnyRequest() {
        SupabaseClient c = c();
        for (String t : new String[]{null, "", "..", "a/b", "a?b", "a b", "rpc/x", "1abc"}) assertThrows(SupabaseException.class, () -> c.select(t, null, null, null, null, null), String.valueOf(t));
        for (String f : new String[]{"[]", "{\"limit\":\"eq.1\"}", "{\"a&b\":\"eq.1\"}", "{\"id\":\"7\"}", "{\"id\":7}", "{\"id\":\"eq.1\",\"id\":\"eq.2\"}"}) assertThrows(SupabaseException.class, () -> c.delete("orders", f), f);
        assertThrows(SupabaseException.class, () -> c.callFunction("../x", null));
        assertThrows(SupabaseException.class, () -> c.insert("orders", "5"));
        assertThrows(SupabaseException.class, () -> c.upsert("orders", "{}", "id&x=1"));
        assertEquals(0, calls);
    }

    @Test
    void emptyOrMatchAllFiltersAreRefusedForUpdateAndDelete() {
        SupabaseClient c = c();
        for (String v : new String[]{"neq.", "like.", "like.*", "like.%", "like.*%*", "ilike.", "ilike.%", "ilike.*", "match.", "match..*", "imatch.", "not.in.()", "not.in.( )", "not.like.", "not.ilike.",
                "not.eq.", "gt.", "gte.", "lt.", "lte.", "not.gt.", "not.gte.", "not.lt.", "not.lte.", "not.neq.", "not.match.", "not.imatch.", "is.", "not.is.", "in.", "not.in.", "cs.", "not.cs.", "cd.", "not.cd.",
                "not.in.(\\\"\\\")", "not.in.(,)", "not.in.( , \\\"\\\")", "cs.{}", "cs.{ }", "cs.[]", "not.cd.{}", "not.cd.[]"}) {
            String f = "{\"code\":\"" + v + "\"}";
            assertThrows(SupabaseException.class, () -> c.delete("orders", f), v);
            assertThrows(SupabaseException.class, () -> c.update("orders", f, "{\"a\":1}"), v);
            assertThrows(SupabaseException.class, () -> c.delete("orders", "{\"id\":\"eq.1\",\"code\":\"" + v + "\"}"), v);
        }
        assertEquals(0, calls);
        for (String v : new String[]{"eq.", "gte.0", "not.is.null", "neq.c1", "like.c1*", "not.in.(1)", "in.()", "cs.{a}", "not.cd.{a}"}) c.delete("orders", "{\"code\":\"" + v + "\"}");
        assertEquals(9, calls);
        c.select("orders", null, "{\"code\":\"gt.\"}", null, null, null);
        assertEquals(10, calls);
    }

    @Test
    void maxRowsIsSentAsAStrictPreference() {
        SupabaseClient c = c();
        c.delete("orders", "{\"id\":\"gte.0\"}", 1);
        assertEquals("handling=strict,max-affected=1,return=representation", headers.getFirst("Prefer"));
        c.update("orders", "{\"id\":\"gte.0\"}", "{\"a\":1}", 25);
        assertEquals("handling=strict,max-affected=25,return=representation", headers.getFirst("Prefer"));
        c.delete("orders", "{\"id\":\"gte.0\"}", null);
        assertEquals("return=representation", headers.getFirst("Prefer"));
        assertThrows(SupabaseException.class, () -> c.delete("orders", "{\"id\":\"gte.0\"}", 0));
        assertEquals(3, calls);
    }

    @Test
    void apikeyIsNotAFilterColumn() {
        SupabaseClient c = c();
        for (String k : new String[]{"apikey", "apiKey", "APIKEY"}) {
            assertThrows(SupabaseException.class, () -> c.delete("orders", "{\"" + k + "\":\"eq.x\",\"status\":\"eq.open\"}"), k);
            assertThrows(SupabaseException.class, () -> c.select("orders", null, "{\"" + k + "\":\"eq.x\"}", null, null, null), k);
        }
        assertEquals(0, calls);
    }

    @Test
    void nulInAFilterValueIsRefused() {
        assertThrows(SupabaseException.class, () -> c().select("orders", null, "{\"code\":\"eq.c1\\u0000zzz\"}", null, null, null));
        assertEquals(0, calls);
    }

    @Test
    void limitBelowOneIsRefused() {
        SupabaseClient c = c();
        for (int limit : new int[]{0, -5}) assertThrows(SupabaseException.class, () -> c.select("orders", null, null, null, limit, null));
        assertEquals(0, calls);
    }

    @Test
    void aReplyThatStallsInTheBodyTimesOut() throws Exception {
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        HttpServer stalled = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stalled.createContext("/", ex -> {
            ex.getRequestBody().readAllBytes();
            ex.sendResponseHeaders(200, 1000);
            ex.getResponseBody().write("[{\"id\":".getBytes(StandardCharsets.UTF_8));
            ex.getResponseBody().flush();
            try {
                release.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ex.close();
        });
        stalled.start();
        try {
            SupabaseClient c = new SupabaseClient("http://127.0.0.1:" + stalled.getAddress().getPort(), "sb_secret_TEST", null, java.time.Duration.ofSeconds(2));
            SupabaseException e = assertTimeoutPreemptively(java.time.Duration.ofSeconds(15), () ->
                    assertThrows(SupabaseException.class, () -> c.select("orders", null, null, null, null, null)));
            assertEquals(SupabaseException.Kind.IO, e.kind());
            assertNull(e.getCause());
            assertFalse(e.getMessage().contains("sb_secret_TEST"));
        } finally {
            release.countDown();
            stalled.stop(0);
        }
    }

    @Test
    void badKeysAndUrlsAreRefused() {
        for (String u : new String[]{"http://example.com", "https://user@example.com", "https://example.com/rest", "https://example.com?a=1", "ftp://example.com", "not a url", ""}) {
            assertThrows(SupabaseException.class, () -> new SupabaseClient(u, "k", null), u);
        }
        for (String k : new String[]{null, "", "a\r\nb", "a b"}) assertThrows(SupabaseException.class, () -> new SupabaseClient(base, k, null));
        assertThrows(SupabaseException.class, () -> new SupabaseClient(base, "k", "bad schema"));
    }

    @Test
    void errorsMapWithoutLeaking() {
        SupabaseClient c = c();
        reply = "{\"message\":\"SENSITIVE\"}";
        int[] codes = {400, 401, 403, 404, 409, 429, 503};
        SupabaseException.Kind[] kinds = {SupabaseException.Kind.CLIENT, SupabaseException.Kind.AUTH, SupabaseException.Kind.AUTH, SupabaseException.Kind.NOT_FOUND, SupabaseException.Kind.CLIENT, SupabaseException.Kind.RATE_LIMIT, SupabaseException.Kind.SERVER};
        for (int i = 0; i < codes.length; i++) {
            status = codes[i];
            SupabaseException e = assertThrows(SupabaseException.class, () -> c.select("private_payroll", null, null, null, null, null));
            assertEquals(kinds[i], e.kind());
            assertNull(e.getCause());
            for (String s : new String[]{"SENSITIVE", "private_payroll", "sb_secret_TEST"}) assertFalse(e.getMessage().contains(s), s);
        }
    }

    @Test
    void networkErrorHasNoCauseOrKey() {
        SupabaseException e = assertThrows(SupabaseException.class, () -> new SupabaseClient("http://127.0.0.1:1", "sb_secret_TEST", null).select("t", null, null, null, null, null));
        assertEquals(SupabaseException.Kind.IO, e.kind());
        assertNull(e.getCause());
        assertFalse(e.getMessage().contains("sb_secret_TEST"));
    }
}
