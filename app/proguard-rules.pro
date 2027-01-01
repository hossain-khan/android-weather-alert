# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Preserve line numbers and normalize source file names for Crashlytics deobfuscation.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Preserve generic signatures and annotations for Retrofit + EitherNet + Moshi reflection.
-keepattributes Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

# Room TypeConverter (Converters.kt) uses Moshi KotlinJsonAdapterFactory (reflection)
# to serialize/deserialize List<HourlyPrecipitation>. Keep field names intact so cached
# forecasts remain readable across obfuscated builds.
-keep class dev.hossain.weatheralert.datamodel.HourlyPrecipitation {
    *;
}

# Weather API responses are cast to WeatherApiServiceResponse in WeatherRepositoryImpl,
# so R8 full mode otherwise sees the concrete @JsonClass DTOs and their generated
# *JsonAdapter classes as unused and strips them. Keep them and the Retrofit service
# interfaces intact so network parsing works across all providers.
-keep @com.squareup.moshi.JsonClass class * {
    *;
}
-keep class **JsonAdapter {
    public <init>(com.squareup.moshi.Moshi);
    public <init>(com.squareup.moshi.Moshi, java.lang.reflect.Type[]);
    *;
}
-keep interface org.openweathermap.api.OpenWeatherService { *; }
-keep interface io.tomorrow.api.TomorrowIoService { *; }
-keep interface com.weatherapi.api.WeatherApiService { *; }
-keep interface com.visualcrossing.api.VisualCrossingService { *; }
-keep interface com.openmeteo.api.OpenMeteoService { *; }
