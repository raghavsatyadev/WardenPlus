plugins {
  alias(appkit.plugins.android.application) apply false
  alias(appkit.plugins.android.test) apply false
  alias(appkit.plugins.baselineprofile) apply false
  alias(appkit.plugins.kotlin.multiplatform) apply false
  alias(appkit.plugins.kotlin.multiplatform.library) apply false
  alias(appkit.plugins.compose.compiler) apply false
  alias(appkit.plugins.compose.multiplatform) apply false
}

// The androidx tooling libs (compose-ui) run ahead of Compose Multiplatform, which still maps
// foundation/animation to an older androidx release. Mixed Compose versions crash R8 builds at
// runtime (NoClassDefFoundError: ComposeUiFlags), so keep every androidx Compose core group on one.
val composeUi: String = appkit.versions.compose.ui.get()
val alignedComposeGroups =
  setOf(
    "androidx.compose.animation",
    "androidx.compose.foundation",
    "androidx.compose.runtime",
    "androidx.compose.ui",
  )

// Scoped to Android: the app module aligns every configuration, the KMP module only its android*
// configurations.
fun Configuration.alignAndroidCompose() {
  resolutionStrategy.eachDependency {
    val alignRipple =
      requested.group == "androidx.compose.material" && requested.name.startsWith("material-ripple")
    if (requested.group in alignedComposeGroups || alignRipple) {
      useVersion(composeUi)
      because("one androidx Compose version across CMP and androidx tooling")
    }
  }
}

subprojects {
  pluginManager.withPlugin("com.android.application") {
    configurations.configureEach { alignAndroidCompose() }
  }
  pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
    configurations
      .matching { it.name.startsWith("android", ignoreCase = true) }
      .configureEach { alignAndroidCompose() }
  }
}
