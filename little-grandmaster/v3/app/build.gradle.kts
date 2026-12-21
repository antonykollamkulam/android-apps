plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.chesssparks.kdzwvy"
    minSdk = 24
    targetSdk = 36
    versionCode = 11
    versionName = "3.2.3"
    ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
  }

  signingConfigs {
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    debug { signingConfig = signingConfigs.getByName("debugConfig") }
    release {
      isMinifyEnabled = false
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures { compose = true }
  // Stockfish is shipped as an executable named lib*.so; it must be extracted to nativeLibraryDir.
  packaging { jniLibs { useLegacyPackaging = true } }
  androidResources { noCompress += listOf("ogg") }
  testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "3g"; it.maxParallelForks = 1; it.forkEvery = 1; it.systemProperty("robolectric.logging.enabled", "false") } } }
  dependenciesInfo { includeInApk = false; includeInBundle = false }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.kotlinx.coroutines.android)
  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.test.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.json)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}

/**
 * The Grandmaster library is read straight from ../content (gm_library.pgn + gm_library.json) at build time,
 * so swapping those files (e.g. rewritten moment explanations) updates the app with no code change.
 */
abstract class SyncGmLibrary : DefaultTask() {
  @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val sources: ConfigurableFileCollection
  @get:OutputDirectory abstract val outputDir: DirectoryProperty
  @TaskAction fun sync() {
    val d = outputDir.get().asFile.resolve("gm"); d.deleteRecursively(); d.mkdirs()
    sources.files.filter { it.exists() }.forEach { it.copyTo(d.resolve(it.name.replace("gm_library", "library")), overwrite = true) }
  }
}
val syncGmLibrary = tasks.register<SyncGmLibrary>("syncGmLibrary") {
  sources.from(rootDir.resolve("../content/gm_library.pgn"), rootDir.resolve("../content/gm_library.json"))
  outputDir.set(layout.buildDirectory.dir("generated/gmassets"))
}
androidComponents {
  onVariants { v -> v.sources.assets?.addGeneratedSourceDirectory(syncGmLibrary, SyncGmLibrary::outputDir) }
}
