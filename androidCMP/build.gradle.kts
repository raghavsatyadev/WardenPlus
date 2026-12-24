import java.util.Properties

plugins {
  alias(appkit.plugins.android.application)
  alias(appkit.plugins.compose.multiplatform)
  alias(appkit.plugins.compose.compiler)
  alias(appkit.plugins.baselineprofile)
}

kotlin {
  jvmToolchain(21)
  compilerOptions {
    optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
    optIn.add("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
  }
}

// One version source: VERSION_NAME in gradle.properties (semver). versionCode is derived from it
// (1.4.3 -> 10403) so the two never drift and every release installs over the last one.
val appVersionName: String = providers.gradleProperty("VERSION_NAME").get()
val appVersionCode: Int = run {
  val parts = appVersionName.split('.').map { it.toIntOrNull() }
  require(parts.size == 3 && parts.all { it != null && it in 0..99 }) {
    "VERSION_NAME must be MAJOR.MINOR.PATCH with each part 0-99, got '$appVersionName'"
  }
  parts[0]!! * 10_000 + parts[1]!! * 100 + parts[2]!!
}

// Release signing, from the untracked secret.properties at the repo root.
val signingProps =
  Properties().apply {
    rootProject.file("secret.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
  }

fun signingValue(vararg keys: String): String? =
  keys.firstNotNullOfOrNull { signingProps.getProperty(it)?.trim()?.takeIf(String::isNotEmpty) }

val releaseStoreFile = signingValue("WARDEN_RELEASE_KEYSTORE", "storeFile")
val releaseStorePassword = signingValue("WARDEN_RELEASE_STORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingValue("WARDEN_RELEASE_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingValue("WARDEN_RELEASE_KEY_PASSWORD", "keyPassword")
val canSignRelease =
  listOf(releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword).all {
    it != null
  }

// One APK per ABI; bundle tasks turn splits off (Play splits the .aab itself).
val enableAbiSplits =
  providers
    .gradleProperty("enableAbiSplits")
    .map { it.toBoolean() }
    .orElse(gradle.startParameter.taskNames.none { it.contains("bundle", ignoreCase = true) })
    .get()

android {
  namespace = libs.versions.nameSpace.get()
  compileSdk {
    version =
      release(libs.versions.compileSdk.get().toInt()) {
        minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
      }
  }
  buildToolsVersion = libs.versions.buildTools.get()

  defaultConfig {
    minSdk = libs.versions.minSdk.get().toInt()
    targetSdk = libs.versions.targetSdk.get().toInt()
    versionCode = appVersionCode
    versionName = appVersionName
  }

  splits {
    abi {
      isEnable = enableAbiSplits
      reset()
      if (enableAbiSplits) {
        include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        isUniversalApk = false
      }
    }
  }

  flavorDimensions += "isPlayStoreVersion"
  productFlavors {
    // Google Play: no self-updater, no install permissions, no network.
    create("Prod") {
      dimension = "isPlayStoreVersion"
      applicationId = libs.versions.appIdProd.get()
      resValue("string", "app_name", libs.versions.releaseAppName.get())
    }
    // The GitHub Releases APK: same app as Prod, plus the in-app updater (src/Git).
    create("Git") {
      dimension = "isPlayStoreVersion"
      applicationId = libs.versions.appIdProd.get()
      resValue("string", "app_name", libs.versions.releaseAppName.get())
      matchingFallbacks += "Prod"
    }
    create("Dev") {
      dimension = "isPlayStoreVersion"
      applicationId = "${libs.versions.appIdProd.get()}.debug"
      resValue("string", "app_name", "${libs.versions.releaseAppName.get()} [D]")
    }
  }

  buildFeatures {
    resValues = true
    buildConfig = true
    // IGrantService: the one call WardenPlus makes through Shizuku (see GrantUserService).
    aidl = true
  }

  signingConfigs {
    if (canSignRelease) {
      create("release") {
        storeFile = rootProject.file(releaseStoreFile!!)
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    getByName("release") {
      // WardenPlus runs all day: R8 shrinks and optimizes the code and drops unused resources.
      isMinifyEnabled = true
      isShrinkResources = true
      vcsInfo { include = false }
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (canSignRelease) signingConfig = signingConfigs.getByName("release")
    }
  }

  androidResources { localeFilters += listOf("en") }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = false
  }

  packaging {
    resources {
      excludes +=
        listOf(
          "/META-INF/{AL2.0,LGPL2.1}",
          "DebugProbesKt.bin",
          "kotlin-tooling-metadata.json",
          "META-INF/native-image/**",
          "META-INF/third_party_licenses/**",
        )
    }
  }

  // adb installs into every user by default, which on Samsung includes the Dual Messenger / Dual
  // app profile (user 95). WardenPlus only belongs in the main profile.
  installation { installOptions += listOf("--user", "0") }
}

androidComponents {
  beforeVariants { variant ->
    if (
      (variant.flavorName == "Dev" && variant.buildType != "debug") ||
        (variant.flavorName == "Prod" && variant.buildType == "debug") ||
        (variant.flavorName == "Git" && variant.buildType != "release")
    ) {
      variant.enable = false
    }
  }
}

// Generated on demand by :androidCMP:generateBaselineProfile (the baseline-profile workflow commits
// the result to src/main/generated/baselineProfiles), never during a normal build.
baselineProfile {
  automaticGenerationDuringBuild = false
  saveInSrc = true
  mergeIntoMain = true
  dexLayoutOptimization = true
}

// Refuse to package a release without the release key, rather than emitting an unsigned APK that
// could be published by mistake. DevDebug is unaffected.
tasks
  .matching { it.name == "packageProdRelease" || it.name == "packageGitRelease" }
  .configureEach {
    val signed = canSignRelease
    doFirst {
      if (!signed) {
        throw GradleException(
          "Release signing is not configured: secret.properties (repo root, untracked) must " +
            "define WARDEN_RELEASE_KEYSTORE, WARDEN_RELEASE_STORE_PASSWORD, " +
            "WARDEN_RELEASE_KEY_ALIAS and WARDEN_RELEASE_KEY_PASSWORD."
        )
      }
    }
  }

dependencies {
  implementation(projects.composeApp)
  implementation(appkit.androidx.core.ktx)
  implementation(appkit.androidx.activity.compose)
  implementation(appkit.lifecycle.runtime)
  implementation(appkit.lifecycle.runtime.compose)
  implementation(appkit.lifecycle.viewmodel.compose)
  implementation(appkit.androidx.compose.ui.tooling.preview)
  implementation(appkit.compose.foundation)
  // Pin androidx foundation to the androidx.compose.ui version (a mismatch crashed release builds).
  implementation(appkit.androidx.compose.foundation)
  implementation(appkit.compose.material3)
  implementation(appkit.androidx.datastore.preferences)
  // Installs the baseline profile on sideloaded builds; Play does it by itself.
  implementation(appkit.androidx.profileinstaller)
  "baselineProfile"(projects.baselineprofile)
  // Optional no-computer grant and app hiding, through the Shizuku app.
  implementation(libs.shizuku.api)
  implementation(libs.shizuku.provider)
  // Self-updater APK installer: sideloaded builds only. ProdRelease stays Play-clean.
  "DevImplementation"(appkit.appkit.updater.android.installer)
  "GitImplementation"(appkit.appkit.updater.android.installer)
  debugImplementation(appkit.androidx.compose.ui.tooling)
}
