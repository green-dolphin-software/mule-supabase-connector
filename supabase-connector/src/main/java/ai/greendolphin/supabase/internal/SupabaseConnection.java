package ai.greendolphin.supabase.internal;

import com.greendolphin.supabase.SupabaseClient;

/** Holds the Supabase client for one connection. */
public final class SupabaseConnection {
    private final SupabaseClient client;

    public SupabaseConnection(SupabaseClient client) {
        this.client = client;
    }

    public SupabaseClient client() {
        return client;
    }
}
