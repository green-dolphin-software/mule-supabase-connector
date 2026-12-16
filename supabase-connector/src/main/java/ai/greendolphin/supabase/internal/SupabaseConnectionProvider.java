package ai.greendolphin.supabase.internal;

import com.greendolphin.supabase.SupabaseClient;
import com.greendolphin.supabase.SupabaseException;
import org.mule.runtime.api.connection.ConnectionException;
import org.mule.sdk.api.annotation.Alias;
import org.mule.sdk.api.annotation.param.Optional;
import org.mule.sdk.api.annotation.param.Parameter;
import org.mule.sdk.api.annotation.param.display.DisplayName;
import org.mule.sdk.api.annotation.semantics.security.Password;
import org.mule.sdk.api.connectivity.CachedConnectionProvider;
import org.mule.sdk.api.connectivity.ConnectionValidationResult;

/** Machine-to-machine (client credentials) connection to one Supabase tenant. By Green Dolphin Software. */
@Alias("api-key")
@DisplayName("API key")
public class SupabaseConnectionProvider implements CachedConnectionProvider<SupabaseConnection> {

    @Parameter
    @DisplayName("Project URL")
    private String projectUrl;

    @Parameter
    @Password
    @DisplayName("Secret key")
    private String apiKey;

    /** Leave empty for the project's default schema. */
    @Parameter
    @Optional
    private String schema;

    @Override
    public SupabaseConnection connect() throws ConnectionException {
        try {
            return new SupabaseConnection(new SupabaseClient(projectUrl, apiKey, schema));
        } catch (SupabaseException e) {
            throw new ConnectionException(e.getMessage());
        }
    }

    @Override
    public void disconnect(SupabaseConnection connection) {
        // nothing to close
    }

    @Override
    public ConnectionValidationResult validate(SupabaseConnection connection) {
        // The settings were checked when connecting. There is no call that works for every key and schema.
        return ConnectionValidationResult.success();
    }
}
