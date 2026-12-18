import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Shared WardenPlus shell: theme, navigation, Settings (theme, updates, diagnostics) and the
// desktop companion. The Android engine and its screens live in :androidCMP, which needs AIDL and
// Android-only system APIs, and plugs its home content into [WardenPlusApp].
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

  jvm()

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
    jvmMain.dependencies {
      implementation(compose.desktop.currentOs)
      implementation(appkit.kotlinx.coroutines.swing)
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

// Desktop companion: -PappVariant=dev|prod (default prod). Dev and prod install side by side.
val appVariant = providers.gradleProperty("appVariant").orNull ?: "prod"
val isDevDesktop = appVariant == "dev"
val desktopVersion: String = providers.gradleProperty("VERSION_NAME").get()

compose.desktop {
  application {
    mainClass = "io.github.raghavsatyadev.wardenplus.desktop.MainKt"
    jvmArgs += listOf("-Dwardenplus.variant=$appVariant")
    nativeDistributions {
      targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
      packageName = if (isDevDesktop) "WardenPlus [D]" else "WardenPlus"
      packageVersion = desktopVersion
      vendor = "Raghav Satyadev"
      windows {
        menu = true
        menuGroup = "WardenPlus"
        // Without this the MSI installs for all users and stops with error 1925 unless run as admin.
        perUserInstall = true
        iconFile.set(project.file("icons/app.ico"))
        upgradeUuid =
          if (isDevDesktop) "5f1d6c2e-9b7a-4e43-8d0c-2a6b1f3e7c91"
          else "b3a8e0d4-6c21-4f5e-9a17-7d4c2e9f0b58"
      }
      macOS {
        bundleID =
          if (isDevDesktop) "io.github.raghavsatyadev.wardenplus.debug"
          else "io.github.raghavsatyadev.wardenplus"
      }
    }
  }
}
