plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
}
android {
 namespace = "com.redif.levelpro"
 compileSdk = 35
 defaultConfig { applicationId = "com.redif.levelpro"; minSdk = 26; targetSdk = 35; versionCode = 3; versionName = "1.2" }
 buildTypes {
  // debug builds always use Google's public TEST ad ids, so tapping ads while developing is safe
  debug {
   manifestPlaceholders["admobAppId"] = "ca-app-pub-3940256099942544~3347511713"
   buildConfigField("String", "BANNER_ID", "\"ca-app-pub-3940256099942544/9214589741\"")
   buildConfigField("String", "INTERSTITIAL_ID", "\"ca-app-pub-3940256099942544/1033173712\"")
  }
  release {
   isMinifyEnabled = false
   manifestPlaceholders["admobAppId"] = "ca-app-pub-9130227807618405~3038921719"
   buildConfigField("String", "BANNER_ID", "\"ca-app-pub-9130227807618405/1039444334\"")
   buildConfigField("String", "INTERSTITIAL_ID", "\"ca-app-pub-9130227807618405/8726362666\"")
  }
 }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
 buildFeatures { compose = true; buildConfig = true }
}
dependencies {
 implementation("com.google.android.gms:play-services-ads:23.6.0")
 implementation("com.google.android.ump:user-messaging-platform:3.1.0")
 implementation(platform("androidx.compose:compose-bom:2024.12.01"))
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.ui:ui-tooling-preview")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.foundation:foundation")
 debugImplementation("androidx.compose.ui:ui-tooling")
}
