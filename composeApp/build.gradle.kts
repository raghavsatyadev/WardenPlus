import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Shared WardenPlus shell: theme, navigation, Settings (theme, updates, diagnostics).
// The Android engine and its screens live in :androidCMP, which needs AIDL and Android-only system
// APIs, and plugs its home content into [WardenPlusApp].
plugins {
  alias(appkit.plugins.kotlin.multiplatform)
  alias(appkit.plugins.kotlin.multiplatform.library)
  alias(appkit.plugins.compose.multiplatform)
  alias(appkit.plugins.compose.compiler)
}

kotlin {
  android {
    namespace = libs.versions.sharedAndroidId.get()
    compileSdk {
      version =
        release(libs.versions.compileSdk.get().toInt()) {
          minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }
    minSdk = libs.versions.minSdk.get().toInt()
    androidResources.enable = true
    compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
  }

  jvmToolchain(21)

  sourceSets {
    commonMain.dependencies {
      // AppKit. api: the Android shell initializes diagnostics, binds the updater and registers
      // the agent settings drop.
      api(appkit.bundles.appkit.diagnostics)
      api(appkit.bundles.appkit.updater.play.clean)
      api(appkit.appkit.settings.transfer)
      api(appkit.bundles.appkit.theme)
      api(appkit.bundles.appkit.ui)
      api(appkit.bundles.appkit.energy)
      // AppMotion (spring tokens) and animationsEnabled(), used by the shield morph.
      api(appkit.appkit.ui.motion)
      api(appkit.appkit.onboarding)
      api(appkit.bundles.compose.mp)
      api(libs.compose.material.icons.core.mp)
      implementation(appkit.bundles.lifecycle.mp)
      implementation(appkit.navigation3.ui.mp)
      implementation(appkit.kotlinx.coroutines.core)
      implementation(appkit.bundles.multiplatform.settings)
    }
    androidMain.dependencies {
      implementation(appkit.androidx.activity.compose)
      implementation(appkit.androidx.compose.ui.tooling.preview)
      // Android runs ahead of CMP: androidx Navigation 3 and Compose Animation bring the
      // predictive back pieces NavDisplay uses.
      implementation(appkit.bundles.navigation)
      implementation(appkit.lifecycle.viewmodel.navigation3)
      implementation(appkit.androidx.compose.animation)
    }
  }

  compilerOptions {
    freeCompilerArgs.add("-Xexpect-actual-classes")
    optIn.add("androidx.compose.animation.ExperimentalSharedTransitionApi")
    optIn.add("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
    optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
  }
}

compose.resources {
  packageOfResClass = "io.github.raghavsatyadev.wardenplus.resources"
  publicResClass = true
}
