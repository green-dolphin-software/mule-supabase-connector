package com.greendolphin.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests against a real Data API with the schema in ci/supabase-test.sql. Meant for the throwaway local stack that
 * the "Supabase local stack" workflow starts. Runs when GD_SUPABASE_URL and GD_SUPABASE_KEY (a secret key) are set;
 * otherwise skipped. The legacy key test also needs GD_SUPABASE_LEGACY_KEY. It empties the gd_orders tables.
 */
class SupabaseLiveIT {
    private final ObjectMapper json = new ObjectMapper();
    private SupabaseClient c;
    private static final String ALL = "{\"id\":\"gte.0\"}";

    private static String env(String name) {
        String v = System.getenv(name);
        return v == null || v.isBlank() ? null : v.strip();
    }

    @BeforeEach
    void emptyTable() {
        Assumptions.assumeTrue(env("GD_SUPABASE_URL") != null && env("GD_SUPABASE_KEY") != null, "no Supabase to test against");
        c = new SupabaseClient(env("GD_SUPABASE_URL"), env("GD_SUPABASE_KEY"), null);
        c.delete("gd_orders", ALL);
    }

    private void seed(int count) {
        StringBuilder rows = new StringBuilder("[");
        for (int i = 1; i <= count; i++) {
            if (i > 1) rows.append(',');
            rows.append("{\"id\":").append(i).append(",\"code\":\"c").append(i).append("\",\"status\":\"open\"}");
        }
        c.insert("gd_orders", rows.append(']').toString());
    }

    private JsonNode all() throws Exception {
        return json.readTree(c.select("gd_orders", null, null, "id.asc", 1000, 0));
    }

    private static void assertKind(SupabaseException.Kind kind, int status, Runnable call) {
        SupabaseException e = assertThrows(SupabaseException.class, call::run);
        assertEquals(status, e.status());
        assertEquals(kind, e.kind());
    }

    @Test
    void readWithColumnsFilterAndOrder() throws Exception {
        seed(5);
        JsonNode rows = json.readTree(c.select("gd_orders", "id,code", "{\"id\":\"gt.2\"}", "id.desc", null, null));
        assertEquals("[{\"id\":5,\"code\":\"c5\"},{\"id\":4,\"code\":\"c4\"},{\"id\":3,\"code\":\"c3\"}]", rows.toString());
    }

    @Test
    void readValueWithSpacesAndAmpersand() throws Exception {
        c.insert("gd_orders", "{\"id\":1,\"code\":\"a b & c=d+e\"}");
        assertEquals(1, json.readTree(c.select("gd_orders", null, "{\"code\":\"eq.a b & c=d+e\"}", null, null, null)).size());
    }

    @Test
    void insertReturnsEveryRowAndKeepsExactDecimals() throws Exception {
        String back = c.insert("gd_orders", "[{\"id\":1,\"code\":\"x\",\"total\":12345678901234567.89},{\"id\":2,\"code\":\"y\",\"total\":19.90}]");
        assertEquals(2, json.readTree(back).size());
        String stored = c.select("gd_orders", "total", null, "id.asc", null, null);
        assertTrue(stored.contains("12345678901234567.89"));
        assertTrue(stored.contains("19.90"));
    }

    @Test
    void updateChangesOnlyMatchingRows() throws Exception {
        seed(5);
        assertEquals(1, json.readTree(c.update("gd_orders", "{\"id\":\"eq.3\"}", "{\"status\":\"paid\"}")).size());
        for (JsonNode r : all()) assertEquals(r.path("id").asInt() == 3 ? "paid" : "open", r.path("status").asText());
    }

    @Test
    void deleteRemovesOnlyMatchingRows() throws Exception {
        seed(5);
        assertEquals(2, json.readTree(c.delete("gd_orders", "{\"id\":\"in.(2,4)\"}")).size());
        Set<Integer> left = new HashSet<>();
        for (JsonNode r : all()) left.add(r.path("id").asInt());
        assertEquals(Set.of(1, 3, 5), left);
    }

    @Test
    void unfilteredUpdateAndDeleteAreRefusedAndChangeNothing() throws Exception {
        seed(5);
        assertThrows(SupabaseException.class, () -> c.delete("gd_orders", "{}"));
        assertThrows(SupabaseException.class, () -> c.update("gd_orders", null, "{\"status\":\"gone\"}"));
        JsonNode rows = all();
        assertEquals(5, rows.size());
        for (JsonNode r : rows) assertEquals("open", r.path("status").asText());
    }

    @Test
    void maxRowsStopsADeleteThatMatchesTooMuch() throws Exception {
        seed(10);
        assertKind(SupabaseException.Kind.CLIENT, 400, () -> c.delete("gd_orders", ALL, 1));
        assertEquals(10, all().size());
        assertEquals(1, json.readTree(c.delete("gd_orders", "{\"id\":\"eq.1\"}", 1)).size());
    }

    @Test
    void maxRowsStopsAnUpdateThatMatchesTooMuch() throws Exception {
        seed(10);
        assertKind(SupabaseException.Kind.CLIENT, 400, () -> c.update("gd_orders", ALL, "{\"status\":\"paid\"}", 1));
        for (JsonNode r : all()) assertEquals("open", r.path("status").asText());
    }

    @Test
    void upsertOnPrimaryKey() throws Exception {
        seed(2);
        c.upsert("gd_orders", "[{\"id\":2,\"code\":\"c2\",\"status\":\"paid\"},{\"id\":3,\"code\":\"c3\",\"status\":\"new\"}]", null);
        JsonNode rows = all();
        assertEquals(3, rows.size());
        assertEquals("paid", rows.get(1).path("status").asText());
        assertEquals("new", rows.get(2).path("status").asText());
    }

    @Test
    void upsertOnAnotherUniqueColumn() throws Exception {
        seed(2);
        c.upsert("gd_orders", "{\"id\":2,\"code\":\"c2\",\"status\":\"refunded\"}", "code");
        JsonNode rows = all();
        assertEquals(2, rows.size());
        assertEquals("refunded", rows.get(1).path("status").asText());
    }

    @Test
    void pagingReturnsEveryRowOnce() throws Exception {
        seed(25);
        Set<Integer> seen = new HashSet<>();
        int[] sizes = new int[3];
        for (int p = 0; p < 3; p++) {
            JsonNode page = json.readTree(c.select("gd_orders", "id", null, "id.asc", 10, p * 10));
            sizes[p] = page.size();
            for (JsonNode r : page) assertTrue(seen.add(r.path("id").asInt()));
        }
        assertArrayEquals(new int[]{10, 10, 5}, sizes);
        assertEquals(25, seen.size());
    }

    @Test
    void callFunction() {
        assertEquals("42", c.callFunction("gd_add", "{\"a\":40,\"b\":2}").strip());
    }

    @Test
    void nonDefaultSchema() throws Exception {
        SupabaseClient other = new SupabaseClient(env("GD_SUPABASE_URL"), env("GD_SUPABASE_KEY"), "gd_billing");
        other.delete("gd_invoices", ALL);
        other.insert("gd_invoices", "{\"id\":1}");
        assertEquals(1, json.readTree(other.select("gd_invoices", null, null, null, null, null)).size());
    }

    @Test
    void errorMissingTable() {
        assertKind(SupabaseException.Kind.NOT_FOUND, 404, () -> c.select("gd_no_such_table", null, null, null, null, null));
    }

    @Test
    void errorMissingFunction() {
        assertKind(SupabaseException.Kind.NOT_FOUND, 404, () -> c.callFunction("gd_no_such_function", null));
    }

    @Test
    void errorDuplicateKey() {
        seed(1);
        assertKind(SupabaseException.Kind.CLIENT, 409, () -> c.insert("gd_orders", "{\"id\":1,\"code\":\"again\"}"));
    }

    @Test
    void errorUnknownColumn() {
        assertKind(SupabaseException.Kind.CLIENT, 400, () -> c.select("gd_orders", null, "{\"no_such_column\":\"eq.1\"}", null, null, null));
    }

    @Test
    void wrongKey() {
        SupabaseClient wrong = new SupabaseClient(env("GD_SUPABASE_URL"), "sb_secret_not_a_real_key", null);
        assertKind(SupabaseException.Kind.AUTH, 401, () -> wrong.select("gd_orders", null, null, null, null, null));
    }

    @Test
    void legacyServiceRoleKey() throws Exception {
        String legacy = env("GD_SUPABASE_LEGACY_KEY");
        Assumptions.assumeTrue(legacy != null, "no legacy key");
        seed(3);
        SupabaseClient old = new SupabaseClient(env("GD_SUPABASE_URL"), legacy, null);
        assertEquals(3, json.readTree(old.select("gd_orders", null, null, null, null, null)).size());
    }
}
