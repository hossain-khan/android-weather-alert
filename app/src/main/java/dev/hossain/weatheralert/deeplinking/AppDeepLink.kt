package dev.hossain.weatheralert.deeplinking

/**
 * Intent extra key for the weather alert ID opened from a notification deep link.
 *
 * Passing a primitive ID instead of a serialized screen keeps notification intents decoupled
 * from Circuit screen serialization across app updates.
 * See https://slackhq.github.io/circuit/deep-linking-android/
 */
internal const val EXTRA_DEEP_LINK_ALERT_ID = "deep_link_alert_id"
