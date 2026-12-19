package ai.greendolphin.supabase.internal;

import org.mule.sdk.api.annotation.Configurations;
import org.mule.sdk.api.annotation.Extension;
import org.mule.sdk.api.annotation.JavaVersionSupport;
import org.mule.sdk.api.annotation.dsl.xml.Xml;
import org.mule.sdk.api.annotation.error.ErrorTypes;
import org.mule.sdk.api.meta.JavaVersion;

/** Supabase for Mule 4, by Green Dolphin Software. */
@JavaVersionSupport({JavaVersion.JAVA_17})
@Xml(prefix = "supabase")
@Extension(name = "Green Dolphin connector for use with Supabase")
@Configurations(SupabaseConfiguration.class)
@ErrorTypes(SupabaseError.class)
public class SupabaseExtension {
}
