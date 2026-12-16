package com.greendolphin.supabase;

/** Failure talking to Supabase. Never carries credentials, tokens, table names, row data or Supabase's message text. */
public class SupabaseException extends RuntimeException {
    public enum Kind { AUTH, RATE_LIMIT, NOT_FOUND, CLIENT, SERVER, IO }

    private final int status;
    private final Kind kind;

    public SupabaseException(Kind kind, int status, String message) {
        super(message);
        this.kind = kind;
        this.status = status;
    }

    public int status() { return status; }

    public Kind kind() { return kind; }
}
