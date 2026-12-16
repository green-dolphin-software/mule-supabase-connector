package ai.greendolphin.supabase.internal;

import org.mule.sdk.api.annotation.Operations;
import org.mule.sdk.api.annotation.connectivity.ConnectionProviders;

/** Global configuration: one Supabase connection plus the operations. */
@Operations(SupabaseOperations.class)
@ConnectionProviders(SupabaseConnectionProvider.class)
public class SupabaseConfiguration {
}
