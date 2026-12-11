// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false // Android Gradle Plugin for :app module
  alias(libs.plugins.kotlin.compose) apply false      // Jetpack Compose compiler plugin
  alias(libs.plugins.google.devtools.ksp) apply false // KSP code generation (used by Room)
  alias(libs.plugins.secrets) apply false             // .env / BuildConfig secret injection parity
  alias(libs.plugins.google.services) apply false     // Firebase google-services.json processor
}
