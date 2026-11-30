import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val supabase = Properties().apply { file("supabase.properties").inputStream().use(::load) }

android {
  namespace = "com.rikudai.karma"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.rikudai.karma"
    minSdk = 26
    targetSdk = 36
    versionCode = 5
    versionName = "0.5.0"
    buildConfigField("String", "SUPABASE_URL", "\"${supabase["url"]}\"")
    buildConfigField("String", "GOOGLE_CLIENT_ID", "\"${supabase["google"]}\"")
    buildConfigField("boolean", "ATUALIZA", "false")
    buildConfigField("String", "SUPABASE_KEY", "\"${supabase["key"]}\"")
  }
  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
    }
    // Para testar em celular antes do login Google: não depurável, com login de teste.
    create("previa") {
      initWith(getByName("release"))
      versionNameSuffix = "-teste"
      buildConfigField("boolean", "ATUALIZA", "true") // procura versão nova no GitHub ao abrir
      signingConfig = signingConfigs.getByName("debug")
      matchingFallbacks += "release"
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  sourceSets { getByName("debug") { kotlin.directories += "src/previa/kotlin" } }
  testOptions { unitTests.isIncludeAndroidResources = true }
  lint { disable += "PropertyEscape" } // só acusa o local.properties de cada máquina, que não vai ao Git
  packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

kotlin { jvmToolchain(17) }

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.supabase.bom))
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.icons)
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)
  implementation(libs.supabase.auth)
  implementation(libs.supabase.postgrest)
  implementation(libs.ktor.okhttp)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.androidx.work)
  implementation(libs.credentials)
  implementation(libs.credentials.play)
  implementation(libs.googleid)
  implementation(libs.litertlm)
  implementation(libs.genai.prompt)
  debugImplementation(libs.androidx.compose.ui.tooling)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
}
