import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.nio.file.Files

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.usmantv.qxmkpr"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        val repoId = System.getProperty("robolectric.dependency.repo.id") ?: "mavenCentral"
        val repoUrl = System.getProperty("robolectric.dependency.repo.url") ?: "https://repo.maven.apache.org/maven2"
        it.systemProperty("robolectric.dependency.repo.id", repoId)
        it.systemProperty("robolectric.dependency.repo.url", repoUrl)

        // Preserve any proxy or opt-in test properties passed to Gradle
        listOf(
          "http.proxyHost",
          "http.proxyPort",
          "https.proxyHost",
          "https.proxyPort",
          "robolectric.dependency.proxy.host",
          "robolectric.dependency.proxy.port",
          "utv.runLiveTmdbTest",
        ).forEach { propKey ->
          System.getProperty(propKey)?.takeIf { v -> v.isNotBlank() }?.let { v ->
            it.systemProperty(propKey, v)
          }
        }

        // Only enable local-only Robolectric resolution when all required runtime artifacts
        // (SDK 34: 14-robolectric-10818077-i7, SDK 36: 16-robolectric-13921718-i7) are verified present
        val m2RobolectricDir = File(System.getProperty("user.home"), ".m2/repository/org/robolectric/android-all-instrumented")
        val flatJarsDir = File(System.getProperty("user.home"), ".m2/repository/org/robolectric/flat-jars")
        val requiredVersions = listOf("14-robolectric-10818077-i7", "16-robolectric-13921718-i7")
        val allArtifactsPresent = requiredVersions.all { ver ->
          val dir = File(m2RobolectricDir, ver)
          val jar = File(dir, "android-all-instrumented-$ver.jar")
          val jarSha = File(dir, "android-all-instrumented-$ver.jar.sha512")
          val pom = File(dir, "android-all-instrumented-$ver.pom")
          val pomSha = File(dir, "android-all-instrumented-$ver.pom.sha512")
          jar.isFile && jar.length() > 100_000_000L &&
            jarSha.isFile && jarSha.length() >= 128L &&
            pom.isFile && pom.length() > 100L &&
            pomSha.isFile && pomSha.length() >= 128L
        }
        if (allArtifactsPresent) {
          flatJarsDir.mkdirs()
          requiredVersions.forEach { ver ->
            val srcJar = File(File(m2RobolectricDir, ver), "android-all-instrumented-$ver.jar")
            val dstJar = File(flatJarsDir, "android-all-instrumented-$ver.jar")
            if (!dstJar.exists() && srcJar.isFile) {
              try {
                Files.createSymbolicLink(dstJar.toPath(), srcJar.toPath())
              } catch (_: Exception) {
                srcJar.copyTo(dstJar, overwrite = true)
              }
            }
          }
          it.systemProperty("robolectric.dependency.dir", flatJarsDir.absolutePath)
          it.systemProperty("robolectric.offline", "true")
        } else {
          it.systemProperty("robolectric.offline", "false")
        }
      }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  // implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.exoplayer.hls)
  implementation(libs.androidx.media3.exoplayer.dash)
  implementation(libs.androidx.media3.ui)
  implementation(libs.androidx.media3.session)
  // implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  // Uncomment ALL FOUR of the following dependencies together to use Firebase Auth and Google
  // Sign-In via Credential Manager:
  // implementation(libs.firebase.auth)
  // implementation(libs.androidx.credentials)
  // implementation(libs.androidx.credentials.play.services)
  // implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
