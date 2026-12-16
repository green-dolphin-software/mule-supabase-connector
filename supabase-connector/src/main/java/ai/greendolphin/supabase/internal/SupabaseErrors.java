package ai.greendolphin.supabase.internal;

import org.mule.sdk.api.annotation.error.ErrorTypeProvider;
import org.mule.sdk.api.error.ErrorTypeDefinition;

import java.util.HashSet;
import java.util.Set;

/** Errors every Supabase operation can raise. */
public class SupabaseErrors implements ErrorTypeProvider {
    @Override
    public Set<ErrorTypeDefinition> getErrorTypes() {
        Set<ErrorTypeDefinition> s = new HashSet<>();
        for (SupabaseError e : SupabaseError.values()) s.add(e);
        return s;
    }
}
