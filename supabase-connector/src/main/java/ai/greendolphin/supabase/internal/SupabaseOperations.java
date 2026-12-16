package ai.greendolphin.supabase.internal;

import com.greendolphin.supabase.SupabaseException;
import org.mule.sdk.api.annotation.error.Throws;
import org.mule.sdk.api.annotation.param.Connection;
import org.mule.sdk.api.annotation.param.MediaType;
import org.mule.sdk.api.annotation.param.Optional;
import org.mule.sdk.api.annotation.param.display.DisplayName;
import org.mule.sdk.api.annotation.param.display.Summary;
import org.mule.sdk.api.exception.ModuleException;

import java.util.function.Supplier;

/** Supabase Data API operations for rows and database functions. Each returns Supabase's JSON. */
public class SupabaseOperations {

    @DisplayName("Select rows")
    @Summary("Returns 100 rows unless Limit is set; Limit is capped at 1000. Filters is a JSON object such as status: eq.open.")
    @Throws(SupabaseErrors.class)
    @MediaType(MediaType.APPLICATION_JSON)
    public String selectRows(@Connection SupabaseConnection c, String table, @Optional String columns, @Optional String filters, @Optional String order, @Optional Integer limit, @Optional Integer offset) {
        return call(() -> c.client().select(table, columns, filters, order, limit, offset));
    }

    @DisplayName("Insert rows")
    @Summary("Rows is a JSON object or array. Returns the inserted rows.")
    @Throws(SupabaseErrors.class)
    @MediaType(MediaType.APPLICATION_JSON)
    public String insertRows(@Connection SupabaseConnection c, String table, String rows) {
        return call(() -> c.client().insert(table, rows));
    }

    @DisplayName("Upsert rows")
    @Summary("Inserts rows or updates the ones that already exist.")
    @Throws(SupabaseErrors.class)
    @MediaType(MediaType.APPLICATION_JSON)
    public String upsertRows(@Connection SupabaseConnection c, String table, String rows, @Optional String onConflict) {
        return call(() -> c.client().upsert(table, rows, onConflict));
    }

    @DisplayName("Update rows")
    @Summary("At least one filter is required. Set Max rows to refuse the update when more rows match.")
    @Throws(SupabaseErrors.class)
    @MediaType(MediaType.APPLICATION_JSON)
    public String updateRows(@Connection SupabaseConnection c, String table, String filters, String changes, @Optional Integer maxRows) {
        return call(() -> c.client().update(table, filters, changes, maxRows));
    }

    @DisplayName("Delete rows")
    @Summary("At least one filter is required. Set Max rows to refuse the delete when more rows match. Returns the deleted rows.")
    @Throws(SupabaseErrors.class)
    @MediaType(MediaType.APPLICATION_JSON)
    public String deleteRows(@Connection SupabaseConnection c, String table, String filters, @Optional Integer maxRows) {
        return call(() -> c.client().delete(table, filters, maxRows));
    }

    @DisplayName("Call function")
    @Summary("Calls a database function exposed by the Data API.")
    @Throws(SupabaseErrors.class)
    @MediaType(MediaType.APPLICATION_JSON)
    public String callFunction(@Connection SupabaseConnection c, String function, @Optional String arguments) {
        return call(() -> c.client().callFunction(function, arguments));
    }

    private static String call(Supplier<String> op) {
        try {
            return op.get();
        } catch (SupabaseException e) {
            SupabaseError type;
            switch (e.kind()) {
                case AUTH: type = SupabaseError.AUTH; break;
                case RATE_LIMIT: type = SupabaseError.RATE_LIMIT; break;
                case NOT_FOUND: type = SupabaseError.NOT_FOUND; break;
                case CLIENT: type = SupabaseError.CLIENT; break;
                case SERVER: type = SupabaseError.SERVER; break;
                default: type = SupabaseError.CONNECTIVITY;
            }
            throw new ModuleException(e.getMessage(), type, e);
        }
    }
}
