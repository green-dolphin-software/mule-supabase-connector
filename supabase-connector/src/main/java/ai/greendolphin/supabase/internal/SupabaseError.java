package ai.greendolphin.supabase.internal;

import org.mule.sdk.api.error.ErrorTypeDefinition;

import java.util.Optional;

/** SUPABASE:AUTH, RATE_LIMIT, NOT_FOUND, CLIENT, SERVER, CONNECTIVITY. */
public enum SupabaseError implements ErrorTypeDefinition<SupabaseError> {
    AUTH, RATE_LIMIT, NOT_FOUND, CLIENT, SERVER, CONNECTIVITY;

    @Override
    public Optional<ErrorTypeDefinition<? extends Enum<?>>> getParent() {
        return Optional.empty();
    }
}
